package xyz.eaker.etquesteditor.layout;

import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestDependency;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Layered DAG topological auto-layout algorithm for quest chapters.
 * Places roots on layer 0 and orders nodes within each layer by parent barycenter to minimize crossings.
 */
public final class DagAutoLayout {
    private DagAutoLayout() {
    }

    public static Chapter apply(Chapter chapter, double spacingX, double spacingY) {
        List<Quest> quests = chapter.quests();
        if (quests.isEmpty()) {
            return chapter;
        }
        double sx = spacingX > 0.1 ? spacingX : 2.5;
        double sy = spacingY > 0.1 ? spacingY : 1.8;

        Map<String, Quest> byId = new LinkedHashMap<>();
        for (Quest q : quests) {
            byId.put(q.id(), q);
        }

        // Compute longest-path layer (depth) for each quest within this chapter
        Map<String, Integer> layerOf = new HashMap<>();
        Set<String> visiting = new HashSet<>();
        for (Quest q : quests) {
            computeDepth(q.id(), byId, layerOf, visiting);
        }

        int maxLayer = layerOf.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        List<List<Quest>> layers = new ArrayList<>(maxLayer + 1);
        for (int i = 0; i <= maxLayer; i++) {
            layers.add(new ArrayList<>());
        }
        for (Quest q : quests) {
            layers.get(layerOf.getOrDefault(q.id(), 0)).add(q);
        }

        Map<String, Double> assignedY = new HashMap<>();
        Map<String, double[]> coords = new HashMap<>();

        for (int layerIdx = 0; layerIdx < layers.size(); layerIdx++) {
            List<Quest> layer = layers.get(layerIdx);
            if (layerIdx == 0) {
                layer.sort(Comparator.comparing(Quest::id));
            } else {
                layer.sort(Comparator.comparingDouble((Quest q) -> barycenterY(q, byId, assignedY))
                        .thenComparing(Quest::id));
            }

            double offset = (layer.size() - 1) * 0.5;
            for (int row = 0; row < layer.size(); row++) {
                Quest q = layer.get(row);
                double x = roundGrid(layerIdx * sx);
                double y = roundGrid((row - offset) * sy);
                assignedY.put(q.id(), y);
                coords.put(q.id(), new double[]{x, y});
            }
        }

        List<Quest> updated = new ArrayList<>(quests.size());
        for (Quest q : quests) {
            double[] xy = coords.get(q.id());
            updated.add(new Quest(
                    q.id(), xy[0], xy[1], q.size(), q.shape(), q.icon(), q.iconScale(),
                    q.title(), q.description(),
                    q.dependencies(), q.dependencyRequirement(), q.minRequiredDependencies(),
                    q.hideUntilDepsComplete(), q.hideUntilDepsVisible(), q.hideDependencyLines(),
                    q.invisible(), q.invisibleUntilTasks(), q.optional(), q.canRepeat(), q.progressionMode(),
                    q.disableToast(), q.hideTextUntilComplete(), q.taskGroups(), q.rewards()
            ));
        }

        return new Chapter(
                chapter.id(), chapter.group(), chapter.orderIndex(), chapter.title(),
                chapter.icon(), chapter.defaultQuestShape(), chapter.defaultHideDependencyLines(),
                chapter.alwaysInvisible(), chapter.autoPin(),
                chapter.images(), chapter.questLinks(), List.copyOf(updated)
        );
    }

    private static int computeDepth(
            String questId,
            Map<String, Quest> byId,
            Map<String, Integer> memo,
            Set<String> visiting
    ) {
        Integer cached = memo.get(questId);
        if (cached != null) {
            return cached;
        }
        if (!visiting.add(questId)) {
            return 0; // Break cycle safely
        }
        int depth = 0;
        Quest q = byId.get(questId);
        if (q != null) {
            for (QuestDependency depObj : q.dependencies()) {
                String dep = depObj.id();
                if (byId.containsKey(dep) && !dep.equals(questId)) {
                    depth = Math.max(depth, computeDepth(dep, byId, memo, visiting) + 1);
                }
            }
        }
        visiting.remove(questId);
        memo.put(questId, depth);
        return depth;
    }

    private static double barycenterY(Quest q, Map<String, Quest> byId, Map<String, Double> assignedY) {
        double sum = 0.0;
        int count = 0;
        for (QuestDependency depObj : q.dependencies()) {
            String dep = depObj.id();
            if (byId.containsKey(dep) && assignedY.containsKey(dep)) {
                sum += assignedY.get(dep);
                count++;
            }
        }
        return count == 0 ? 0.0 : sum / count;
    }

    private static double roundGrid(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}

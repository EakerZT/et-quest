package xyz.eaker.etquest.io;

import xyz.eaker.etquest.io.QuestValidationResult.Issue;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.ChapterGroup;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestLink;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.model.RewardTable;
import xyz.eaker.etquest.reward.ChoiceReward;
import xyz.eaker.etquest.reward.QuestReward;
import xyz.eaker.etquest.task.FluidTask;
import xyz.eaker.etquest.task.ItemTask;
import xyz.eaker.etquest.task.QuestTask;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Structural and topological validator for quest packs.
 * Checks ID format, duplicates, dangling references, task/reward invariants, and dependency DAG cycles.
 */
public final class QuestGraphValidator {
    public static final Pattern VALID_ID_PATTERN = Pattern.compile("^[a-z0-9_./-]+$");

    private QuestGraphValidator() {
    }

    public static QuestValidationResult validate(
            List<ChapterGroup> groups,
            List<RewardTable> rewardTables,
            List<Chapter> chapters
    ) {
        List<Issue> issues = new ArrayList<>();

        Set<String> groupIds = new HashSet<>();
        for (ChapterGroup group : groups) {
            validateId(issues, "GROUP_ID", group.id());
            if (!groupIds.add(group.id())) {
                issues.add(Issue.error("DUPLICATE_GROUP_ID", group.id(), "Duplicate chapter group id: " + group.id()));
            }
        }

        Set<String> tableIds = new HashSet<>();
        for (RewardTable table : rewardTables) {
            validateId(issues, "REWARD_TABLE_ID", table.id());
            if (!tableIds.add(table.id())) {
                issues.add(Issue.error("DUPLICATE_REWARD_TABLE_ID", table.id(), "Duplicate reward table id: " + table.id()));
            }
        }

        Set<String> chapterIds = new HashSet<>();
        Map<String, Quest> questsById = new LinkedHashMap<>();

        for (Chapter chapter : chapters) {
            validateId(issues, "CHAPTER_ID", chapter.id());
            if (!chapterIds.add(chapter.id())) {
                issues.add(Issue.error("DUPLICATE_CHAPTER_ID", chapter.id(), "Duplicate chapter id: " + chapter.id()));
            }
            if (!chapter.group().isEmpty() && !groupIds.contains(chapter.group())) {
                issues.add(Issue.warning("UNKNOWN_CHAPTER_GROUP", chapter.id(),
                        "Chapter references unknown group '" + chapter.group() + "'"));
            }

            for (Quest quest : chapter.quests()) {
                validateId(issues, "QUEST_ID", quest.id());
                if (questsById.put(quest.id(), quest) != null) {
                    issues.add(Issue.error("DUPLICATE_QUEST_ID", quest.id(), "Duplicate quest id: " + quest.id()));
                }

                Set<String> taskIds = new HashSet<>();
                for (QuestTask task : quest.tasks()) {
                    validateId(issues, "TASK_ID", task.id());
                    if (!taskIds.add(task.id())) {
                        issues.add(Issue.error("DUPLICATE_TASK_ID", quest.id() + "#" + task.id(),
                                "Duplicate task id '" + task.id() + "' in quest " + quest.id()));
                    }
                    if (task instanceof ItemTask itemTask && !itemTask.ingredient().isValid()) {
                        issues.add(Issue.error("INVALID_ITEM_TASK", quest.id() + "#" + task.id(),
                                "ItemTask must specify exactly one of 'item' or 'tag'"));
                    }
                    if (task instanceof FluidTask fluidTask && !fluidTask.hasValidTarget()) {
                        issues.add(Issue.error("INVALID_FLUID_TASK", quest.id() + "#" + task.id(),
                                "FluidTask must specify exactly one of 'fluid' or 'fluid_tag'"));
                    }
                }

                Set<String> rewardIds = new HashSet<>();
                for (QuestReward reward : quest.rewards()) {
                    if (!reward.id().isEmpty()) {
                        validateId(issues, "REWARD_ID", reward.id());
                        if (!rewardIds.add(reward.id())) {
                            issues.add(Issue.error("DUPLICATE_REWARD_ID", quest.id() + "#" + reward.id(),
                                    "Duplicate reward id '" + reward.id() + "' in quest " + quest.id()));
                        }
                    }
                    if (reward instanceof ChoiceReward choiceReward && !tableIds.contains(choiceReward.tableId())) {
                        issues.add(Issue.error("DANGLING_REWARD_TABLE", quest.id() + "#" + reward.id(),
                                "ChoiceReward references unknown reward table: " + choiceReward.tableId()));
                    }
                }
            }
        }

        // Check dangling dependencies & quest links
        for (Chapter chapter : chapters) {
            for (Quest quest : chapter.quests()) {
                for (String depId : quest.dependencies()) {
                    if (depId.equals(quest.id())) {
                        issues.add(Issue.error("SELF_DEPENDENCY", quest.id(), "Quest cannot depend on itself: " + quest.id()));
                    } else if (!questsById.containsKey(depId)) {
                        issues.add(Issue.error("DANGLING_DEPENDENCY", quest.id(),
                                "Quest '" + quest.id() + "' depends on missing quest '" + depId + "'"));
                    }
                }
            }
            for (QuestLink link : chapter.questLinks()) {
                validateId(issues, "QUEST_LINK_ID", link.id());
                if (!questsById.containsKey(link.linkedQuest())) {
                    issues.add(Issue.error("DANGLING_QUEST_LINK", link.id(),
                            "QuestLink '" + link.id() + "' references missing quest '" + link.linkedQuest() + "'"));
                }
            }
        }

        // Check DAG cycles via 3-color DFS (0=unvisited, 1=visiting, 2=visited)
        detectCycles(questsById, issues);

        return new QuestValidationResult(List.copyOf(issues));
    }

    public static QuestValidationResult validate(QuestPackSnapshot snapshot) {
        return validate(snapshot.chapterGroups(), snapshot.rewardTables(), snapshot.chapters());
    }

    private static void validateId(List<Issue> issues, String kind, String id) {
        if (id == null || id.isBlank() || !VALID_ID_PATTERN.matcher(id).matches()) {
            issues.add(Issue.error("INVALID_" + kind, String.valueOf(id),
                    "Invalid identifier '" + id + "' (must match ^[a-z0-9_./-]+$)"));
        }
    }

    private static void detectCycles(Map<String, Quest> questsById, List<Issue> issues) {
        Map<String, Integer> color = new HashMap<>();
        Deque<String> stack = new ArrayDeque<>();
        Set<String> reportedCycles = new HashSet<>();

        for (String questId : questsById.keySet()) {
            if (color.getOrDefault(questId, 0) == 0) {
                dfs(questId, questsById, color, stack, reportedCycles, issues);
            }
        }
    }

    private static void dfs(
            String current,
            Map<String, Quest> questsById,
            Map<String, Integer> color,
            Deque<String> stack,
            Set<String> reportedCycles,
            List<Issue> issues
    ) {
        color.put(current, 1);
        stack.push(current);

        Quest quest = questsById.get(current);
        if (quest != null) {
            for (String dep : quest.dependencies()) {
                if (!questsById.containsKey(dep) || dep.equals(current)) {
                    continue;
                }
                int depColor = color.getOrDefault(dep, 0);
                if (depColor == 1) {
                    List<String> cyclePath = extractCyclePath(stack, dep);
                    String key = String.join(" -> ", cyclePath);
                    if (reportedCycles.add(key)) {
                        issues.add(Issue.error("DEPENDENCY_CYCLE", current, "Dependency cycle detected: " + key));
                    }
                } else if (depColor == 0) {
                    dfs(dep, questsById, color, stack, reportedCycles, issues);
                }
            }
        }

        stack.pop();
        color.put(current, 2);
    }

    private static List<String> extractCyclePath(Deque<String> stack, String target) {
        List<String> path = new ArrayList<>();
        for (String node : stack) {
            path.add(node);
            if (node.equals(target)) {
                break;
            }
        }
        List<String> reversed = new ArrayList<>(path.size() + 1);
        for (int i = path.size() - 1; i >= 0; i--) {
            reversed.add(path.get(i));
        }
        reversed.add(target);
        return reversed;
    }
}

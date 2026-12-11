package xyz.eaker.etquest.progress;

import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.task.ItemTask;
import xyz.eaker.etquest.task.QuestTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Inverted index built from a {@link QuestPackSnapshot} for fast event-driven task evaluation.
 */
public final class QuestTaskIndex {
    public record ItemTaskBinding(Quest quest, ItemTask task) {
    }

    private final Map<Identifier, List<ItemTaskBinding>> byItemId;
    private final Map<Identifier, List<ItemTaskBinding>> byItemTagId;

    private QuestTaskIndex(
            Map<Identifier, List<ItemTaskBinding>> byItemId,
            Map<Identifier, List<ItemTaskBinding>> byItemTagId
    ) {
        this.byItemId = byItemId;
        this.byItemTagId = byItemTagId;
    }

    public static QuestTaskIndex build(QuestPackSnapshot snapshot) {
        Map<Identifier, List<ItemTaskBinding>> itemMap = new HashMap<>();
        Map<Identifier, List<ItemTaskBinding>> tagMap = new HashMap<>();

        for (Chapter chapter : snapshot.chapters()) {
            for (Quest quest : chapter.quests()) {
                for (QuestTask task : quest.tasks()) {
                    if (task instanceof ItemTask itemTask) {
                        ItemTaskBinding binding = new ItemTaskBinding(quest, itemTask);
                        itemTask.ingredient().item().ifPresent(id ->
                                itemMap.computeIfAbsent(id, k -> new ArrayList<>()).add(binding));
                        itemTask.ingredient().tag().ifPresent(tagId ->
                                tagMap.computeIfAbsent(tagId, k -> new ArrayList<>()).add(binding));
                    }
                }
            }
        }

        Map<Identifier, List<ItemTaskBinding>> frozenItem = new HashMap<>();
        itemMap.forEach((k, v) -> frozenItem.put(k, List.copyOf(v)));
        Map<Identifier, List<ItemTaskBinding>> frozenTag = new HashMap<>();
        tagMap.forEach((k, v) -> frozenTag.put(k, List.copyOf(v)));
        return new QuestTaskIndex(Collections.unmodifiableMap(frozenItem), Collections.unmodifiableMap(frozenTag));
    }

    public List<ItemTaskBinding> findByItem(Identifier itemId) {
        return byItemId.getOrDefault(itemId, List.of());
    }

    public List<ItemTaskBinding> findByTag(Identifier tagId) {
        return byItemTagId.getOrDefault(tagId, List.of());
    }

    public Map<Identifier, List<ItemTaskBinding>> allItemTagBindings() {
        return byItemTagId;
    }
}

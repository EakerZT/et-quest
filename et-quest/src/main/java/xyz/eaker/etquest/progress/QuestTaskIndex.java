package xyz.eaker.etquest.progress;

import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.task.BiomeTaskGroup;
import xyz.eaker.etquest.task.DimensionTaskGroup;
import xyz.eaker.etquest.task.ItemTaskGroup;
import xyz.eaker.etquest.task.ResourceEntry;
import xyz.eaker.etquest.task.TaskGroup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Inverted index built from a {@link QuestPackSnapshot} for fast event-driven task group evaluation.
 */
public final class QuestTaskIndex {
    public record ItemEntryBinding(Quest quest, ItemTaskGroup group, int entryIndex, ResourceEntry entry) {
    }

    public record DimensionBinding(Quest quest, DimensionTaskGroup group) {
    }

    public record BiomeBinding(Quest quest, BiomeTaskGroup group) {
    }

    private final Map<Identifier, List<ItemEntryBinding>> byItemId;
    private final Map<Identifier, List<ItemEntryBinding>> byItemTagId;
    private final Map<Identifier, List<DimensionBinding>> byDimensionId;
    private final List<BiomeBinding> biomeBindings;

    private QuestTaskIndex(
            Map<Identifier, List<ItemEntryBinding>> byItemId,
            Map<Identifier, List<ItemEntryBinding>> byItemTagId,
            Map<Identifier, List<DimensionBinding>> byDimensionId,
            List<BiomeBinding> biomeBindings
    ) {
        this.byItemId = byItemId;
        this.byItemTagId = byItemTagId;
        this.byDimensionId = byDimensionId;
        this.biomeBindings = biomeBindings;
    }

    public static QuestTaskIndex build(QuestPackSnapshot snapshot) {
        Map<Identifier, List<ItemEntryBinding>> itemMap = new HashMap<>();
        Map<Identifier, List<ItemEntryBinding>> tagMap = new HashMap<>();
        Map<Identifier, List<DimensionBinding>> dimMap = new HashMap<>();
        List<BiomeBinding> biomes = new ArrayList<>();

        for (Chapter chapter : snapshot.chapters()) {
            for (Quest quest : chapter.quests()) {
                for (TaskGroup tg : quest.taskGroups()) {
                    if (tg instanceof ItemTaskGroup itemGroup) {
                        for (int i = 0; i < itemGroup.entries().size(); i++) {
                            ResourceEntry entry = itemGroup.entries().get(i);
                            if (entry.kind() == ResourceEntry.Kind.ITEM) {
                                ItemEntryBinding binding = new ItemEntryBinding(quest, itemGroup, i, entry);
                                entry.item().ifPresent(id ->
                                        itemMap.computeIfAbsent(id, k -> new ArrayList<>()).add(binding));
                                entry.tag().ifPresent(tagId ->
                                        tagMap.computeIfAbsent(tagId, k -> new ArrayList<>()).add(binding));
                            }
                        }
                    } else if (tg instanceof DimensionTaskGroup dimGroup) {
                        dimMap.computeIfAbsent(dimGroup.dimension(), k -> new ArrayList<>())
                                .add(new DimensionBinding(quest, dimGroup));
                    } else if (tg instanceof BiomeTaskGroup biomeGroup) {
                        biomes.add(new BiomeBinding(quest, biomeGroup));
                    }
                }
            }
        }

        Map<Identifier, List<ItemEntryBinding>> frozenItem = new HashMap<>();
        itemMap.forEach((k, v) -> frozenItem.put(k, List.copyOf(v)));
        Map<Identifier, List<ItemEntryBinding>> frozenTag = new HashMap<>();
        tagMap.forEach((k, v) -> frozenTag.put(k, List.copyOf(v)));
        Map<Identifier, List<DimensionBinding>> frozenDim = new HashMap<>();
        dimMap.forEach((k, v) -> frozenDim.put(k, List.copyOf(v)));

        return new QuestTaskIndex(
                Collections.unmodifiableMap(frozenItem),
                Collections.unmodifiableMap(frozenTag),
                Collections.unmodifiableMap(frozenDim),
                List.copyOf(biomes)
        );
    }

    public List<ItemEntryBinding> findByItem(Identifier itemId) {
        return byItemId.getOrDefault(itemId, List.of());
    }

    public Map<Identifier, List<ItemEntryBinding>> allItemTagBindings() {
        return byItemTagId;
    }

    public List<DimensionBinding> findByDimension(Identifier dimensionId) {
        return byDimensionId.getOrDefault(dimensionId, List.of());
    }

    public List<BiomeBinding> allBiomeBindings() {
        return biomeBindings;
    }
}

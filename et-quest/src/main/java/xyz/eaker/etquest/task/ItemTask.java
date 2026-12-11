package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.model.MatchComponentsMode;
import xyz.eaker.etquest.model.TextRef;

import java.util.Optional;

/**
 * Item collection / submission task.
 * Supports either an exact item ID or an item tag ID, plus count and consume semantics.
 */
public record ItemTask(
        String id,
        TextRef title,
        ItemIngredientRef ingredient,
        long count,
        boolean consumeItems,
        boolean onlyFromCrafting,
        MatchComponentsMode matchComponents,
        boolean optionalTask
) implements QuestTask {
    public static final Identifier TYPE_ID = ETQuestMod.id("item");

    public record ItemIngredientRef(Optional<Identifier> item, Optional<Identifier> tag) {
        public static final Codec<ItemIngredientRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Identifier.CODEC.optionalFieldOf("item").forGetter(ItemIngredientRef::item),
                Identifier.CODEC.optionalFieldOf("tag").forGetter(ItemIngredientRef::tag)
        ).apply(instance, ItemIngredientRef::new));

        public static ItemIngredientRef ofItem(Identifier itemId) {
            return new ItemIngredientRef(Optional.of(itemId), Optional.empty());
        }

        public static ItemIngredientRef ofTag(Identifier tagId) {
            return new ItemIngredientRef(Optional.empty(), Optional.of(tagId));
        }

        public boolean isValid() {
            return item.isPresent() ^ tag.isPresent();
        }
    }

    public static final MapCodec<ItemTask> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(ItemTask::id),
            TextRef.CODEC.optionalFieldOf("title", TextRef.EMPTY).forGetter(ItemTask::title),
            ItemIngredientRef.CODEC.fieldOf("ingredient").forGetter(ItemTask::ingredient),
            Codec.LONG.optionalFieldOf("count", 1L).forGetter(ItemTask::count),
            Codec.BOOL.optionalFieldOf("consume_items", false).forGetter(ItemTask::consumeItems),
            Codec.BOOL.optionalFieldOf("only_from_crafting", false).forGetter(ItemTask::onlyFromCrafting),
            MatchComponentsMode.CODEC.optionalFieldOf("match_components", MatchComponentsMode.FUZZY).forGetter(ItemTask::matchComponents),
            Codec.BOOL.optionalFieldOf("optional_task", false).forGetter(ItemTask::optionalTask)
    ).apply(instance, ItemTask::new));

    @Override
    public Identifier typeId() {
        return TYPE_ID;
    }

    @Override
    public long maxProgress() {
        return Math.max(1L, count);
    }
}

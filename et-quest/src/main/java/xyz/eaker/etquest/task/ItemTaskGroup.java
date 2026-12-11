package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.ETQuestMod;

import java.util.List;

/**
 * Item & fluid requirement group with group-level {@code consume} and {@code optional} flags.
 */
public record ItemTaskGroup(
        String id,
        List<ResourceEntry> entries,
        boolean consume,
        boolean optional
) implements TaskGroup {
    public static final Identifier TYPE_ID = ETQuestMod.id("item");

    public ItemTaskGroup {
        id = TaskGroup.ensureId(id);
        entries = entries != null ? List.copyOf(entries) : List.of();
    }

    public static ItemTaskGroup of(List<ResourceEntry> entries, boolean consume, boolean optional) {
        return new ItemTaskGroup(TaskGroup.generateRandomId(), entries, consume, optional);
    }

    public static final MapCodec<ItemTaskGroup> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(ItemTaskGroup::id),
            ResourceEntry.CODEC.listOf().optionalFieldOf("entries", List.of()).forGetter(ItemTaskGroup::entries),
            Codec.BOOL.optionalFieldOf("consume", false).forGetter(ItemTaskGroup::consume),
            Codec.BOOL.optionalFieldOf("optional", false).forGetter(ItemTaskGroup::optional)
    ).apply(instance, ItemTaskGroup::new));

    @Override
    public Identifier typeId() {
        return TYPE_ID;
    }
}

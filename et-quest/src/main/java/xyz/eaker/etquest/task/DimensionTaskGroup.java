package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.ETQuestMod;

/**
 * Dimension visit task group: completes when the player enters the specified dimension.
 */
public record DimensionTaskGroup(
        String id,
        Identifier dimension,
        boolean optional
) implements TaskGroup {
    public static final Identifier TYPE_ID = ETQuestMod.id("dimension");

    public DimensionTaskGroup {
        id = TaskGroup.ensureId(id);
    }

    public static DimensionTaskGroup of(Identifier dimension, boolean optional) {
        return new DimensionTaskGroup(TaskGroup.generateRandomId(), dimension, optional);
    }

    public static final MapCodec<DimensionTaskGroup> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(DimensionTaskGroup::id),
            Identifier.CODEC.fieldOf("dimension").forGetter(DimensionTaskGroup::dimension),
            Codec.BOOL.optionalFieldOf("optional", false).forGetter(DimensionTaskGroup::optional)
    ).apply(instance, DimensionTaskGroup::new));

    @Override
    public Identifier typeId() {
        return TYPE_ID;
    }
}

package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.model.TextRef;

import java.util.Optional;

/**
 * Fluid submission / detection task (measured in millibuckets).
 */
public record FluidTask(
        String id,
        TextRef title,
        Optional<Identifier> fluid,
        Optional<Identifier> fluidTag,
        long amount,
        boolean consumeFluid,
        boolean optionalTask
) implements QuestTask {
    public static final Identifier TYPE_ID = ETQuestMod.id("fluid");

    public static final MapCodec<FluidTask> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(FluidTask::id),
            TextRef.CODEC.optionalFieldOf("title", TextRef.EMPTY).forGetter(FluidTask::title),
            Identifier.CODEC.optionalFieldOf("fluid").forGetter(FluidTask::fluid),
            Identifier.CODEC.optionalFieldOf("fluid_tag").forGetter(FluidTask::fluidTag),
            Codec.LONG.optionalFieldOf("amount", 1000L).forGetter(FluidTask::amount),
            Codec.BOOL.optionalFieldOf("consume_fluid", true).forGetter(FluidTask::consumeFluid),
            Codec.BOOL.optionalFieldOf("optional_task", false).forGetter(FluidTask::optionalTask)
    ).apply(instance, FluidTask::new));

    @Override
    public Identifier typeId() {
        return TYPE_ID;
    }

    @Override
    public long maxProgress() {
        return Math.max(1L, amount);
    }

    public boolean hasValidTarget() {
        return fluid.isPresent() ^ fluidTag.isPresent();
    }
}

package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.model.TextRef;

/**
 * Manual checkmark confirmation task (tutorials, lore, acknowledgment).
 */
public record CheckmarkTask(
        String id,
        TextRef title,
        boolean optionalTask
) implements QuestTask {
    public static final Identifier TYPE_ID = ETQuestMod.id("checkmark");

    public static final MapCodec<CheckmarkTask> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(CheckmarkTask::id),
            TextRef.CODEC.optionalFieldOf("title", TextRef.EMPTY).forGetter(CheckmarkTask::title),
            Codec.BOOL.optionalFieldOf("optional_task", false).forGetter(CheckmarkTask::optionalTask)
    ).apply(instance, CheckmarkTask::new));

    @Override
    public Identifier typeId() {
        return TYPE_ID;
    }

    @Override
    public long maxProgress() {
        return 1L;
    }
}

package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.model.TextRef;

/**
 * Checkmark / acknowledgement task group: a text prompt paired with a checkbox.
 */
public record CheckTaskGroup(
        String id,
        TextRef text,
        boolean optional
) implements TaskGroup {
    public static final Identifier TYPE_ID = ETQuestMod.id("check");

    public CheckTaskGroup {
        id = TaskGroup.ensureId(id);
        text = text != null ? text : TextRef.EMPTY;
    }

    public static CheckTaskGroup of(TextRef text, boolean optional) {
        return new CheckTaskGroup(TaskGroup.generateRandomId(), text, optional);
    }

    public static final MapCodec<CheckTaskGroup> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(CheckTaskGroup::id),
            TextRef.CODEC.optionalFieldOf("text", TextRef.EMPTY).forGetter(CheckTaskGroup::text),
            Codec.BOOL.optionalFieldOf("optional", false).forGetter(CheckTaskGroup::optional)
    ).apply(instance, CheckTaskGroup::new));

    @Override
    public Identifier typeId() {
        return TYPE_ID;
    }
}

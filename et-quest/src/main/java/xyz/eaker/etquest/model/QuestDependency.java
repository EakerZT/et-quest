package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Dependency reference from a quest to a prerequisite quest ID, with optional line hiding.
 */
public record QuestDependency(String id, boolean hideLine) {
    public static final Codec<QuestDependency> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(QuestDependency::id),
            Codec.BOOL.optionalFieldOf("hide_line", false).forGetter(QuestDependency::hideLine)
    ).apply(instance, QuestDependency::new));

    public static QuestDependency of(String id) {
        return new QuestDependency(id, false);
    }

    public static QuestDependency hidden(String id) {
        return new QuestDependency(id, true);
    }
}

package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Optional;

/**
 * Cross-chapter shortcut node pointing to a quest defined in another chapter.
 */
public record QuestLink(
        String id,
        String linkedQuest,
        double x,
        double y,
        Optional<QuestShape> shape,
        double size
) {
    public static final Codec<QuestLink> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(QuestLink::id),
            Codec.STRING.fieldOf("linked_quest").forGetter(QuestLink::linkedQuest),
            Codec.DOUBLE.optionalFieldOf("x", 0.0).forGetter(QuestLink::x),
            Codec.DOUBLE.optionalFieldOf("y", 0.0).forGetter(QuestLink::y),
            QuestShape.CODEC.optionalFieldOf("shape").forGetter(QuestLink::shape),
            Codec.DOUBLE.optionalFieldOf("size", 1.0).forGetter(QuestLink::size)
    ).apply(instance, QuestLink::new));
}

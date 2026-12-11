package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Optional;

/**
 * Decorative texture placed on a chapter canvas.
 */
public record ChapterImage(
        double x,
        double y,
        double width,
        double height,
        double rotation,
        Identifier image,
        List<TextRef> hover,
        String click,
        Optional<String> dependency
) {
    public static final Codec<ChapterImage> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.optionalFieldOf("x", 0.0).forGetter(ChapterImage::x),
            Codec.DOUBLE.optionalFieldOf("y", 0.0).forGetter(ChapterImage::y),
            Codec.DOUBLE.optionalFieldOf("width", 1.0).forGetter(ChapterImage::width),
            Codec.DOUBLE.optionalFieldOf("height", 1.0).forGetter(ChapterImage::height),
            Codec.DOUBLE.optionalFieldOf("rotation", 0.0).forGetter(ChapterImage::rotation),
            Identifier.CODEC.fieldOf("image").forGetter(ChapterImage::image),
            TextRef.CODEC.listOf().optionalFieldOf("hover", List.of()).forGetter(ChapterImage::hover),
            Codec.STRING.optionalFieldOf("click", "").forGetter(ChapterImage::click),
            Codec.STRING.optionalFieldOf("dependency").forGetter(ChapterImage::dependency)
    ).apply(instance, ChapterImage::new));
}

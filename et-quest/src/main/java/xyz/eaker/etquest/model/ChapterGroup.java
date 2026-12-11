package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;

/**
 * Collapsible chapter group in the left sidebar (chapter_groups.json).
 */
public record ChapterGroup(
        String id,
        TextRef title,
        int orderIndex
) {
    public static final Codec<ChapterGroup> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(ChapterGroup::id),
            TextRef.CODEC.optionalFieldOf("title", TextRef.EMPTY).forGetter(ChapterGroup::title),
            Codec.INT.optionalFieldOf("order_index", 0).forGetter(ChapterGroup::orderIndex)
    ).apply(instance, ChapterGroup::new));

    public record File(List<ChapterGroup> groups) {
        public static final File EMPTY = new File(List.of());

        public static final Codec<File> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ChapterGroup.CODEC.listOf().optionalFieldOf("groups", List.of()).forGetter(File::groups)
        ).apply(instance, File::new));
    }
}

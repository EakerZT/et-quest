package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Optional;

/**
 * Quest chapter file (chapters/<id>.json).
 */
public record Chapter(
        String id,
        String group,
        int orderIndex,
        TextRef title,
        List<TextRef> subtitle,
        IconRef icon,
        Optional<QuestShape> defaultQuestShape,
        boolean defaultHideDependencyLines,
        boolean alwaysInvisible,
        boolean consumeItems,
        boolean autoPin,
        List<ChapterImage> images,
        List<QuestLink> questLinks,
        List<Quest> quests
) {
    public static final Codec<Chapter> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(Chapter::id),
            Codec.STRING.optionalFieldOf("group", "").forGetter(Chapter::group),
            Codec.INT.optionalFieldOf("order_index", 0).forGetter(Chapter::orderIndex),
            TextRef.CODEC.optionalFieldOf("title", TextRef.EMPTY).forGetter(Chapter::title),
            TextRef.CODEC.listOf().optionalFieldOf("subtitle", List.of()).forGetter(Chapter::subtitle),
            IconRef.CODEC.optionalFieldOf("icon", IconRef.EMPTY).forGetter(Chapter::icon),
            QuestShape.CODEC.optionalFieldOf("default_quest_shape").forGetter(Chapter::defaultQuestShape),
            Codec.BOOL.optionalFieldOf("default_hide_dependency_lines", false).forGetter(Chapter::defaultHideDependencyLines),
            Codec.BOOL.optionalFieldOf("always_invisible", false).forGetter(Chapter::alwaysInvisible),
            Codec.BOOL.optionalFieldOf("consume_items", false).forGetter(Chapter::consumeItems),
            Codec.BOOL.optionalFieldOf("auto_pin", false).forGetter(Chapter::autoPin),
            ChapterImage.CODEC.listOf().optionalFieldOf("images", List.of()).forGetter(Chapter::images),
            QuestLink.CODEC.listOf().optionalFieldOf("quest_links", List.of()).forGetter(Chapter::questLinks),
            Quest.CODEC.listOf().optionalFieldOf("quests", List.of()).forGetter(Chapter::quests)
    ).apply(instance, Chapter::new));
}

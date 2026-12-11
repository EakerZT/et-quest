package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Global quest pack configuration (pack.json).
 */
public record PackConfig(
        int schemaVersion,
        TextRef title,
        IconRef icon,
        QuestShape defaultQuestShape,
        double defaultQuestSize,
        boolean defaultHideDependencyLines,
        ProgressionMode progressionMode,
        boolean pauseGame,
        boolean disableGui,
        TextRef lockMessage,
        double gridScale,
        TeamMode teamMode
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;

    public static final PackConfig DEFAULT = new PackConfig(
            CURRENT_SCHEMA_VERSION,
            TextRef.ofString("@et_quest.ui.title"),
            IconRef.ofItem("minecraft:book"),
            QuestShape.SQUARE,
            1.0,
            false,
            ProgressionMode.LINEAR,
            false,
            false,
            TextRef.EMPTY,
            0.5,
            TeamMode.PARTY
    );

    public static final Codec<PackConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("schema_version", CURRENT_SCHEMA_VERSION).forGetter(PackConfig::schemaVersion),
            TextRef.CODEC.optionalFieldOf("title", DEFAULT.title).forGetter(PackConfig::title),
            IconRef.CODEC.optionalFieldOf("icon", DEFAULT.icon).forGetter(PackConfig::icon),
            QuestShape.CODEC.optionalFieldOf("default_quest_shape", QuestShape.SQUARE).forGetter(PackConfig::defaultQuestShape),
            Codec.DOUBLE.optionalFieldOf("default_quest_size", 1.0).forGetter(PackConfig::defaultQuestSize),
            Codec.BOOL.optionalFieldOf("default_hide_dependency_lines", false).forGetter(PackConfig::defaultHideDependencyLines),
            ProgressionMode.CODEC.optionalFieldOf("progression_mode", ProgressionMode.LINEAR).forGetter(PackConfig::progressionMode),
            Codec.BOOL.optionalFieldOf("pause_game", false).forGetter(PackConfig::pauseGame),
            Codec.BOOL.optionalFieldOf("disable_gui", false).forGetter(PackConfig::disableGui),
            TextRef.CODEC.optionalFieldOf("lock_message", TextRef.EMPTY).forGetter(PackConfig::lockMessage),
            Codec.DOUBLE.optionalFieldOf("grid_scale", 0.5).forGetter(PackConfig::gridScale),
            TeamMode.CODEC.optionalFieldOf("team_mode", TeamMode.PARTY).forGetter(PackConfig::teamMode)
    ).apply(instance, PackConfig::new));
}

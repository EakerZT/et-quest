package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum MatchComponentsMode implements StringRepresentable {
    STRICT("strict"),
    FUZZY("fuzzy"),
    IGNORE("ignore");

    public static final Codec<MatchComponentsMode> CODEC = StringRepresentable.fromEnum(MatchComponentsMode::values);

    private final String serializedName;

    MatchComponentsMode(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }
}

package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum TeamMode implements StringRepresentable {
    INDIVIDUAL("individual"),
    PARTY("party");

    public static final Codec<TeamMode> CODEC = StringRepresentable.fromEnum(TeamMode::values);

    private final String serializedName;

    TeamMode(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }
}

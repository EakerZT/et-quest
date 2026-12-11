package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum ProgressionMode implements StringRepresentable {
    DEFAULT("default"),
    LINEAR("linear"),
    FLEXIBLE("flexible");

    public static final Codec<ProgressionMode> CODEC = StringRepresentable.fromEnum(ProgressionMode::values);

    private final String serializedName;

    ProgressionMode(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }
}

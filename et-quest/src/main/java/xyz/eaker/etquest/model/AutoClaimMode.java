package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum AutoClaimMode implements StringRepresentable {
    DEFAULT("default"),
    DISABLED("disabled"),
    ENABLED("enabled"),
    NO_TOAST("no_toast");

    public static final Codec<AutoClaimMode> CODEC = StringRepresentable.fromEnum(AutoClaimMode::values);

    private final String serializedName;

    AutoClaimMode(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }
}

package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum DependencyRequirement implements StringRepresentable {
    ALL_COMPLETED("all_completed"),
    ONE_COMPLETED("one_completed"),
    ALL_STARTED("all_started"),
    ONE_STARTED("one_started");

    public static final Codec<DependencyRequirement> CODEC = StringRepresentable.fromEnum(DependencyRequirement::values);

    private final String serializedName;

    DependencyRequirement(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }
}

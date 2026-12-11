package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum QuestShape implements StringRepresentable {
    SQUARE("square"),
    RSQUARE("rsquare"),
    CIRCLE("circle"),
    DIAMOND("diamond"),
    PENTAGON("pentagon"),
    HEXAGON("hexagon"),
    OCTAGON("octagon"),
    GEAR("gear"),
    HEART("heart"),
    NONE("none");

    public static final Codec<QuestShape> CODEC = StringRepresentable.fromEnum(QuestShape::values);

    private final String serializedName;

    QuestShape(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }
}

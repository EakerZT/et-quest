package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Icon reference for packs, chapters, quests, or reward tables.
 * Can reference either an item Identifier or a texture Identifier.
 */
public record IconRef(
        Optional<Identifier> item,
        Optional<Identifier> texture,
        int count
) {
    public static final IconRef EMPTY = new IconRef(Optional.empty(), Optional.empty(), 1);

    public static final Codec<IconRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.optionalFieldOf("item").forGetter(IconRef::item),
            Identifier.CODEC.optionalFieldOf("texture").forGetter(IconRef::texture),
            Codec.INT.optionalFieldOf("count", 1).forGetter(IconRef::count)
    ).apply(instance, IconRef::new));

    public static IconRef ofItem(Identifier itemId) {
        return new IconRef(Optional.of(itemId), Optional.empty(), 1);
    }

    public static IconRef ofItem(String itemId) {
        return ofItem(Identifier.parse(itemId));
    }

    public static IconRef ofTexture(Identifier textureId) {
        return new IconRef(Optional.empty(), Optional.of(textureId), 1);
    }

    public boolean isEmpty() {
        return item.isEmpty() && texture.isEmpty();
    }
}

package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.ETQuestMod;

import java.util.Optional;

/**
 * Biome visit task group: completes when the player enters the specified biome or biome tag.
 */
public record BiomeTaskGroup(
        String id,
        Optional<Identifier> biome,
        Optional<Identifier> biomeTag,
        boolean optional
) implements TaskGroup {
    public static final Identifier TYPE_ID = ETQuestMod.id("biome");

    public BiomeTaskGroup {
        id = TaskGroup.ensureId(id);
    }

    public static BiomeTaskGroup ofBiome(Identifier biomeId, boolean optional) {
        return new BiomeTaskGroup(TaskGroup.generateRandomId(), Optional.of(biomeId), Optional.empty(), optional);
    }

    public static BiomeTaskGroup ofTag(Identifier biomeTagId, boolean optional) {
        return new BiomeTaskGroup(TaskGroup.generateRandomId(), Optional.empty(), Optional.of(biomeTagId), optional);
    }

    public boolean hasValidTarget() {
        return biome.isPresent() ^ biomeTag.isPresent();
    }

    public static final MapCodec<BiomeTaskGroup> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(BiomeTaskGroup::id),
            Identifier.CODEC.optionalFieldOf("biome").forGetter(BiomeTaskGroup::biome),
            Identifier.CODEC.optionalFieldOf("biome_tag").forGetter(BiomeTaskGroup::biomeTag),
            Codec.BOOL.optionalFieldOf("optional", false).forGetter(BiomeTaskGroup::optional)
    ).apply(instance, BiomeTaskGroup::new));

    @Override
    public Identifier typeId() {
        return TYPE_ID;
    }
}

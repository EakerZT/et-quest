package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import xyz.eaker.etquest.model.MatchComponentsMode;

import java.util.Optional;

/**
 * Single item or fluid requirement inside an {@link ItemTaskGroup}, with full MC 26.1.2
 * {@link DataComponentPatch} support.
 */
public record ResourceEntry(
        Kind kind,
        Optional<Identifier> item,
        Optional<Identifier> tag,
        Optional<Identifier> fluid,
        Optional<Identifier> fluidTag,
        DataComponentPatch components,
        long count,
        MatchComponentsMode matchComponents
) {
    public enum Kind implements StringRepresentable {
        ITEM("item"),
        FLUID("fluid");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        private final String serializedName;

        Kind(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }

    public static final Codec<ResourceEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Kind.CODEC.optionalFieldOf("kind", Kind.ITEM).forGetter(ResourceEntry::kind),
            Identifier.CODEC.optionalFieldOf("item").forGetter(ResourceEntry::item),
            Identifier.CODEC.optionalFieldOf("tag").forGetter(ResourceEntry::tag),
            Identifier.CODEC.optionalFieldOf("fluid").forGetter(ResourceEntry::fluid),
            Identifier.CODEC.optionalFieldOf("fluid_tag").forGetter(ResourceEntry::fluidTag),
            DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(ResourceEntry::components),
            Codec.LONG.optionalFieldOf("count", 1L).forGetter(ResourceEntry::count),
            MatchComponentsMode.CODEC.optionalFieldOf("match_components", MatchComponentsMode.FUZZY).forGetter(ResourceEntry::matchComponents)
    ).apply(instance, ResourceEntry::new));

    public static ResourceEntry ofItem(Identifier itemId, long count) {
        return new ResourceEntry(Kind.ITEM, Optional.of(itemId), Optional.empty(), Optional.empty(), Optional.empty(),
                DataComponentPatch.EMPTY, Math.max(1L, count), MatchComponentsMode.FUZZY);
    }

    public static ResourceEntry ofItem(Identifier itemId, DataComponentPatch components, long count, MatchComponentsMode matchMode) {
        return new ResourceEntry(Kind.ITEM, Optional.of(itemId), Optional.empty(), Optional.empty(), Optional.empty(),
                components != null ? components : DataComponentPatch.EMPTY, Math.max(1L, count),
                matchMode != null ? matchMode : MatchComponentsMode.FUZZY);
    }

    public static ResourceEntry ofItemTag(Identifier tagId, long count) {
        return new ResourceEntry(Kind.ITEM, Optional.empty(), Optional.of(tagId), Optional.empty(), Optional.empty(),
                DataComponentPatch.EMPTY, Math.max(1L, count), MatchComponentsMode.FUZZY);
    }

    public static ResourceEntry ofFluid(Identifier fluidId, long amountMb) {
        return new ResourceEntry(Kind.FLUID, Optional.empty(), Optional.empty(), Optional.of(fluidId), Optional.empty(),
                DataComponentPatch.EMPTY, Math.max(1L, amountMb), MatchComponentsMode.FUZZY);
    }

    public static ResourceEntry ofFluidTag(Identifier fluidTagId, long amountMb) {
        return new ResourceEntry(Kind.FLUID, Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(fluidTagId),
                DataComponentPatch.EMPTY, Math.max(1L, amountMb), MatchComponentsMode.FUZZY);
    }

    public long requiredAmount() {
        return Math.max(1L, count);
    }

    public boolean isValid() {
        return switch (kind) {
            case ITEM -> item.isPresent() ^ tag.isPresent();
            case FLUID -> fluid.isPresent() ^ fluidTag.isPresent();
        };
    }
}

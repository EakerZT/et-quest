package xyz.eaker.etquest.model;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import xyz.eaker.etquest.io.QuestManager;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Unified text reference supporting:
 * 1) Plain literal string (e.g. "First Wood")
 * 2) Translation shorthand starting with '@' (e.g. "@et_quest.ch1.q1.title"), resolved dynamically
 *    against quest-pack {@code lang/<locale>.json} first and falling back to vanilla resource packs
 * 3) Full vanilla {@link Component} JSON object
 */
public record TextRef(String raw, Component component) {
    public static final TextRef EMPTY = new TextRef("", Component.empty());

    private static volatile Supplier<String> activeLocaleSupplier = () -> "en_us";

    public static void setActiveLocaleSupplier(Supplier<String> supplier) {
        activeLocaleSupplier = supplier != null ? supplier : () -> "en_us";
    }

    public static final Codec<TextRef> CODEC = Codec.either(Codec.STRING, ComponentSerialization.CODEC)
            .xmap(
                    either -> either.map(TextRef::ofString, TextRef::ofComponent),
                    ref -> ref.raw != null ? Either.left(ref.raw) : Either.right(ref.component)
            );

    public static TextRef ofString(String text) {
        if (text == null || text.isEmpty()) {
            return EMPTY;
        }
        if (text.startsWith("@") && text.length() > 1) {
            return new TextRef(text, Component.translatable(text.substring(1)));
        }
        return new TextRef(text, Component.literal(text));
    }

    public static TextRef ofComponent(Component component) {
        if (component == null) {
            return EMPTY;
        }
        return new TextRef(null, component);
    }

    public Component toComponent() {
        if (raw != null && raw.startsWith("@") && raw.length() > 1) {
            String key = raw.substring(1);
            String locale = activeLocaleSupplier.get();
            Optional<String> fromPack = QuestManager.getInstance().snapshot().translate(key, locale);
            if (fromPack.isPresent()) {
                return Component.literal(fromPack.get());
            }
        }
        return component != null ? component : Component.empty();
    }

    public boolean isEmpty() {
        if (raw != null && raw.startsWith("@") && raw.length() > 1) {
            return toComponent().getString().isEmpty();
        }
        return (raw != null && raw.isEmpty()) || (component != null && component.getString().isEmpty());
    }
}

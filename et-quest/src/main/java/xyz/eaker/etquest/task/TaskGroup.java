package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;

import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Ordered task group inside a {@link xyz.eaker.etquest.model.Quest}.
 * Each group corresponds 1:1 to a single Pane in the quest detail panel.
 * Groups carry a random unique {@code id} (auto-generated when omitted) for stable progress tracking.
 */
public sealed interface TaskGroup permits CheckTaskGroup, ItemTaskGroup, DimensionTaskGroup, BiomeTaskGroup {
    Codec<TaskGroup> CODEC = TaskGroupRegistry.DISPATCH_CODEC;

    String id();

    Identifier typeId();

    boolean optional();

    static String ensureId(String id) {
        if (id != null && !id.isBlank()) {
            return id;
        }
        return generateRandomId();
    }

    static String generateRandomId() {
        byte[] bytes = new byte[4];
        RandomHolder.RNG.nextBytes(bytes);
        return "g_" + HexFormat.of().formatHex(bytes);
    }

    final class RandomHolder {
        private static final SecureRandom RNG = new SecureRandom();
    }
}

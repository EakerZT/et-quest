package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import net.minecraft.resources.Identifier;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extensible registry for polymorphic {@link QuestTask} types.
 */
public final class QuestTaskRegistry {
    private static final Map<Identifier, MapCodec<? extends QuestTask>> TYPES = new ConcurrentHashMap<>();

    static {
        register(ItemTask.TYPE_ID, ItemTask.MAP_CODEC);
        register(FluidTask.TYPE_ID, FluidTask.MAP_CODEC);
        register(CheckmarkTask.TYPE_ID, CheckmarkTask.MAP_CODEC);
    }

    public static final Codec<QuestTask> DISPATCH_CODEC = Identifier.CODEC.partialDispatch(
            "type",
            task -> DataResult.success(task.typeId()),
            id -> {
                MapCodec<? extends QuestTask> codec = TYPES.get(id);
                if (codec == null) {
                    return DataResult.error(() -> "Unknown quest task type: " + id);
                }
                return DataResult.success(codec);
            }
    );

    private QuestTaskRegistry() {
    }

    public static <T extends QuestTask> void register(Identifier typeId, MapCodec<T> codec) {
        TYPES.put(typeId, codec);
    }

    public static boolean isRegistered(Identifier typeId) {
        return TYPES.containsKey(typeId);
    }

    public static Set<Identifier> registeredTypeIds() {
        return Collections.unmodifiableSet(TYPES.keySet());
    }
}

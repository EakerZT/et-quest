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
 * Registry for polymorphic {@link TaskGroup} types.
 */
public final class TaskGroupRegistry {
    private static final Map<Identifier, MapCodec<? extends TaskGroup>> TYPES = new ConcurrentHashMap<>();

    static {
        register(CheckTaskGroup.TYPE_ID, CheckTaskGroup.MAP_CODEC);
        register(ItemTaskGroup.TYPE_ID, ItemTaskGroup.MAP_CODEC);
        register(DimensionTaskGroup.TYPE_ID, DimensionTaskGroup.MAP_CODEC);
        register(BiomeTaskGroup.TYPE_ID, BiomeTaskGroup.MAP_CODEC);
    }

    public static final Codec<TaskGroup> DISPATCH_CODEC = Identifier.CODEC.partialDispatch(
            "type",
            group -> DataResult.success(group.typeId()),
            id -> {
                MapCodec<? extends TaskGroup> codec = TYPES.get(id);
                if (codec == null) {
                    return DataResult.error(() -> "Unknown task group type: " + id);
                }
                return DataResult.success(codec);
            }
    );

    private TaskGroupRegistry() {
    }

    public static <T extends TaskGroup> void register(Identifier typeId, MapCodec<T> codec) {
        TYPES.put(typeId, codec);
    }

    public static boolean isRegistered(Identifier typeId) {
        return TYPES.containsKey(typeId);
    }

    public static Set<Identifier> registeredTypeIds() {
        return Collections.unmodifiableSet(TYPES.keySet());
    }
}

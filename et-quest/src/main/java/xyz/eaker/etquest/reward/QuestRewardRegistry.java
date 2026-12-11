package xyz.eaker.etquest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import net.minecraft.resources.Identifier;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extensible registry for polymorphic {@link QuestReward} types.
 */
public final class QuestRewardRegistry {
    private static final Map<Identifier, MapCodec<? extends QuestReward>> TYPES = new ConcurrentHashMap<>();

    static {
        register(ItemReward.TYPE_ID, ItemReward.MAP_CODEC);
        register(XpReward.TYPE_ID, XpReward.MAP_CODEC);
        register(ChoiceReward.TYPE_ID, ChoiceReward.MAP_CODEC);
    }

    public static final Codec<QuestReward> DISPATCH_CODEC = Identifier.CODEC.partialDispatch(
            "type",
            reward -> DataResult.success(reward.typeId()),
            id -> {
                MapCodec<? extends QuestReward> codec = TYPES.get(id);
                if (codec == null) {
                    return DataResult.error(() -> "Unknown quest reward type: " + id);
                }
                return DataResult.success(codec);
            }
    );

    private QuestRewardRegistry() {
    }

    public static <T extends QuestReward> void register(Identifier typeId, MapCodec<T> codec) {
        TYPES.put(typeId, codec);
    }

    public static boolean isRegistered(Identifier typeId) {
        return TYPES.containsKey(typeId);
    }

    public static Set<Identifier> registeredTypeIds() {
        return Collections.unmodifiableSet(TYPES.keySet());
    }
}

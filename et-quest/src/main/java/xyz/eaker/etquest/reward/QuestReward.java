package xyz.eaker.etquest.reward;

import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.model.AutoClaimMode;

/**
 * Polymorphic quest reward.
 */
public interface QuestReward {
    Codec<QuestReward> CODEC = QuestRewardRegistry.DISPATCH_CODEC;

    String id();

    Identifier typeId();

    boolean teamReward();

    AutoClaimMode autoClaim();

    boolean excludeFromClaimAll();
}

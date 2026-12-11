package xyz.eaker.etquest.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.eaker.etquest.ETQuestMod;

/**
 * C2S request to claim a single reward, a choice reward index, or all claimable rewards.
 */
public record ClaimRewardPayload(
        String questId,
        String rewardId,
        boolean claimAll,
        int choiceIndex
) implements CustomPacketPayload {
    public static final Type<ClaimRewardPayload> TYPE = new Type<>(ETQuestMod.id("claim_reward"));

    public static final StreamCodec<ByteBuf, ClaimRewardPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ClaimRewardPayload::questId,
            ByteBufCodecs.STRING_UTF8, ClaimRewardPayload::rewardId,
            ByteBufCodecs.BOOL, ClaimRewardPayload::claimAll,
            ByteBufCodecs.VAR_INT, ClaimRewardPayload::choiceIndex,
            ClaimRewardPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package xyz.eaker.etquest.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.eaker.etquest.ETQuestMod;

/**
 * C2S request to pin or unpin a quest to the player's HUD tracker.
 */
public record PinQuestPayload(String questId, boolean pinned) implements CustomPacketPayload {
    public static final Type<PinQuestPayload> TYPE = new Type<>(ETQuestMod.id("pin_quest"));

    public static final StreamCodec<ByteBuf, PinQuestPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, PinQuestPayload::questId,
            ByteBufCodecs.BOOL, PinQuestPayload::pinned,
            PinQuestPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package xyz.eaker.etquest.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.eaker.etquest.ETQuestMod;

/**
 * C2S request to submit items/fluids or toggle a checkmark task.
 */
public record SubmitTaskPayload(String questId, String taskId) implements CustomPacketPayload {
    public static final Type<SubmitTaskPayload> TYPE = new Type<>(ETQuestMod.id("submit_task"));

    public static final StreamCodec<ByteBuf, SubmitTaskPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SubmitTaskPayload::questId,
            ByteBufCodecs.STRING_UTF8, SubmitTaskPayload::taskId,
            SubmitTaskPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

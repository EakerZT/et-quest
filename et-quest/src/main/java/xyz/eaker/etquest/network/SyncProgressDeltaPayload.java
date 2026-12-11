package xyz.eaker.etquest.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.eaker.etquest.ETQuestMod;

/**
 * S2C incremental progress update payload for minimal network overhead.
 */
public record SyncProgressDeltaPayload(
        Kind kind,
        String questId,
        String targetId,
        long numericValue
) implements CustomPacketPayload {
    public enum Kind {
        TASK_PROGRESS,
        QUEST_COMPLETED,
        TEAM_REWARD_CLAIMED,
        PERSONAL_REWARD_CLAIMED,
        QUEST_RESET,
        PIN_CHANGED
    }

    public static final Type<SyncProgressDeltaPayload> TYPE = new Type<>(ETQuestMod.id("sync_progress_delta"));

    private static final StreamCodec<ByteBuf, Kind> KIND_CODEC = ByteBufCodecs.VAR_INT.map(
            ordinal -> Kind.values()[Math.max(0, Math.min(ordinal, Kind.values().length - 1))],
            Enum::ordinal
    );

    public static final StreamCodec<ByteBuf, SyncProgressDeltaPayload> STREAM_CODEC = StreamCodec.composite(
            KIND_CODEC, SyncProgressDeltaPayload::kind,
            ByteBufCodecs.STRING_UTF8, SyncProgressDeltaPayload::questId,
            ByteBufCodecs.STRING_UTF8, SyncProgressDeltaPayload::targetId,
            ByteBufCodecs.VAR_LONG, SyncProgressDeltaPayload::numericValue,
            SyncProgressDeltaPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

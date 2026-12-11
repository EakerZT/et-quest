package xyz.eaker.etquest.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.progress.PlayerQuestData;
import xyz.eaker.etquest.progress.QuestTeamData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * S2C full progress sync sent on player login or team switch.
 */
public record SyncProgressFullPayload(
        UUID teamId,
        String teamName,
        Map<String, Long> taskProgress,
        Map<String, Long> completedQuests,
        Set<String> teamClaimedRewards,
        Set<String> personalClaimedRewards,
        Set<String> pinnedQuests
) implements CustomPacketPayload {
    public static final Type<SyncProgressFullPayload> TYPE = new Type<>(ETQuestMod.id("sync_progress_full"));

    private static final StreamCodec<ByteBuf, Map<String, Long>> STRING_LONG_MAP =
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_LONG);

    private static final StreamCodec<ByteBuf, Set<String>> STRING_SET =
            ByteBufCodecs.collection(HashSet::new, ByteBufCodecs.STRING_UTF8);

    public static final StreamCodec<ByteBuf, SyncProgressFullPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public SyncProgressFullPayload decode(ByteBuf buf) {
            UUID teamId = UUIDUtil.STREAM_CODEC.decode(buf);
            String teamName = ByteBufCodecs.STRING_UTF8.decode(buf);
            Map<String, Long> taskProgress = STRING_LONG_MAP.decode(buf);
            Map<String, Long> completedQuests = STRING_LONG_MAP.decode(buf);
            Set<String> teamClaimed = STRING_SET.decode(buf);
            Set<String> personalClaimed = STRING_SET.decode(buf);
            Set<String> pinned = STRING_SET.decode(buf);
            return new SyncProgressFullPayload(teamId, teamName, taskProgress, completedQuests, teamClaimed, personalClaimed, pinned);
        }

        @Override
        public void encode(ByteBuf buf, SyncProgressFullPayload value) {
            UUIDUtil.STREAM_CODEC.encode(buf, value.teamId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.teamName);
            STRING_LONG_MAP.encode(buf, value.taskProgress);
            STRING_LONG_MAP.encode(buf, value.completedQuests);
            STRING_SET.encode(buf, value.teamClaimedRewards);
            STRING_SET.encode(buf, value.personalClaimedRewards);
            STRING_SET.encode(buf, value.pinnedQuests);
        }
    };

    public static SyncProgressFullPayload of(QuestTeamData team, PlayerQuestData player) {
        return new SyncProgressFullPayload(
                team.teamId,
                team.name,
                Map.copyOf(team.taskProgress),
                Map.copyOf(team.completedQuests),
                Set.copyOf(team.teamClaimedRewards),
                Set.copyOf(player.claimedRewards),
                Set.copyOf(player.pinnedQuests)
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

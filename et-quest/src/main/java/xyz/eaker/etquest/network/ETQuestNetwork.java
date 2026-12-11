package xyz.eaker.etquest.network;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.io.QuestManager;
import xyz.eaker.etquest.progress.QuestProgressService;

/**
 * Registers all S2C and C2S CustomPayloads for ET Quest.
 */
public final class ETQuestNetwork {
    private static final String PROTOCOL_VERSION = "1";

    private ETQuestNetwork() {
    }

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(ETQuestMod.MOD_ID).versioned(PROTOCOL_VERSION);

        registrar.playToClient(
                SyncQuestPackPayload.TYPE,
                SyncQuestPackPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> QuestManager.getInstance().applySnapshot(
                        payload.toSnapshot(ctx.player() != null ? ctx.player().registryAccess() : null)))
        );

        registrar.playToClient(
                SyncProgressFullPayload.TYPE,
                SyncProgressFullPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientQuestState.getInstance().applyFullSync(payload))
        );

        registrar.playToClient(
                SyncProgressDeltaPayload.TYPE,
                SyncProgressDeltaPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientQuestState.getInstance().applyDelta(payload))
        );

        registrar.playToServer(
                SubmitTaskPayload.TYPE,
                SubmitTaskPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        QuestProgressService.getInstance().handleSubmitTask(serverPlayer, payload);
                    }
                })
        );

        registrar.playToServer(
                ClaimRewardPayload.TYPE,
                ClaimRewardPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        QuestProgressService.getInstance().handleClaimReward(serverPlayer, payload);
                    }
                })
        );

        registrar.playToServer(
                PinQuestPayload.TYPE,
                PinQuestPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        QuestProgressService.getInstance().handlePinQuest(serverPlayer, payload);
                    }
                })
        );
    }
}

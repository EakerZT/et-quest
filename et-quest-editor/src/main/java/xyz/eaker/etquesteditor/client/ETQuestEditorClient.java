package xyz.eaker.etquesteditor.client;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;
import xyz.eaker.etquesteditor.ETQuestEditorMod;
import xyz.eaker.etquesteditor.bridge.IconAssetService;

/**
 * Client-only entrypoint for {@code et_quest_editor}.
 * Wires the live GPU offscreen item/fluid icon renderer into {@link IconAssetService}
 * and invalidates cached icons automatically on resource pack reloads (F3+T).
 */
@Mod(value = ETQuestEditorMod.MOD_ID, dist = Dist.CLIENT)
public final class ETQuestEditorClient {
    private final ClientIconRenderer iconRenderer = new ClientIconRenderer();

    public ETQuestEditorClient(IEventBus modEventBus, ModContainer modContainer) {
        IconAssetService.setClientRenderer(iconRenderer);
        NeoForge.EVENT_BUS.addListener(iconRenderer::onRenderFramePost);
        modEventBus.addListener(this::onAddClientReloadListeners);
    }

    private void onAddClientReloadListeners(AddClientReloadListenersEvent event) {
        event.addListener(
                ETQuestEditorMod.id("icon_cache_invalidation"),
                (ResourceManagerReloadListener) rm -> IconAssetService.invalidateAllCaches()
        );
    }
}

package xyz.eaker.etquesteditor;

import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;
import xyz.eaker.etquesteditor.bridge.MainThreadBridge;
import xyz.eaker.etquesteditor.server.QuestEditorHttpServer;

import java.io.IOException;
import java.net.URI;

@Mod(ETQuestEditorMod.MOD_ID)
public final class ETQuestEditorMod {
    public static final String MOD_ID = "et_quest_editor";
    public static final Logger LOGGER = LogUtils.getLogger();

    private final MainThreadBridge bridge = new MainThreadBridge();
    private final QuestEditorHttpServer httpServer = new QuestEditorHttpServer(bridge);

    public ETQuestEditorMod(IEventBus modEventBus, ModContainer modContainer) {
        LOGGER.info("Initializing ET Quest Editor ({})", MOD_ID);
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    private void onServerStarted(ServerStartedEvent event) {
        boolean dedicated = event.getServer().isDedicatedServer();
        boolean allowDedicated = Boolean.getBoolean("et_quest_editor.allow_dedicated");
        if (dedicated && !allowDedicated) {
            LOGGER.info("ET Quest Editor HTTP server is disabled on dedicated servers by default "
                    + "(pass -Det_quest_editor.allow_dedicated=true to override).");
            return;
        }
        bridge.attachServer(event.getServer());
        try {
            httpServer.start(QuestEditorHttpServer.DEFAULT_PORT);
        } catch (IOException e) {
            LOGGER.error("Failed to start ET Quest Editor HTTP server", e);
        }
    }

    private void onServerStopping(ServerStoppingEvent event) {
        httpServer.stop();
        bridge.detachServer();
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("etquest")
                .then(Commands.literal("editor")
                        .executes(ctx -> {
                            if (!httpServer.isRunning()) {
                                ctx.getSource().sendFailure(Component.literal("ET Quest Editor server is not running."));
                                return 0;
                            }
                            String url = httpServer.editorUrl();
                            Component link = Component.literal(url).withStyle(Style.EMPTY
                                    .withColor(ChatFormatting.AQUA)
                                    .withUnderlined(true)
                                    .withClickEvent(new ClickEvent.OpenUrl(URI.create(url))));
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal("ET Quest Web Editor: ").append(link),
                                    false
                            );
                            return 1;
                        })));
    }
}

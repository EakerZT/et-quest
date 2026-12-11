package xyz.eaker.etquest;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.slf4j.Logger;
import xyz.eaker.etquest.command.ETQuestCommands;
import xyz.eaker.etquest.io.QuestManager;
import xyz.eaker.etquest.network.ETQuestNetwork;
import xyz.eaker.etquest.progress.QuestProgressService;

@Mod(ETQuestMod.MOD_ID)
public final class ETQuestMod {
    public static final String MOD_ID = "et_quest";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ETQuestMod(IEventBus modEventBus, ModContainer modContainer) {
        LOGGER.info("Initializing ET Quest ({})", MOD_ID);
        modEventBus.addListener(ETQuestNetwork::onRegisterPayloads);

        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(this::onPlayerTick);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    private void onServerStarted(ServerStartedEvent event) {
        QuestManager.getInstance().reloadFromDisk(event.getServer().registryAccess());
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        ETQuestCommands.register(event.getDispatcher());
    }

    private void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            QuestProgressService.getInstance().syncAllToPlayer(serverPlayer);
        }
    }

    private void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer && (serverPlayer.tickCount % 10 == 0)) {
            QuestProgressService.getInstance().checkPlayerTasks(serverPlayer);
        }
    }
}

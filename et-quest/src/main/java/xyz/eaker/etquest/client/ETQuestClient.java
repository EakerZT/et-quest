package xyz.eaker.etquest.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.client.toast.QuestAdvancementToast;
import xyz.eaker.etquest.client.ui.QuestScreen;
import xyz.eaker.etquest.io.QuestManager;
import xyz.eaker.etquest.model.Quest;

/**
 * Client-side mod entrypoint registering the Quest Book keybinding and vanilla-style completion Toasts.
 */
@Mod(value = ETQuestMod.MOD_ID, dist = Dist.CLIENT)
public final class ETQuestClient {
    private static final KeyMapping.Category KEY_CATEGORY = new KeyMapping.Category(ETQuestMod.id("keys"));

    public static final KeyMapping OPEN_QUEST_BOOK = new KeyMapping(
            "key.et_quest.open_quests",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            KEY_CATEGORY
    );

    public ETQuestClient(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::onRegisterKeyMappings);
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
        xyz.eaker.etquest.model.TextRef.setActiveLocaleSupplier(() -> {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.getLanguageManager() != null
                    ? mc.getLanguageManager().getSelected()
                    : "en_us";
        });
        xyz.eaker.etquest.network.ClientQuestState.getInstance()
                .addQuestCompletedListener(ETQuestClient::showQuestCompletedToast);
    }

    private void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.registerCategory(KEY_CATEGORY);
        event.register(OPEN_QUEST_BOOK);
    }

    private void onClientTick(ClientTickEvent.Post event) {
        while (OPEN_QUEST_BOOK.consumeClick()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen == null && !QuestManager.getInstance().snapshot().config().disableGui()) {
                QuestScreen.open();
            }
        }
    }

    /**
     * Displays a vanilla Advancement-style top-right Toast when a quest completes.
     */
    public static void showQuestCompletedToast(String questId) {
        Quest quest = QuestManager.getInstance().snapshot().findQuest(questId).orElse(null);
        if (quest == null || quest.disableToast()) {
            return;
        }
        Minecraft.getInstance().getToastManager().addToast(new QuestAdvancementToast(quest));
    }
}

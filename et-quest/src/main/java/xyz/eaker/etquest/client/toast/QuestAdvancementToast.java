package xyz.eaker.etquest.client.toast;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import xyz.eaker.etquest.client.ui.QuestIconResolver;
import xyz.eaker.etquest.model.Quest;

/**
 * Vanilla Advancement-style top-right toast rendered using Minecraft's native {@code toast/advancement} sprite.
 */
public final class QuestAdvancementToast implements Toast {
    private static final Identifier BACKGROUND_SPRITE = Identifier.withDefaultNamespace("toast/advancement");
    private static final long DISPLAY_TIME_MS = 5000L;

    private final ItemStack icon;
    private final Component header;
    private final Component questTitle;
    private Toast.Visibility wantedVisibility = Toast.Visibility.HIDE;

    public QuestAdvancementToast(Quest quest) {
        this.icon = QuestIconResolver.resolveQuestIcon(quest);
        this.header = Component.translatable("et_quest.toast.completed");
        this.questTitle = quest.title().toComponent();
    }

    @Override
    public Toast.Visibility getWantedVisibility() {
        return wantedVisibility;
    }

    @Override
    public void update(ToastManager manager, long fullyVisibleForMs) {
        this.wantedVisibility = fullyVisibleForMs >= DISPLAY_TIME_MS * manager.getNotificationDisplayTimeMultiplier()
                ? Toast.Visibility.HIDE
                : Toast.Visibility.SHOW;
    }

    @Override
    public SoundEvent getSoundEvent() {
        return SoundEvents.UI_TOAST_CHALLENGE_COMPLETE;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long fullyVisibleForMs) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND_SPRITE, 0, 0, this.width(), this.height());
        if (!icon.isEmpty()) {
            graphics.fakeItem(icon, 8, 8);
        }
        graphics.text(font, header, 30, 7, 0xFFFFFF00, false);
        graphics.text(font, questTitle, 30, 18, 0xFFFFFFFF, false);
    }
}

package xyz.eaker.etquest.client.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import xyz.eaker.etlib.ui.core.IUIEvent;
import xyz.eaker.etlib.ui.core.UIElement;
import xyz.eaker.etlib.ui.render.IUICanvas;

import java.util.List;

/**
 * Compact vanilla-styled bookmark ribbon icon button placed at the top-right of the detail panel.
 */
public final class BookmarkIconButton extends UIElement {
    private final Runnable onAction;

    public BookmarkIconButton(Runnable onAction) {
        this.onAction = onAction;
        this.size(18, 18);
        this.richTooltip(() -> List.of(
                Component.translatable("et_quest.ui.bookmark_group").withStyle(ChatFormatting.GOLD),
                Component.translatable("et_quest.ui.bookmark_group_hint").withStyle(ChatFormatting.GRAY)
        ));
    }

    @Override
    public void onEvent(IUIEvent event) {
        super.onEvent(event);
        if (event instanceof IUIEvent.MouseClick click && click.button() == 0) {
            if (onAction != null) {
                onAction.run();
            }
            click.consume();
        }
    }

    @Override
    protected void onRender(IUICanvas canvas) {
        int x = globalRect.x();
        int y = globalRect.y();
        int w = globalRect.width();
        int h = globalRect.height();

        boolean hovered = root != null && root.hoveredElement() == this;
        int bg = hovered ? 0xFFA6A9B0 : 0xFF8B8D94;
        canvas.drawBevelPanel(x, y, w, h, bg, 0xFFCFD1D6, 0xFF55575C, 0xFF202124);

        // Crisp procedural bookmark ribbon silhouette
        int rx = x + 5;
        int ry = y + 3;
        int ribbonFill = hovered ? 0xFFFFDF59 : 0xFFF2C94C;
        int ribbonBorder = 0xFF5C4200;

        canvas.fillRect(rx - 1, ry - 1, 10, 12, ribbonBorder);
        canvas.fillRect(rx, ry, 8, 9, ribbonFill);
        // Bottom notch
        canvas.fillRect(rx, ry + 9, 3, 2, ribbonFill);
        canvas.fillRect(rx + 5, ry + 9, 3, 2, ribbonFill);
        canvas.fillRect(rx + 3, ry + 9, 2, 2, bg);
        canvas.fillRect(rx + 3, ry + 8, 2, 1, ribbonBorder);
    }
}

package xyz.eaker.etquest.client.ui;

import xyz.eaker.etlib.ui.core.IUIEvent;
import xyz.eaker.etlib.ui.core.UIElement;
import xyz.eaker.etlib.ui.render.IUICanvas;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Compact 18x18 vanilla beveled icon button for the leftmost vertical tool rail.
 */
public final class ToolRailButton extends UIElement {
    private final String glyph;
    private final BooleanSupplier activeSupplier;
    private final BooleanSupplier badgeSupplier;
    private final Runnable onPress;

    public ToolRailButton(
            String glyph,
            Supplier<List<?>> tooltipSupplier,
            BooleanSupplier activeSupplier,
            BooleanSupplier badgeSupplier,
            Runnable onPress
    ) {
        this.glyph = glyph;
        this.activeSupplier = activeSupplier;
        this.badgeSupplier = badgeSupplier;
        this.onPress = onPress;
        this.size(18, 18);
        if (tooltipSupplier != null) {
            this.richTooltip(tooltipSupplier);
        }
    }

    @Override
    public void onEvent(IUIEvent event) {
        super.onEvent(event);
        if (event instanceof IUIEvent.MouseClick click && click.button() == 0) {
            if (onPress != null) {
                onPress.run();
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

        boolean active = activeSupplier != null && activeSupplier.getAsBoolean();
        boolean hovered = root != null && root.hoveredElement() == this;

        int bg = active ? 0xFF7B89C7 : (hovered ? 0xFFA6A9B0 : 0xFF8B8D94);
        int light = active ? 0xFFAAB6EE : 0xFFCFD1D6;
        int dark = active ? 0xFF4F5B8E : 0xFF55575C;
        canvas.drawBevelPanel(x, y, w, h, bg, light, dark, 0xFF202124);

        int gw = canvas.measureTextWidth(glyph);
        canvas.drawText(glyph, x + (w - gw) / 2, y + (h - canvas.fontHeight()) / 2 + 1, 0xFFFFFFFF, true);

        if (badgeSupplier != null && badgeSupplier.getAsBoolean()) {
            canvas.fillRect(x + w - 6, y + 1, 5, 5, 0xFFFFCC00);
            canvas.drawBorder(x + w - 6, y + 1, 5, 5, 0xFF5A3B00);
        }
    }
}

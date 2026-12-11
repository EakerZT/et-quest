package xyz.eaker.etquest.client.ui;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import xyz.eaker.etlib.ui.core.Constraints;
import xyz.eaker.etlib.ui.core.IUIEvent;
import xyz.eaker.etlib.ui.core.Size;
import xyz.eaker.etlib.ui.core.UIElement;
import xyz.eaker.etlib.ui.render.IUICanvas;
import xyz.eaker.etlib.ui.render.ThemeSlot;
import xyz.eaker.etquest.model.Chapter;

import java.util.function.BooleanSupplier;

/**
 * Full-width vanilla-styled chapter button with both the 16x16 item icon and title inside the button.
 */
public final class ChapterTabButton extends UIElement {
    private final Chapter chapter;
    private final BooleanSupplier selectedSupplier;
    private final BooleanSupplier hasUnclaimedSupplier;
    private final Runnable onSelect;

    public ChapterTabButton(
            Chapter chapter,
            BooleanSupplier selectedSupplier,
            BooleanSupplier hasUnclaimedSupplier,
            Runnable onSelect
    ) {
        this.chapter = chapter;
        this.selectedSupplier = selectedSupplier;
        this.hasUnclaimedSupplier = hasUnclaimedSupplier;
        this.onSelect = onSelect;
        this.height(20);
    }

    @Override
    protected Size onMeasure(Constraints constraints) {
        int w = constraints.hasBoundedWidth() ? constraints.maxW() : 132;
        return new Size(Math.max(40, w), 20);
    }

    @Override
    public void onEvent(IUIEvent event) {
        super.onEvent(event);
        if (event instanceof IUIEvent.MouseClick click && click.button() == 0) {
            if (onSelect != null) {
                onSelect.run();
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

        boolean selected = selectedSupplier.getAsBoolean();
        boolean hovered = !selected && root != null && root.hoveredElement() == this;

        // Selected chapter renders in vanilla disabled button state
        String slotKey = selected
                ? ThemeSlot.BUTTON_DISABLED
                : (hovered ? ThemeSlot.BUTTON_HOVER : ThemeSlot.BUTTON);

        if (!canvas.drawThemed(slotKey, x, y, w, h)) {
            int bg;
            int light;
            int dark;
            int border;
            if (selected) {
                bg = 0xFF4F4F4F;
                light = 0xFF3E3E3E;
                dark = 0xFF3E3E3E;
                border = 0xFF202124;
            } else if (hovered) {
                bg = 0xFF9C9FA6;
                light = 0xFFC8CBD1;
                dark = 0xFF66686E;
                border = 0xFF202124;
            } else {
                bg = 0xFF84868C;
                light = 0xFFAEB0B5;
                dark = 0xFF55575C;
                border = 0xFF202124;
            }
            canvas.drawBevelPanel(x, y, w, h, bg, light, dark, border);
        }

        int textColor = selected ? 0xFFA0A0A0 : 0xFFFFFFFF;

        ItemStack icon = QuestIconResolver.resolveIcon(chapter.icon());
        if (icon.isEmpty()) {
            icon = new ItemStack(Items.BOOK);
        }
        canvas.drawItem(icon, x + 3, y + 2, null);

        boolean hasUnclaimed = hasUnclaimedSupplier != null && hasUnclaimedSupplier.getAsBoolean();
        int badgeReserve = hasUnclaimed ? 12 : 0;

        int textX = x + 22;
        int maxTextW = Math.max(8, w - 26 - badgeReserve);
        String title = chapter.title().toComponent().getString();
        String clipped = clipText(canvas, title, maxTextW);
        int textY = y + (h - canvas.fontHeight()) / 2 + 1;
        canvas.drawText(clipped, textX, textY, textColor, !selected);

        if (hasUnclaimed) {
            int exW = canvas.measureTextWidth("!");
            canvas.drawText("!", x + w - exW - 5, textY, 0xFFFFD83B, true);
        }
    }

    private static String clipText(IUICanvas canvas, String text, int maxWidth) {
        if (maxWidth <= 8 || canvas.measureTextWidth(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        int ellipsisW = canvas.measureTextWidth(ellipsis);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (canvas.measureTextWidth(sb.toString() + c) + ellipsisW > maxWidth) {
                break;
            }
            sb.append(c);
        }
        return sb + ellipsis;
    }
}

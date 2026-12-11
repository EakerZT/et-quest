package xyz.eaker.etquest.client.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import xyz.eaker.etlib.ui.core.IResourceHoverable;
import xyz.eaker.etlib.ui.core.UIElement;
import xyz.eaker.etlib.ui.render.IUICanvas;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Vanilla-styled item or fluid display slot implementing {@link IResourceHoverable}
 * with full native MC tooltips and JIV R (Recipes) / U (Uses) / A (Bookmark) hotkey support.
 */
public final class QuestResourceSlot extends UIElement implements IResourceHoverable {
    private final Supplier<Object> resourceSupplier;
    private final Supplier<String> countOverlaySupplier;
    private final BooleanSupplier completedSupplier;

    public QuestResourceSlot(
            Supplier<Object> resourceSupplier,
            Supplier<String> countOverlaySupplier,
            BooleanSupplier completedSupplier
    ) {
        this.resourceSupplier = resourceSupplier;
        this.countOverlaySupplier = countOverlaySupplier;
        this.completedSupplier = completedSupplier;
        this.size(20, 20);
        this.richTooltip(this::buildNativeTooltip);
        this.tooltipItemContext(() -> {
            Object res = resourceSupplier.get();
            return (res instanceof ItemStack stack && !stack.isEmpty()) ? stack : null;
        });
    }

    private List<?> buildNativeTooltip() {
        Object res = resourceSupplier.get();
        Minecraft mc = Minecraft.getInstance();
        if (res instanceof ItemStack stack && !stack.isEmpty()) {
            return Screen.getTooltipFromItem(mc, stack);
        }
        if (res instanceof FluidStack fluid && !fluid.isEmpty()) {
            return List.of(
                    fluid.getHoverName(),
                    Component.literal(fluid.getAmount() + " mB").withStyle(ChatFormatting.GRAY)
            );
        }
        return List.of();
    }

    @Override
    public Object hoveredResource() {
        Object res = resourceSupplier.get();
        if (res instanceof ItemStack stack) {
            return stack.isEmpty() ? null : stack;
        }
        if (res instanceof FluidStack fluid) {
            return fluid.isEmpty() ? null : fluid;
        }
        return res;
    }

    @Override
    protected void onRender(IUICanvas canvas) {
        int x = globalRect.x();
        int y = globalRect.y();
        int w = globalRect.width();
        int h = globalRect.height();

        canvas.drawSlotBackground(x, y, w, h);

        Object res = resourceSupplier.get();
        String overlay = countOverlaySupplier != null ? countOverlaySupplier.get() : null;
        if (res instanceof ItemStack stack && !stack.isEmpty()) {
            canvas.drawItem(stack, x + 2, y + 2, overlay);
        } else if (res instanceof FluidStack fluid && !fluid.isEmpty()) {
            if (!canvas.drawFluid(fluid, x + 2, y + 2, w - 4, h - 4)) {
                canvas.fillRect(x + 2, y + 2, w - 4, h - 4, 0xFF3377CC);
            }
            if (overlay != null && !overlay.isEmpty()) {
                canvas.drawText(overlay, x + 2, y + h - 9, 0xFFFFFFFF, true);
            }
        }

        if (root != null && root.hoveredElement() == this) {
            canvas.fillRect(x + 1, y + 1, w - 2, h - 2, 0x40FFFFFF);
        }
    }
}

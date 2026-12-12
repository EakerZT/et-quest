package xyz.eaker.etquest.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import xyz.eaker.etlib.api.ui.GuiGraphicsCanvas;
import xyz.eaker.etlib.ui.core.Constraints;
import xyz.eaker.etlib.ui.core.IUIEvent;
import xyz.eaker.etlib.ui.core.Size;
import xyz.eaker.etlib.ui.core.UIElement;
import xyz.eaker.etlib.ui.render.IUICanvas;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.DependencyRequirement;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestDependency;
import xyz.eaker.etquest.model.QuestLink;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.model.QuestShape;
import xyz.eaker.etquest.network.ClientQuestState;
import xyz.eaker.etquest.progress.PlayerQuestData;
import xyz.eaker.etquest.progress.QuestStateEvaluator;
import xyz.eaker.etquest.progress.QuestStatus;
import xyz.eaker.etquest.progress.QuestTeamData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Interactive quest tree canvas supporting smooth pan, mouse-centered zoom,
 * dependency path highlighting, and automatic camera avoidance when the right drawer opens.
 */
public final class QuestCanvasElement extends UIElement {
    private static final double WORLD_UNIT_PX = 42.0;
    private static final double NODE_BASE_SIZE = 26.0;
    private static final double MIN_ZOOM = 0.45;
    private static final double MAX_ZOOM = 2.25;
    private static final Identifier DEPENDENCY_LINE_TEXTURE =
            Identifier.fromNamespaceAndPath(ETQuestMod.MOD_ID, "textures/gui/dependency_line.png");
    private static final int LINE_TEX_W = 64;
    private static final int LINE_TEX_H = 8;

    private final Map<String, ItemStack> iconCache = new HashMap<>();
    private String iconCachePackHash = "";
    private long iconCacheSecond = -1L;

    private ItemStack cachedQuestIcon(QuestPackSnapshot snapshot, Quest quest) {
        long nowSec = System.currentTimeMillis() / 1000L;
        if (!iconCachePackHash.equals(snapshot.packHash()) || iconCacheSecond != nowSec) {
            iconCache.clear();
            iconCachePackHash = snapshot.packHash();
            iconCacheSecond = nowSec;
        }
        return iconCache.computeIfAbsent(quest.id(), k -> QuestIconResolver.resolveQuestIcon(quest));
    }

    private final Supplier<Chapter> chapterSupplier;
    private final Supplier<String> selectedQuestIdSupplier;
    private final Consumer<Quest> onSelectQuest;
    private final Consumer<String> onJumpToQuestId;
    private final Runnable onClearSelection;

    private double camX = 0.0;
    private double camY = 0.0;
    private double targetCamX = 0.0;
    private double targetCamY = 0.0;
    private double zoom = 1.0;

    private double lastMouseX = -1;
    private double lastMouseY = -1;
    private boolean dragging = false;
    private double dragDistance = 0.0;
    private String hoveredQuestId = null;

    // Vanilla-style freezeable node tooltip state
    private String frozenTooltipQuestId = null;
    private int frozenTooltipX = 0;
    private int frozenTooltipY = 0;
    private int lastTooltipX = 0;
    private int lastTooltipY = 0;
    private int lastTooltipW = 0;
    private int lastTooltipH = 0;
    private boolean lastTooltipVisible = false;
    private final List<TooltipDepHitbox> tooltipDepHitboxes = new ArrayList<>();

    private record TooltipDepHitbox(String questId, int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public void clearFrozenTooltip() {
        this.frozenTooltipQuestId = null;
        this.lastTooltipVisible = false;
        this.tooltipDepHitboxes.clear();
    }

    public boolean isTooltipFrozen() {
        return this.frozenTooltipQuestId != null;
    }

    public boolean handleFrozenTooltipClick(double mx, double my, int button) {
        if (frozenTooltipQuestId == null || !lastTooltipVisible) {
            return false;
        }
        boolean insideBox = mx >= lastTooltipX && mx < lastTooltipX + lastTooltipW
                && my >= lastTooltipY && my < lastTooltipY + lastTooltipH;
        if (insideBox) {
            if (button == 0) {
                for (TooltipDepHitbox hitbox : tooltipDepHitboxes) {
                    if (hitbox.contains(mx, my)) {
                        String targetId = hitbox.questId();
                        clearFrozenTooltip();
                        onJumpToQuestId.accept(targetId);
                        return true;
                    }
                }
            }
            return true;
        }
        clearFrozenTooltip();
        return false;
    }

    public void renderTooltipOverlay(
            GuiGraphicsExtractor graphics,
            Font font,
            int screenW,
            int screenH,
            int mouseX,
            int mouseY
    ) {
        Chapter chapter = chapterSupplier.get();
        if (chapter == null) {
            clearFrozenTooltip();
            return;
        }
        ClientQuestState state = ClientQuestState.getInstance();
        QuestPackSnapshot snapshot = state.snapshot();
        QuestTeamData team = state.teamData();

        Quest hovered = findQuestAt(chapter, snapshot, team, mouseX, mouseY);
        boolean shiftDown = Minecraft.getInstance().hasShiftDown();

        if (frozenTooltipQuestId != null) {
            Quest frozenQuest = snapshot.findQuest(frozenTooltipQuestId).orElse(null);
            if (frozenQuest == null || frozenQuest.dependencies().isEmpty()) {
                clearFrozenTooltip();
            } else if (!shiftDown) {
                boolean insideBox = lastTooltipVisible
                        && mouseX >= lastTooltipX - 2 && mouseX <= lastTooltipX + lastTooltipW + 2
                        && mouseY >= lastTooltipY - 2 && mouseY <= lastTooltipY + lastTooltipH + 2;
                boolean stillOnNode = hovered != null && frozenTooltipQuestId.equals(hovered.id());
                if (!insideBox && !stillOnNode) {
                    clearFrozenTooltip();
                }
            }
        } else if (hovered != null && !hovered.dependencies().isEmpty() && shiftDown) {
            frozenTooltipQuestId = hovered.id();
            frozenTooltipX = mouseX + 12;
            frozenTooltipY = mouseY - 12;
        }

        boolean frozen = frozenTooltipQuestId != null;
        Quest activeQuest = frozen
                ? snapshot.findQuest(frozenTooltipQuestId).orElse(null)
                : hovered;
        if (activeQuest == null) {
            lastTooltipVisible = false;
            tooltipDepHitboxes.clear();
            return;
        }

        String title = activeQuest.title().toComponent().getString();
        if (title.isEmpty()) {
            title = activeQuest.id();
        }

        List<QuestDependency> deps = activeQuest.dependencies();
        boolean hasDeps = !deps.isEmpty();

        String prereqHeader = null;
        List<String> depLabels = new ArrayList<>();
        List<Boolean> depDoneFlags = new ArrayList<>();
        String hintLine = null;

        int maxTextW = font.width(title);
        if (hasDeps) {
            boolean isOr = activeQuest.dependencyRequirement() == DependencyRequirement.ONE_COMPLETED
                    || activeQuest.dependencyRequirement() == DependencyRequirement.ONE_STARTED;
            String modeLabel = Component.translatable(
                    isOr ? "et_quest.ui.tooltip.dep_mode.or" : "et_quest.ui.tooltip.dep_mode.and"
            ).getString();
            prereqHeader = Component.translatable("et_quest.ui.tooltip.prerequisites", modeLabel).getString();
            maxTextW = Math.max(maxTextW, font.width(prereqHeader));

            for (QuestDependency depRef : deps) {
                Quest depQuest = snapshot.findQuest(depRef.id()).orElse(null);
                String depName = depQuest != null ? depQuest.title().toComponent().getString() : depRef.id();
                if (depName.isEmpty()) {
                    depName = depRef.id();
                }
                String line = "- " + depName;
                depLabels.add(line);
                depDoneFlags.add(team.isQuestCompleted(depRef.id()));
                maxTextW = Math.max(maxTextW, font.width(line));
            }

            hintLine = Component.translatable(
                    frozen ? "et_quest.ui.tooltip.frozen_hint" : "et_quest.ui.tooltip.hold_shift"
            ).getString();
            maxTextW = Math.max(maxTextW, font.width(hintLine));
        }

        int padX = 6;
        int padY = 5;
        int lineH = 10;
        int boxW = maxTextW + padX * 2;
        int boxH = padY * 2 + lineH;
        if (hasDeps) {
            boxH += 2 + lineH + deps.size() * lineH + 3 + lineH;
        }

        int tx;
        int ty;
        if (frozen) {
            tx = Math.max(4, Math.min(screenW - boxW - 4, frozenTooltipX));
            ty = Math.max(4, Math.min(screenH - boxH - 4, frozenTooltipY));
            frozenTooltipX = tx;
            frozenTooltipY = ty;
        } else {
            tx = mouseX + 12;
            if (tx + boxW > screenW - 4) {
                tx = mouseX - boxW - 12;
            }
            tx = Math.max(4, Math.min(screenW - boxW - 4, tx));
            ty = Math.max(4, Math.min(screenH - boxH - 4, mouseY - 12));
        }

        lastTooltipX = tx;
        lastTooltipY = ty;
        lastTooltipW = boxW;
        lastTooltipH = boxH;
        lastTooltipVisible = true;
        tooltipDepHitboxes.clear();

        drawVanillaTooltipBox(graphics, tx, ty, boxW, boxH, frozen);

        int curY = ty + padY;
        graphics.text(font, title, tx + padX, curY, 0xFFFFFFFF, true);
        curY += lineH;

        if (hasDeps) {
            curY += 2;
            graphics.text(font, prereqHeader, tx + padX, curY, 0xFFCCCCCC, true);
            curY += lineH;

            for (int i = 0; i < deps.size(); i++) {
                String depId = deps.get(i).id();
                String label = depLabels.get(i);
                boolean done = depDoneFlags.get(i);
                int color = done ? 0xFF55FF55 : 0xFFFF5555;

                TooltipDepHitbox hitbox = new TooltipDepHitbox(depId, tx + 3, curY - 1, boxW - 6, lineH);
                tooltipDepHitboxes.add(hitbox);

                if (frozen && hitbox.contains(mouseX, mouseY)) {
                    graphics.fill(hitbox.x(), hitbox.y(), hitbox.x() + hitbox.w(), hitbox.y() + hitbox.h(), 0x38FFFFFF);
                    color = done ? 0xFF88FF88 : 0xFFFF8888;
                }
                graphics.text(font, label, tx + padX, curY, color, true);
                curY += lineH;
            }

            curY += 3;
            graphics.text(font, hintLine, tx + padX, curY, frozen ? 0xFF88AAFF : 0xFF888888, true);
        }
    }

    private static void drawVanillaTooltipBox(
            GuiGraphicsExtractor graphics,
            int x, int y, int w, int h,
            boolean frozen
    ) {
        int bg = 0xF0100010;
        int borderTop = frozen ? 0xA07050FF : 0x505000FF;
        int borderBottom = frozen ? 0xA03828AA : 0x5028007F;

        // Vanilla cross-corner tooltip background
        graphics.fill(x + 1, y, x + w - 1, y + 1, bg);
        graphics.fill(x + 1, y + h - 1, x + w - 1, y + h, bg);
        graphics.fill(x, y + 1, x + w, y + h - 1, bg);

        // Vanilla purple gradient inner border
        graphics.fill(x + 1, y + 1, x + w - 1, y + 2, borderTop);
        graphics.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, borderBottom);
        graphics.fillGradient(x + 1, y + 2, x + 2, y + h - 2, borderTop, borderBottom);
        graphics.fillGradient(x + w - 2, y + 2, x + w - 1, y + h - 2, borderTop, borderBottom);
    }

    public QuestCanvasElement(
            Supplier<Chapter> chapterSupplier,
            Supplier<String> selectedQuestIdSupplier,
            Consumer<Quest> onSelectQuest,
            Consumer<String> onJumpToQuestId,
            Runnable onClearSelection
    ) {
        this.chapterSupplier = chapterSupplier;
        this.selectedQuestIdSupplier = selectedQuestIdSupplier;
        this.onSelectQuest = onSelectQuest;
        this.onJumpToQuestId = onJumpToQuestId;
        this.onClearSelection = onClearSelection;
        this.clipsChildren = true;
    }

    public void centerOnChapter() {
        Chapter chapter = chapterSupplier.get();
        if (chapter == null || chapter.quests().isEmpty()) {
            camX = targetCamX = 0.0;
            camY = targetCamY = 0.0;
            return;
        }
        double sumX = 0.0;
        double sumY = 0.0;
        for (Quest q : chapter.quests()) {
            sumX += q.x();
            sumY += q.y();
        }
        targetCamX = sumX / chapter.quests().size();
        targetCamY = sumY / chapter.quests().size();
        camX = targetCamX;
        camY = targetCamY;
    }

    public void focusQuest(Quest quest, boolean immediate) {
        if (quest == null) {
            return;
        }
        targetCamX = quest.x();
        targetCamY = quest.y();
        if (immediate) {
            camX = targetCamX;
            camY = targetCamY;
        }
    }

    /**
     * Smoothly shifts the camera left if the clicked node would sit too close to the right drawer.
     */
    public void ensureNodeAvoidsRightEdge(Quest quest) {
        if (quest == null || globalRect.width() <= 0) {
            return;
        }
        double screenX = worldToScreenX(quest.x());
        double safeRight = globalRect.x() + globalRect.width() * 0.65;
        if (screenX > safeRight) {
            double shiftPx = screenX - (globalRect.x() + globalRect.width() * 0.45);
            targetCamX += shiftPx / (WORLD_UNIT_PX * zoom);
        }
    }

    public void adjustZoom(double factor) {
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * factor));
    }

    public double zoom() {
        return zoom;
    }

    public double camX() {
        return targetCamX;
    }

    public double camY() {
        return targetCamY;
    }

    public void restoreCamera(double x, double y, double z) {
        this.camX = this.targetCamX = x;
        this.camY = this.targetCamY = y;
        this.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, z));
    }

    public void setMousePosition(double mx, double my) {
        this.lastMouseX = mx;
        this.lastMouseY = my;
    }

    public void fitChapterToView() {
        Chapter chapter = chapterSupplier.get();
        if (chapter == null || chapter.quests().isEmpty() || globalRect.width() <= 0 || globalRect.height() <= 0) {
            centerOnChapter();
            return;
        }
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (Quest q : chapter.quests()) {
            minX = Math.min(minX, q.x());
            maxX = Math.max(maxX, q.x());
            minY = Math.min(minY, q.y());
            maxY = Math.max(maxY, q.y());
        }
        targetCamX = (minX + maxX) * 0.5;
        targetCamY = (minY + maxY) * 0.5;
        camX = targetCamX;
        camY = targetCamY;
        double spanX = Math.max(2.0, (maxX - minX) + 2.5);
        double spanY = Math.max(2.0, (maxY - minY) + 2.5);
        double zx = globalRect.width() / (spanX * WORLD_UNIT_PX);
        double zy = globalRect.height() / (spanY * WORLD_UNIT_PX);
        zoom = Math.max(MIN_ZOOM, Math.min(1.35, Math.min(zx, zy)));
    }

    @Override
    protected Size onMeasure(Constraints constraints) {
        int w = constraints.maxW() == Constraints.UNBOUNDED ? 260 : constraints.maxW();
        int h = constraints.maxH() == Constraints.UNBOUNDED ? 180 : constraints.maxH();
        return new Size(Math.max(120, w), Math.max(120, h));
    }

    @Override
    protected void onTick() {
        camX += (targetCamX - camX) * 0.25;
        camY += (targetCamY - camY) * 0.25;
    }

    @Override
    public void onEvent(IUIEvent event) {
        super.onEvent(event);
        switch (event) {
            case IUIEvent.MouseClick click -> {
                if (click.button() == 0 || click.button() == 2) {
                    if (!dragging || dragDistance < 4.0) {
                        handleCanvasClick(click.mouseX(), click.mouseY());
                    }
                    dragging = false;
                    dragDistance = 0.0;
                    click.consume();
                }
            }
            case IUIEvent.MouseDrag drag -> {
                if (drag.button() == 0 || drag.button() == 2) {
                    dragging = true;
                    dragDistance += Math.hypot(drag.dragX(), drag.dragY());
                    double dxWorld = drag.dragX() / (WORLD_UNIT_PX * zoom);
                    double dyWorld = drag.dragY() / (WORLD_UNIT_PX * zoom);
                    camX -= dxWorld;
                    camY -= dyWorld;
                    targetCamX = camX;
                    targetCamY = camY;
                    drag.consume();
                }
            }
            case IUIEvent.MouseScroll scroll -> {
                double oldZoom = zoom;
                double factor = scroll.deltaY() > 0 ? 1.12 : (1.0 / 1.12);
                zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * factor));
                if (Math.abs(zoom - oldZoom) > 1e-4) {
                    double mx = scroll.mouseX();
                    double my = scroll.mouseY();
                    double worldBeforeX = screenToWorldX(mx, oldZoom);
                    double worldBeforeY = screenToWorldY(my, oldZoom);
                    double worldAfterX = screenToWorldX(mx, zoom);
                    double worldAfterY = screenToWorldY(my, zoom);
                    camX += (worldBeforeX - worldAfterX);
                    camY += (worldBeforeY - worldAfterY);
                    targetCamX = camX;
                    targetCamY = camY;
                }
                scroll.consume();
            }
            default -> {}
        }
    }

    private void handleCanvasClick(double mx, double my) {
        Chapter chapter = chapterSupplier.get();
        if (chapter == null) {
            return;
        }
        ClientQuestState state = ClientQuestState.getInstance();
        QuestPackSnapshot snapshot = state.snapshot();

        Quest hitQuest = findQuestAt(chapter, snapshot, state.teamData(), mx, my);
        if (hitQuest != null) {
            onSelectQuest.accept(hitQuest);
            focusQuest(hitQuest, false);
            return;
        }

        QuestLink hitLink = findLinkAt(chapter, mx, my);
        if (hitLink != null) {
            onJumpToQuestId.accept(hitLink.linkedQuest());
            return;
        }

        onClearSelection.run();
    }

    @Override
    protected void onRender(IUICanvas canvas) {
        int x = globalRect.x();
        int y = globalRect.y();
        int w = globalRect.width();
        int h = globalRect.height();

        // Classic medium-dark vanilla gray canvas backdrop
        canvas.fillRect(x, y, w, h, 0xFF4D4F54);
        canvas.drawBorder(x, y, w, h, 0xFF232428);

        canvas.pushScissor(globalRect);
        drawSubtleGrid(canvas, x, y, w, h);

        Chapter chapter = chapterSupplier.get();
        if (chapter != null) {
            ClientQuestState state = ClientQuestState.getInstance();
            QuestPackSnapshot snapshot = state.snapshot();
            QuestTeamData team = state.teamData();
            PlayerQuestData player = state.playerData();

            Quest hovered = findQuestAt(chapter, snapshot, team, lastMouseX, lastMouseY);
            hoveredQuestId = hovered != null ? hovered.id() : null;

            // 1. Dependency lines (keep static colors, do not alter on hover)
            drawDependencyLines(canvas, chapter, snapshot, team);

            // 2. Quest nodes (only draw outline border on hover/select, never dim neighbors)
            for (Quest quest : chapter.quests()) {
                if (!QuestStateEvaluator.isQuestVisible(snapshot, quest, team)) {
                    continue;
                }
                QuestStatus status = QuestStateEvaluator.getQuestStatus(snapshot, quest, team, player);
                boolean selected = quest.id().equals(selectedQuestIdSupplier.get());
                boolean isHovered = quest.id().equals(hoveredQuestId);
                QuestShape shape = snapshot.effectiveShape(chapter, quest);
                drawQuestNode(canvas, snapshot, quest, shape, status, selected, isHovered);
            }

            // 3. Cross-chapter quest links
            for (QuestLink link : chapter.questLinks()) {
                Quest linked = snapshot.findQuest(link.linkedQuest()).orElse(null);
                if (linked != null) {
                    drawQuestLinkNode(canvas, snapshot, link, linked);
                }
            }
        }
        canvas.popScissor();
    }

    private void drawSubtleGrid(IUICanvas canvas, int x, int y, int w, int h) {
        double step = WORLD_UNIT_PX * zoom;
        if (step < 14.0) {
            return;
        }
        double originX = worldToScreenX(0.0);
        double originY = worldToScreenY(0.0);
        double startX = originX - Math.floor((originX - x) / step) * step;
        double startY = originY - Math.floor((originY - y) / step) * step;
        int gridColor = 0x16FFFFFF;
        for (double gx = startX; gx < x + w; gx += step) {
            canvas.fillRect((int) gx, y, 1, h, gridColor);
        }
        for (double gy = startY; gy < y + h; gy += step) {
            canvas.fillRect(x, (int) gy, w, 1, gridColor);
        }
    }

    private void drawDependencyLines(
            IUICanvas canvas,
            Chapter chapter,
            QuestPackSnapshot snapshot,
            QuestTeamData team
    ) {
        for (Quest quest : chapter.quests()) {
            if (quest.hideDependencyLines() || chapter.defaultHideDependencyLines()) {
                continue;
            }
            if (!QuestStateEvaluator.isQuestVisible(snapshot, quest, team)) {
                continue;
            }
            int x2 = (int) Math.round(worldToScreenX(quest.x()));
            int y2 = (int) Math.round(worldToScreenY(quest.y()));

            for (QuestDependency depRef : quest.dependencies()) {
                if (depRef.hideLine()) {
                    continue;
                }
                String depId = depRef.id();
                Quest dep = snapshot.findQuest(depId).orElse(null);
                if (dep == null) {
                    continue;
                }
                // Only draw lines for dependencies in the same chapter
                if (snapshot.findChapterOfQuest(depId).map(c -> !c.id().equals(chapter.id())).orElse(true)) {
                    continue;
                }
                if (!QuestStateEvaluator.isQuestVisible(snapshot, dep, team)) {
                    continue;
                }
                int x1 = (int) Math.round(worldToScreenX(dep.x()));
                int y1 = (int) Math.round(worldToScreenY(dep.y()));

                boolean depDone = team.isQuestCompleted(depId);
                boolean isMainline = !quest.optional() && !dep.optional();
                double halfW = isMainline
                        ? Math.max(2.0, Math.min(4.5, 3.0 * zoom))
                        : Math.max(1.0, Math.min(2.2, 1.4 * zoom));

                // Frustum culling: skip dependency lines completely outside the canvas viewport
                int margin = (int) Math.ceil(halfW) + 2;
                int minX = Math.min(x1, x2) - margin;
                int maxX = Math.max(x1, x2) + margin;
                int minY = Math.min(y1, y2) - margin;
                int maxY = Math.max(y1, y2) + margin;
                if (maxX < globalRect.x() || minX > globalRect.x() + globalRect.width()
                        || maxY < globalRect.y() || minY > globalRect.y() + globalRect.height()) {
                    continue;
                }

                int tintColor = depDone ? 0xFF28B84C : 0xFFC82828;
                drawTexturedDependencyLine(canvas, x1, y1, x2, y2, halfW, tintColor);
            }
        }
    }

    private void drawQuestNode(
            IUICanvas canvas,
            QuestPackSnapshot snapshot,
            Quest quest,
            QuestShape shape,
            QuestStatus status,
            boolean selected,
            boolean hovered
    ) {
        int nodeSize = Math.max(14, (int) Math.round(NODE_BASE_SIZE * quest.size() * zoom));
        int cx = (int) Math.round(worldToScreenX(quest.x()));
        int cy = (int) Math.round(worldToScreenY(quest.y()));
        int left = cx - nodeSize / 2;
        int top = cy - nodeSize / 2;

        // Frustum culling
        if (left + nodeSize < globalRect.x() || left > globalRect.x() + globalRect.width()
                || top + nodeSize < globalRect.y() || top > globalRect.y() + globalRect.height()) {
            return;
        }

        int bgColor;
        int borderColor;
        double pulse = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 320.0);
        switch (status) {
            case LOCKED -> {
                bgColor = 0xFF3A3D44;
                borderColor = 0xFF22242A;
            }
            case AVAILABLE, IN_PROGRESS -> {
                // Red pulsing for unlocked, incomplete quests
                bgColor = lerpColor(0xFF7D1B1B, 0xFFD92B2B, pulse);
                borderColor = lerpColor(0xFF450B0B, 0xFFFF5A5A, pulse);
            }
            case COMPLETED_UNCLAIMED -> {
                // Blue pulsing for completed quests with unclaimed rewards
                bgColor = lerpColor(0xFF1D4F91, 0xFF3B9CFF, pulse);
                borderColor = lerpColor(0xFF0E2B54, 0xFF82C8FF, pulse);
            }
            case COMPLETED -> {
                // Solid green for completed & claimed quests
                bgColor = 0xFF2E7D4F;
                borderColor = 0xFF6EE096;
            }
            default -> {
                bgColor = 0xFF7B7F88;
                borderColor = 0xFF2E3138;
            }
        }

        if (shape != QuestShape.NONE) {
            drawShapedNodeFrame(canvas, shape, left, top, nodeSize, bgColor, borderColor);
            if (selected) {
                canvas.drawBorder(left - 1, top - 1, nodeSize + 2, nodeSize + 2, 0xFFFFFFFF);
            } else if (hovered) {
                canvas.drawBorder(left - 1, top - 1, nodeSize + 2, nodeSize + 2, 0xCCFFFFFF);
            }
        }

        ItemStack icon = cachedQuestIcon(snapshot, quest);
        if (!icon.isEmpty()) {
            int ix = cx - 8;
            int iy = cy - 8;
            float iconScale = (float) Math.max(0.35, Math.min(4.0, (nodeSize / NODE_BASE_SIZE) * quest.iconScale()));
            if (Math.abs(iconScale - 1.0f) > 0.01f) {
                canvas.pushScale(iconScale, iconScale, cx, cy);
                canvas.drawItem(icon, ix, iy, null);
                canvas.popScale();
            } else {
                canvas.drawItem(icon, ix, iy, null);
            }
        }
    }

    private void drawQuestLinkNode(IUICanvas canvas, QuestPackSnapshot snapshot, QuestLink link, Quest linked) {
        int nodeSize = Math.max(14, (int) Math.round(NODE_BASE_SIZE * link.size() * zoom));
        int cx = (int) Math.round(worldToScreenX(link.x()));
        int cy = (int) Math.round(worldToScreenY(link.y()));
        int left = cx - nodeSize / 2;
        int top = cy - nodeSize / 2;

        canvas.drawBevelPanel(left, top, nodeSize, nodeSize, 0xFF4B4470, 0x44FFFFFF, 0x44000000, 0xFFAA99FF);
        ItemStack icon = cachedQuestIcon(snapshot, linked);
        if (!icon.isEmpty()) {
            float iconScale = (float) Math.max(0.35, Math.min(4.0, nodeSize / NODE_BASE_SIZE));
            if (Math.abs(iconScale - 1.0f) > 0.01f) {
                canvas.pushScale(iconScale, iconScale, cx, cy);
                canvas.drawItem(icon, cx - 8, cy - 8, null);
                canvas.popScale();
            } else {
                canvas.drawItem(icon, cx - 8, cy - 8, null);
            }
        }
        canvas.drawText("↗", left + nodeSize - 7, top + 1, 0xFFEEDDFF, true);
    }

    private Quest findQuestAt(Chapter chapter, QuestPackSnapshot snapshot, QuestTeamData team, double mx, double my) {
        if (!globalRect.contains(mx, my)) {
            return null;
        }
        List<Quest> quests = chapter.quests();
        for (int i = quests.size() - 1; i >= 0; i--) {
            Quest quest = quests.get(i);
            if (!QuestStateEvaluator.isQuestVisible(snapshot, quest, team)) {
                continue;
            }
            double half = Math.max(7.0, NODE_BASE_SIZE * quest.size() * zoom * 0.5);
            double cx = worldToScreenX(quest.x());
            double cy = worldToScreenY(quest.y());
            if (Math.abs(mx - cx) <= half && Math.abs(my - cy) <= half) {
                return quest;
            }
        }
        return null;
    }

    private QuestLink findLinkAt(Chapter chapter, double mx, double my) {
        if (!globalRect.contains(mx, my)) {
            return null;
        }
        for (QuestLink link : chapter.questLinks()) {
            double half = Math.max(7.0, NODE_BASE_SIZE * link.size() * zoom * 0.5);
            double cx = worldToScreenX(link.x());
            double cy = worldToScreenY(link.y());
            if (Math.abs(mx - cx) <= half && Math.abs(my - cy) <= half) {
                return link;
            }
        }
        return null;
    }

    private Set<String> computeHighlightedIds(QuestPackSnapshot snapshot, String focusId) {
        Set<String> set = new HashSet<>();
        if (focusId == null) {
            return set;
        }
        set.add(focusId);
        snapshot.findQuest(focusId).ifPresent(q -> {
            for (QuestDependency dep : q.dependencies()) {
                set.add(dep.id());
            }
        });
        set.addAll(snapshot.dependentsOf(focusId));
        return set;
    }

    private double worldToScreenX(double wx) {
        return globalRect.x() + globalRect.width() * 0.5 + (wx - camX) * WORLD_UNIT_PX * zoom;
    }

    private double worldToScreenY(double wy) {
        return globalRect.y() + globalRect.height() * 0.5 + (wy - camY) * WORLD_UNIT_PX * zoom;
    }

    private double screenToWorldX(double sx, double z) {
        return camX + (sx - (globalRect.x() + globalRect.width() * 0.5)) / (WORLD_UNIT_PX * z);
    }

    private double screenToWorldY(double sy, double z) {
        return camY + (sy - (globalRect.y() + globalRect.height() * 0.5)) / (WORLD_UNIT_PX * z);
    }

    private static void drawShapedNodeFrame(
            IUICanvas canvas,
            QuestShape shape,
            int left,
            int top,
            int size,
            int bgColor,
            int borderColor
    ) {
        switch (shape) {
            case GEAR -> {
                // Mainline milestone frame with 4 corner spikes (GTNH-style)
                canvas.fillRect(left - 2, top - 2, 4, 4, borderColor);
                canvas.fillRect(left + size - 2, top - 2, 4, 4, borderColor);
                canvas.fillRect(left - 2, top + size - 2, 4, 4, borderColor);
                canvas.fillRect(left + size - 2, top + size - 2, 4, 4, borderColor);
                canvas.drawBevelPanel(left, top, size, size, bgColor, 0x55FFFFFF, 0x55000000, borderColor);
            }
            case DIAMOND -> {
                int half = size / 2;
                int cx = left + half;
                int cy = top + half;
                for (int dy = -half; dy <= half; dy++) {
                    int span = half - Math.abs(dy);
                    if (span <= 0) continue;
                    canvas.fillRect(cx - span, cy + dy, span * 2, 1, bgColor);
                    canvas.fillRect(cx - span, cy + dy, 1, 1, borderColor);
                    canvas.fillRect(cx + span - 1, cy + dy, 1, 1, borderColor);
                }
            }
            case CIRCLE, OCTAGON -> {
                int r = size / 2;
                int cx = left + r;
                int cy = top + r;
                for (int dy = -r; dy <= r; dy++) {
                    int span = (int) Math.round(Math.sqrt(Math.max(0, r * r - dy * dy)));
                    if (span <= 0) continue;
                    canvas.fillRect(cx - span, cy + dy, span * 2, 1, bgColor);
                    canvas.fillRect(cx - span, cy + dy, 1, 1, borderColor);
                    canvas.fillRect(cx + span - 1, cy + dy, 1, 1, borderColor);
                }
            }
            case HEXAGON, PENTAGON -> {
                int inset = Math.max(2, size / 5);
                canvas.drawBevelPanel(left + 1, top, size - 2, size, bgColor, 0x44FFFFFF, 0x44000000, borderColor);
                canvas.fillRect(left, top + inset, 1, size - inset * 2, borderColor);
                canvas.fillRect(left + size - 1, top + inset, 1, size - inset * 2, borderColor);
            }
            case RSQUARE -> {
                // Soft rounded-corner vanilla bevel
                canvas.drawBevelPanel(left, top, size, size, bgColor, 0x44FFFFFF, 0x44000000, borderColor);
                canvas.fillRect(left, top, 1, 1, 0xFF4D4F54);
                canvas.fillRect(left + size - 1, top, 1, 1, 0xFF4D4F54);
                canvas.fillRect(left, top + size - 1, 1, 1, 0xFF4D4F54);
                canvas.fillRect(left + size - 1, top + size - 1, 1, 1, 0xFF4D4F54);
            }
            default -> canvas.drawBevelPanel(left, top, size, size, bgColor, 0x44FFFFFF, 0x44000000, borderColor);
        }
    }

    private static int lerpColor(int a, int b, double t) {
        int aa = (a >>> 24) & 0xFF, ra = (a >>> 16) & 0xFF, ga = (a >>> 8) & 0xFF, ba = a & 0xFF;
        int ab = (b >>> 24) & 0xFF, rb = (b >>> 16) & 0xFF, gb = (b >>> 8) & 0xFF, bb = b & 0xFF;
        int ao = (int) Math.round(aa + (ab - aa) * t);
        int ro = (int) Math.round(ra + (rb - ra) * t);
        int go = (int) Math.round(ga + (gb - ga) * t);
        int bo = (int) Math.round(ba + (bb - ba) * t);
        return (ao << 24) | (ro << 16) | (go << 8) | bo;
    }

    /**
     * FTB Quests-style rotated textured dependency ribbon:
     * transforms the 2D pose matrix to (x1, y1) rotated along the segment angle and tiles
     * the 64x8 chevron texture in coarse chunks (typically 1-4 draw calls per line).
     */
    private static void drawTexturedDependencyLine(
            IUICanvas canvas,
            int x1, int y1,
            int x2, int y2,
            double halfW,
            int tintColor
    ) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double len = Math.hypot(dx, dy);
        if (len < 2.0) {
            return;
        }
        int thickness = Math.max(2, (int) Math.round(halfW * 2.0));
        int halfThick = thickness / 2;
        int totalLen = (int) Math.ceil(len);

        if (canvas instanceof GuiGraphicsCanvas ggc) {
            GuiGraphicsExtractor graphics = ggc.raw();
            float angle = (float) Math.atan2(dy, dx);
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(x1, y1);
            pose.rotate(angle);
            for (int offset = 0; offset < totalLen; offset += LINE_TEX_W) {
                int segW = Math.min(LINE_TEX_W, totalLen - offset);
                graphics.blit(
                        RenderPipelines.GUI_TEXTURED,
                        DEPENDENCY_LINE_TEXTURE,
                        offset, -halfThick,
                        0f, 0f,
                        segW, thickness,
                        segW, LINE_TEX_H,
                        LINE_TEX_W, LINE_TEX_H,
                        tintColor
                );
            }
            pose.popMatrix();
            return;
        }

        // Fallback for non-GuiGraphicsCanvas implementations
        int minX = Math.min(x1, x2);
        int minY = Math.min(y1, y2);
        int w = Math.max(thickness, Math.abs(x2 - x1));
        int h = Math.max(thickness, Math.abs(y2 - y1));
        canvas.fillRect(minX, minY, w, h, tintColor);
    }
}

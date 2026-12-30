package xyz.eaker.etquest.client.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import xyz.eaker.etlib.api.ui.ETScreen;
import xyz.eaker.etlib.api.ui.ETUI;
import xyz.eaker.etlib.ui.core.Align;
import xyz.eaker.etlib.ui.core.IResourceHoverable;
import xyz.eaker.etlib.ui.core.Insets;
import xyz.eaker.etlib.ui.core.State;
import xyz.eaker.etlib.ui.core.UIElement;
import xyz.eaker.etlib.ui.layout.Column;
import xyz.eaker.etlib.ui.layout.Row;
import xyz.eaker.etlib.ui.render.IDrawable;
import xyz.eaker.etlib.ui.render.UITheme;
import xyz.eaker.etquest.client.ETQuestClient;
import xyz.eaker.etquest.client.QuestJivBridge;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.ChapterGroup;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.model.RewardTable;
import xyz.eaker.etquest.model.TextRef;
import xyz.eaker.etquest.network.ClaimRewardPayload;
import xyz.eaker.etquest.network.ClientQuestState;
import xyz.eaker.etquest.network.SubmitTaskPayload;
import xyz.eaker.etquest.progress.PlayerQuestData;
import xyz.eaker.etquest.progress.QuestStateEvaluator;
import xyz.eaker.etquest.progress.QuestStatus;
import xyz.eaker.etquest.progress.QuestTeamData;
import xyz.eaker.etquest.reward.ChoiceReward;
import xyz.eaker.etquest.reward.ItemReward;
import xyz.eaker.etquest.reward.QuestReward;
import xyz.eaker.etquest.reward.XpReward;
import xyz.eaker.etquest.task.BiomeTaskGroup;
import xyz.eaker.etquest.task.CheckTaskGroup;
import xyz.eaker.etquest.task.DimensionTaskGroup;
import xyz.eaker.etquest.task.ItemTaskGroup;
import xyz.eaker.etquest.task.ResourceEntry;
import xyz.eaker.etquest.task.TaskGroup;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Unified single-window vanilla-styled Quest Book screen powered by {@code etlib}:
 * - Single cohesive vanilla outer window frame (no split floating panels)
 * - Top bar: active chapter icon + title + completion progress
 * - Left: recessed dark chapter list with item icons, selected highlight, and search
 * - Center: clean interactive pan/zoom QuestCanvasElement
 * - Right (slides open on quest select): bookmark ribbon button at top-right,
 *   scrollable grouped vanilla task/reward panes, and fixed bottom "Submit" bar.
 */
public final class QuestScreen extends ETScreen {
    private static final IDrawable UNIFIED_WINDOW_BG = (canvas, rect) ->
            canvas.drawStandardPanel(rect.x(), rect.y(), rect.width(), rect.height());

    private static final IDrawable RECESSED_DARK_BG = (canvas, rect) -> {
        canvas.fillRect(rect.x(), rect.y(), rect.width(), rect.height(), 0xFF1E1F23);
        canvas.drawBorder(rect.x(), rect.y(), rect.width(), rect.height(), 0xFF0A0B0D);
    };

    private static final IDrawable TASK_GROUP_PANE_BG = (canvas, rect) ->
            canvas.drawBevelPanel(rect.x(), rect.y(), rect.width(), rect.height(),
                    0xFFD0D0D0, 0xFFF2F2F2, 0xFF7B7B7B, 0xFF2B2B2B);

    private static final IDrawable DETAIL_AREA_BG = (canvas, rect) -> {
        canvas.fillRect(rect.x(), rect.y(), rect.width(), rect.height(), 0xFFC6C6C6);
        canvas.drawBorder(rect.x(), rect.y(), rect.width(), rect.height(), 0xFF555555);
    };

    // Client-side UI session memory so reopening the quest book restores the exact last state
    private static String savedChapterId = null;
    private static String savedQuestId = null;
    private static boolean savedSidebarCollapsed = false;
    private static String savedSearchQuery = "";
    private static final Set<String> savedCollapsedGroups = new HashSet<>();
    private static boolean hasSavedCamera = false;
    private static double savedCamX = 0.0;
    private static double savedCamY = 0.0;
    private static double savedZoom = 1.0;

    private final State<String> searchQuery = State.of(savedSearchQuery);
    private final State<Boolean> sidebarCollapsed = State.of(savedSidebarCollapsed);
    private final Set<String> collapsedGroups = new HashSet<>(savedCollapsedGroups);

    private String selectedChapterId;
    private String selectedQuestId;
    private final boolean restoreSavedCameraOnInit;
    private QuestCanvasElement canvasElement;

    private Column sidebarListContainer;
    private Column detailScrollContent;
    private Column detailBottomBar;
    private UIElement rightDrawerPanel;
    private final Runnable stateListener = this::refreshDynamicPanels;

    public QuestScreen() {
        this(null);
    }

    public QuestScreen(String initialQuestId) {
        super(Component.translatable("et_quest.ui.title"));
        QuestPackSnapshot snapshot = ClientQuestState.getInstance().snapshot();
        if (initialQuestId != null) {
            snapshot.findChapterOfQuest(initialQuestId).ifPresent(ch -> {
                this.selectedChapterId = ch.id();
                this.selectedQuestId = initialQuestId;
            });
            this.restoreSavedCameraOnInit = false;
        } else {
            if (savedChapterId != null && snapshot.findChapter(savedChapterId).isPresent()) {
                this.selectedChapterId = savedChapterId;
                if (savedQuestId != null && snapshot.findQuest(savedQuestId).isPresent()) {
                    this.selectedQuestId = savedQuestId;
                }
                this.restoreSavedCameraOnInit = hasSavedCamera;
            } else {
                this.restoreSavedCameraOnInit = false;
            }
        }
        if (this.selectedChapterId == null && !snapshot.chapters().isEmpty()) {
            this.selectedChapterId = snapshot.chapters().getFirst().id();
        }
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new QuestScreen());
    }

    public static void openAndFocus(String questId) {
        Minecraft.getInstance().setScreen(new QuestScreen(questId));
    }

    @Override
    protected void init() {
        super.init();
        if (uiRoot != null) {
            uiRoot.setTheme(UITheme.VANILLA);
        }
        ClientQuestState.getInstance().addChangeListener(stateListener);
        refreshDynamicPanels();
        if (canvasElement != null) {
            if (restoreSavedCameraOnInit) {
                canvasElement.restoreCamera(savedCamX, savedCamY, savedZoom);
            } else if (selectedQuestId != null) {
                ClientQuestState.getInstance().snapshot().findQuest(selectedQuestId)
                        .ifPresent(q -> canvasElement.focusQuest(q, true));
            } else {
                canvasElement.centerOnChapter();
            }
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (canvasElement != null) {
            canvasElement.setMousePosition(mouseX, mouseY);
        }
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        boolean suppressUnderlying = canvasElement != null && canvasElement.isMouseOverFrozenTooltip(mouseX, mouseY);
        super.extractRenderState(graphics, suppressUnderlying ? -1 : mouseX, suppressUnderlying ? -1 : mouseY, partialTick);
        if (canvasElement != null) {
            canvasElement.renderTooltipOverlay(graphics, this.font, this.width, this.height, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (canvasElement != null && canvasElement.handleFrozenTooltipClick(event.x(), event.y(), event.button())) {
            return true;
        }
        return super.mouseClicked(event, isDoubleClick);
    }

    @Override
    public void removed() {
        savedChapterId = this.selectedChapterId;
        savedQuestId = this.selectedQuestId;
        savedSidebarCollapsed = this.sidebarCollapsed.get();
        savedSearchQuery = this.searchQuery.get();
        savedCollapsedGroups.clear();
        savedCollapsedGroups.addAll(this.collapsedGroups);
        if (this.canvasElement != null) {
            savedCamX = this.canvasElement.camX();
            savedCamY = this.canvasElement.camY();
            savedZoom = this.canvasElement.zoom();
            hasSavedCamera = true;
        }
        ClientQuestState.getInstance().removeChangeListener(stateListener);
        super.removed();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // ESC always closes the quest book immediately
        if (event.isEscape()) {
            if (canvasElement != null && canvasElement.isTooltipFrozen()) {
                canvasElement.clearFrozenTooltip();
                return true;
            }
            this.onClose();
            return true;
        }
        // Pressing the Open Quest Book keybind when not typing in a text field closes the quest book
        if (uiRoot != null && uiRoot.focusedElement() == null && ETQuestClient.OPEN_QUEST_BOOK.matches(event)) {
            this.onClose();
            return true;
        }
        // Forward R / U / A hotkeys to JIV when hovering any item/fluid resource slot
        if (uiRoot != null && uiRoot.focusedElement() == null
                && uiRoot.hoveredElement() instanceof IResourceHoverable hoverable) {
            Object resource = hoverable.hoveredResource();
            if (resource != null && QuestJivBridge.handleHoveredKey(resource, event.key(), event.scancode())) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return ClientQuestState.getInstance().snapshot().config().pauseGame();
    }

    @Override
    protected UIElement buildUI() {
        // Unified Top Header Bar (compact 12x12 centered chapter icon + chapter title + completion)
        UIElement headerIcon = ETUI.canvas(12, 12, (canvas, rect) -> {
            Chapter ch = currentChapter();
            if (ch != null) {
                var stack = QuestIconResolver.resolveIcon(ch.icon());
                if (!stack.isEmpty()) {
                    int cx = rect.x() + rect.width() / 2;
                    int cy = rect.y() + rect.height() / 2;
                    canvas.pushScale(0.75f, 0.75f, cx, cy);
                    canvas.drawItem(stack, cx - 8, cy - 8, null);
                    canvas.popScale();
                }
            }
        });

        UIElement topHeader = ETUI.row(r -> {
                    r.height(14);
                    r.gap(5);
                    r.alignCross(Align.CENTER);
                },
                headerIcon,
                ETUI.label(() -> {
                    Chapter ch = currentChapter();
                    return ch != null ? ch.title().toComponent().getString() : Component.translatable("et_quest.ui.title").getString();
                }).color(0xFF2B2B2B),
                ETUI.spacer(1f),
                ETUI.label(this::formatCurrentChapterCompletion).color(0xFF404040)
        );

        // Leftmost vertical tool rail (GTNH-style compact 18x18 icon strip)
        UIElement toolRail = ETUI.column(c -> {
                    c.width(20);
                    c.gap(2);
                    c.alignCross(Align.CENTER);
                },
                new ToolRailButton(
                        "☰",
                        () -> List.of(Component.translatable("et_quest.ui.tool_chapters")),
                        () -> !sidebarCollapsed.get(),
                        () -> false,
                        () -> sidebarCollapsed.set(!sidebarCollapsed.get())
                ),
                new ToolRailButton(
                        "◎",
                        () -> List.of(Component.translatable("et_quest.ui.tool_fit")),
                        () -> false,
                        () -> false,
                        () -> {
                            if (canvasElement != null) canvasElement.fitChapterToView();
                        }
                ),
                ETUI.spacer(1f),
                new ToolRailButton(
                        "!",
                        () -> List.of(Component.translatable("et_quest.ui.claim_all")),
                        () -> false,
                        this::hasAnyUnclaimedReward,
                        () -> ClientPacketDistributor.sendToServer(new ClaimRewardPayload("", "", true, -1))
                )
        );

        // Left recessed chapter list (zero vertical gap between chapter buttons)
        sidebarListContainer = ETUI.column(c -> c.gap(0).alignCross(Align.STRETCH));
        UIElement searchField = ETUI.textField(searchQuery)
                .placeholder(Component.translatable("et_quest.ui.search").getString())
                .height(16);
        searchQuery.subscribe(ignored -> rebuildSidebarList());

        UIElement leftSidebar = ETUI.column(c -> {
                    c.width(146);
                    c.padding(4);
                    c.gap(4);
                    c.background(RECESSED_DARK_BG);
                    c.visibleWhen(() -> !sidebarCollapsed.get());
                },
                ETUI.label(this::formatTotalCompletion).color(0xFFCCCCCC),
                searchField,
                ETUI.scrollView(sv -> sv.weight(1f), sidebarListContainer)
        );

        // Center clean quest tree canvas (no clutter buttons in top-right)
        canvasElement = new QuestCanvasElement(
                this::currentChapter,
                () -> selectedQuestId,
                this::selectQuest,
                this::jumpToQuest,
                this::clearSelection
        );
        canvasElement.weight(1f);

        // Right slide-out detail pane (embedded inside the unified window)
        detailScrollContent = ETUI.column(c -> {
            c.gap(6);
            c.padding(new Insets(4, 2, 4, 4));
        });
        detailBottomBar = ETUI.column(c -> c.gap(3));

        rightDrawerPanel = ETUI.column(c -> {
                    c.width(204);
                    c.padding(5);
                    c.gap(4);
                    c.background(DETAIL_AREA_BG);
                    c.visible(selectedQuestId != null);
                },
                ETUI.scrollView(sv -> sv.weight(1f), detailScrollContent),
                detailBottomBar
        );

        UIElement bodyRow = ETUI.row(r -> {
            r.gap(4);
            r.weight(1f);
        }, toolRail, leftSidebar, canvasElement, rightDrawerPanel);

        // Single unified vanilla window frame:
        // Vanilla 9-slice top border is 4px, so top padding 6px gives 2px inner margin matching gap(2) below topHeader
        UIElement unifiedWindow = ETUI.column(c -> {
            c.padding(new Insets(6, 6, 6, 5));
            c.gap(2);
            c.weight(1f);
            c.background(UNIFIED_WINDOW_BG);
            c.occupiesScreenSpace(true);
        }, topHeader, bodyRow);

        return ETUI.row(r -> r.padding(4), unifiedWindow);
    }

    private boolean hasAnyUnclaimedReward() {
        ClientQuestState state = ClientQuestState.getInstance();
        QuestPackSnapshot snapshot = state.snapshot();
        QuestTeamData team = state.teamData();
        PlayerQuestData player = state.playerData();
        for (Quest q : snapshot.questsById().values()) {
            if (QuestStateEvaluator.hasUnclaimedRewards(q, team, player)) {
                return true;
            }
        }
        return false;
    }

    private boolean chapterHasUnclaimedRewards(Chapter chapter) {
        ClientQuestState state = ClientQuestState.getInstance();
        QuestTeamData team = state.teamData();
        PlayerQuestData player = state.playerData();
        for (Quest q : chapter.quests()) {
            if (QuestStateEvaluator.hasUnclaimedRewards(q, team, player)) {
                return true;
            }
        }
        return false;
    }

    private String formatCurrentChapterCompletion() {
        Chapter ch = currentChapter();
        if (ch == null) {
            return "";
        }
        QuestTeamData team = ClientQuestState.getInstance().teamData();
        int total = ch.quests().size();
        long done = ch.quests().stream().filter(q -> team.isQuestCompleted(q.id())).count();
        double pct = total == 0 ? 0.0 : (done * 100.0 / total);
        return Component.translatable("et_quest.ui.completion").getString()
                + String.format(": %d/%d (%.1f%%)", done, total, pct);
    }

    private String formatTotalCompletion() {
        QuestPackSnapshot snapshot = ClientQuestState.getInstance().snapshot();
        QuestTeamData team = ClientQuestState.getInstance().teamData();
        int total = snapshot.questsById().size();
        long done = snapshot.questsById().keySet().stream().filter(team::isQuestCompleted).count();
        double pct = total == 0 ? 0.0 : (done * 100.0 / total);
        return Component.translatable("et_quest.ui.total").getString()
                + String.format(": %d/%d (%.1f%%)", done, total, pct);
    }

    private Chapter currentChapter() {
        QuestPackSnapshot snapshot = ClientQuestState.getInstance().snapshot();
        if (selectedChapterId != null) {
            Chapter found = snapshot.findChapter(selectedChapterId).orElse(null);
            if (found != null) {
                return found;
            }
        }
        return snapshot.chapters().isEmpty() ? null : snapshot.chapters().getFirst();
    }

    private void selectChapter(Chapter chapter) {
        this.selectedChapterId = chapter.id();
        this.selectedQuestId = null;
        if (rightDrawerPanel != null) {
            rightDrawerPanel.visible(false);
        }
        if (canvasElement != null) {
            canvasElement.centerOnChapter();
        }
        refreshDynamicPanels();
    }

    private void selectQuest(Quest quest) {
        this.selectedQuestId = quest.id();
        if (rightDrawerPanel != null) {
            rightDrawerPanel.visible(true);
        }
        rebuildDetailDrawer();
    }

    private void jumpToQuest(String questId) {
        QuestPackSnapshot snapshot = ClientQuestState.getInstance().snapshot();
        snapshot.findChapterOfQuest(questId).ifPresent(ch -> {
            boolean sameChapter = ch.id().equals(this.selectedChapterId);
            this.selectedChapterId = ch.id();
            this.selectedQuestId = questId;
            if (rightDrawerPanel != null) {
                rightDrawerPanel.visible(true);
            }
            snapshot.findQuest(questId).ifPresent(q -> {
                if (canvasElement != null) {
                    canvasElement.focusQuest(q, !sameChapter);
                }
            });
            refreshDynamicPanels();
        });
    }

    private void clearSelection() {
        this.selectedQuestId = null;
        if (rightDrawerPanel != null) {
            rightDrawerPanel.visible(false);
        }
        rebuildDetailDrawer();
    }

    private void refreshDynamicPanels() {
        rebuildSidebarList();
        rebuildDetailDrawer();
    }

    private void rebuildSidebarList() {
        if (sidebarListContainer == null) {
            return;
        }
        sidebarListContainer.clearChildren();
        ClientQuestState state = ClientQuestState.getInstance();
        QuestPackSnapshot snapshot = state.snapshot();
        QuestTeamData team = state.teamData();
        String query = searchQuery.get().trim().toLowerCase(Locale.ROOT);

        if (!query.isEmpty()) {
            List<Quest> matches = new ArrayList<>();
            for (Chapter ch : snapshot.chapters()) {
                for (Quest q : ch.quests()) {
                    if (!QuestStateEvaluator.isQuestVisible(snapshot, q, team)) {
                        continue;
                    }
                    String hay = (ch.title().toComponent().getString() + " "
                            + q.title().toComponent().getString()).toLowerCase(Locale.ROOT);
                    if (hay.contains(query)) {
                        matches.add(q);
                    }
                }
            }
            if (matches.isEmpty()) {
                sidebarListContainer.addChild(ETUI.label("No matches").color(0xFF999999));
            } else {
                for (Quest q : matches) {
                    sidebarListContainer.addChild(
                            ETUI.button(q.title().toComponent().getString())
                                    .height(16)
                                    .onClick(e -> jumpToQuest(q.id()))
                    );
                }
            }
            return;
        }

        // Mix top-level chapters (group empty / unmatched) and chapter groups seamlessly by order_index
        record SidebarSection(int orderIndex, String sortKey, ChapterGroup group, Chapter topLevelChapter) {
        }
        List<SidebarSection> sections = new ArrayList<>();
        for (ChapterGroup group : snapshot.chapterGroups()) {
            boolean hasVisible = snapshot.chapters().stream()
                    .anyMatch(ch -> !ch.alwaysInvisible() && group.id().equals(ch.group()));
            if (hasVisible) {
                sections.add(new SidebarSection(group.orderIndex(), "g:" + group.id(), group, null));
            }
        }
        for (Chapter ch : snapshot.chapters()) {
            if (!ch.alwaysInvisible() && (ch.group().isEmpty() || snapshot.findGroup(ch.group()).isEmpty())) {
                sections.add(new SidebarSection(ch.orderIndex(), "c:" + ch.id(), null, ch));
            }
        }
        sections.sort(java.util.Comparator.comparingInt(SidebarSection::orderIndex).thenComparing(SidebarSection::sortKey));

        boolean firstSection = true;
        for (SidebarSection section : sections) {
            if (section.topLevelChapter() != null) {
                Chapter ch = section.topLevelChapter();
                sidebarListContainer.addChild(new ChapterTabButton(
                        ch,
                        () -> ch.id().equals(selectedChapterId),
                        () -> chapterHasUnclaimedRewards(ch),
                        () -> selectChapter(ch)
                ));
                firstSection = false;
                continue;
            }

            ChapterGroup group = section.group();
            List<Chapter> inGroup = snapshot.chapters().stream()
                    .filter(ch -> !ch.alwaysInvisible() && group.id().equals(ch.group()))
                    .toList();
            boolean isCollapsed = collapsedGroups.contains(group.id());
            int topMargin = firstSection ? 1 : 4;
            firstSection = false;

            Row groupHeader = ETUI.row(r -> {
                        r.gap(4);
                        r.alignCross(Align.CENTER);
                        r.padding(new Insets(2, 1, 2, 1));
                        r.margin(new Insets(0, topMargin, 0, 2));
                    },
                    ETUI.label(group.title().toComponent().getString()).color(0xFFE0C86E),
                    ETUI.spacer(1f),
                    ETUI.label(isCollapsed ? "▶" : "▼").color(0xFFCCCCCC)
            );
            groupHeader.onClick(e -> {
                if (collapsedGroups.contains(group.id())) {
                    collapsedGroups.remove(group.id());
                } else {
                    collapsedGroups.add(group.id());
                }
                rebuildSidebarList();
            });
            sidebarListContainer.addChild(groupHeader);

            if (!isCollapsed) {
                for (Chapter ch : inGroup) {
                    sidebarListContainer.addChild(new ChapterTabButton(
                            ch,
                            () -> ch.id().equals(selectedChapterId),
                            () -> chapterHasUnclaimedRewards(ch),
                            () -> selectChapter(ch)
                    ));
                }
            }
        }
    }

    private void rebuildDetailDrawer() {
        if (detailScrollContent == null || detailBottomBar == null) {
            return;
        }
        detailScrollContent.clearChildren();
        detailBottomBar.clearChildren();

        if (selectedQuestId == null) {
            if (rightDrawerPanel != null) {
                rightDrawerPanel.visible(false);
            }
            return;
        }

        ClientQuestState state = ClientQuestState.getInstance();
        QuestPackSnapshot snapshot = state.snapshot();
        Quest quest = snapshot.findQuest(selectedQuestId).orElse(null);
        if (quest == null) {
            clearSelection();
            return;
        }
        if (rightDrawerPanel != null) {
            rightDrawerPanel.visible(true);
        }

        QuestTeamData team = state.teamData();
        PlayerQuestData player = state.playerData();
        QuestStatus status = QuestStateEvaluator.getQuestStatus(snapshot, quest, team, player);

        // Top bar: pure rendered quest icon (no slot box) + title
        UIElement headerIcon = ETUI.canvas(16, 16, (canvas, rect) -> {
            var icon = QuestIconResolver.resolveQuestIcon(quest);
            if (!icon.isEmpty()) {
                canvas.drawItem(icon, rect.x(), rect.y(), null);
            }
        });

        Row header = ETUI.row(r -> r.gap(5).alignCross(Align.CENTER),
                headerIcon,
                ETUI.richLabel(quest.title().toComponent()).color(0xFF1F1F1F).weight(1f)
        );
        detailScrollContent.addChild(header);

        if (!quest.description().isEmpty()) {
            boolean hideText = quest.hideTextUntilComplete() && !team.isQuestCompleted(quest.id());
            if (hideText) {
                detailScrollContent.addChild(ETUI.label("???").color(0xFF777777));
            } else {
                for (TextRef line : quest.description()) {
                    detailScrollContent.addChild(ETUI.richLabel(line.toComponent()).wrap(true).color(0xFF333333));
                }
            }
        }

        // Render each TaskGroup 1:1 as an ordered vanilla Pane
        List<TaskGroup> groups = quest.taskGroups();
        for (int idx = 0; idx < groups.size(); idx++) {
            detailScrollContent.addChild(buildTaskGroupPane(idx + 1, quest, groups.get(idx), team));
        }

        // Rewards pane (heading inside the pane)
        if (!quest.rewards().isEmpty()) {
            Column rewardPane = ETUI.column(c -> {
                c.padding(5);
                c.gap(4);
                c.background(TASK_GROUP_PANE_BG);
            });
            rewardPane.addChild(ETUI.richLabel(Component.translatable("et_quest.ui.rewards")).color(0xFF222222));
            for (QuestReward reward : quest.rewards()) {
                rewardPane.addChild(buildRewardRow(snapshot, quest, reward, team, player));
            }
            detailScrollContent.addChild(rewardPane);
        }

        // Fixed bottom bar: Bookmark icon on bottom-left, wider "提交" button on bottom-right
        boolean hasIncompleteGroup = quest.taskGroups().stream()
                .anyMatch(g -> !QuestStateEvaluator.isGroupCompleted(quest, g, team));
        boolean canSubmit = hasIncompleteGroup && QuestStateEvaluator.canStartTasks(snapshot, quest, team);

        if (QuestStateEvaluator.hasUnclaimedRewards(quest, team, player)) {
            detailBottomBar.addChild(
                    ETUI.richButton(Component.translatable("et_quest.ui.claim"))
                            .height(18)
                            .onClick(e -> claimAllQuestRewards(quest, team, player))
            );
        }

        BookmarkIconButton bookmarkBtn = new BookmarkIconButton(() ->
                QuestJivBridge.bookmarkQuestRequirements(quest, Minecraft.getInstance().hasShiftDown()));
        bookmarkBtn.visibleWhen(QuestJivBridge::isJivAvailable);

        Row bottomActionRow = ETUI.row(r -> r.gap(4).alignCross(Align.CENTER),
                bookmarkBtn,
                ETUI.spacer(1f),
                ETUI.richButton(Component.translatable("et_quest.ui.submit"))
                        .enabled(canSubmit)
                        .size(84, 18)
                        .onClick(e -> submitAllIncompleteGroups(quest, team))
        );
        detailBottomBar.addChild(bottomActionRow);
    }

    private UIElement buildTaskGroupPane(int index, Quest quest, TaskGroup group, QuestTeamData team) {
        Column pane = ETUI.column(c -> {
            c.padding(5);
            c.gap(4);
            c.background(TASK_GROUP_PANE_BG);
        });

        String typeTitleKey = switch (group) {
            case CheckTaskGroup ignored -> group.optional() ? "et_quest.ui.group_optional" : "et_quest.ui.group_check";
            case ItemTaskGroup ig -> ig.optional()
                    ? "et_quest.ui.group_optional"
                    : (ig.consume() ? "et_quest.ui.group_consume" : "et_quest.ui.group_retrieval");
            case DimensionTaskGroup ignored -> group.optional() ? "et_quest.ui.group_optional" : "et_quest.ui.group_dimension";
            case BiomeTaskGroup ignored -> group.optional() ? "et_quest.ui.group_optional" : "et_quest.ui.group_biome";
        };
        String heading = index + ". " + Component.translatable(typeTitleKey).getString();

        Row headerRow = ETUI.row(r -> r.gap(4).alignCross(Align.CENTER),
                ETUI.label(heading).color(0xFF222222),
                ETUI.spacer(1f)
        );
        if (group instanceof ItemTaskGroup itemGroup) {
            Component consumeLine = Component.translatable("et_quest.ui.consume")
                    .append(": ")
                    .append(Component.translatable(itemGroup.consume() ? "et_quest.ui.yes" : "et_quest.ui.no")
                            .withStyle(itemGroup.consume() ? ChatFormatting.GOLD : ChatFormatting.DARK_GREEN));
            headerRow.addChild(ETUI.richLabel(consumeLine));
        }
        pane.addChild(headerRow);

        boolean groupDone = QuestStateEvaluator.isGroupCompleted(quest, group, team);
        int groupStatusColor = groupDone ? 0xFF1F8A2E : 0xFFCC2222;

        switch (group) {
            case ItemTaskGroup itemGroup -> {
                for (int i = 0; i < itemGroup.entries().size(); i++) {
                    pane.addChild(buildResourceEntryRow(quest, itemGroup, i, team));
                }
            }
            case CheckTaskGroup checkGroup -> {
                pane.addChild(ETUI.row(r -> r.gap(5).alignCross(Align.CENTER),
                        ETUI.button(groupDone ? "✔" : "☐").size(18, 16).onClick(e -> {
                            if (!groupDone) {
                                ClientPacketDistributor.sendToServer(new SubmitTaskPayload(quest.id(), checkGroup.id()));
                            }
                        }),
                        ETUI.richLabel(checkGroup.text().toComponent()).wrap(true).color(0xFF1F1F1F).weight(1f)
                ));
            }
            case DimensionTaskGroup dimGroup -> {
                String dimName = dimGroup.dimension().toString();
                pane.addChild(ETUI.row(r -> r.gap(5).alignCross(Align.CENTER),
                        ETUI.label(dimName).color(0xFF1F1F1F).weight(1f),
                        ETUI.label((groupDone ? 1 : 0) + "/1").color(groupStatusColor)
                ));
            }
            case BiomeTaskGroup biomeGroup -> {
                String biomeName = biomeGroup.biome()
                        .map(Object::toString)
                        .orElseGet(() -> biomeGroup.biomeTag().map(t -> "#" + t).orElse("?"));
                pane.addChild(ETUI.row(r -> r.gap(5).alignCross(Align.CENTER),
                        ETUI.label(biomeName).color(0xFF1F1F1F).weight(1f),
                        ETUI.label((groupDone ? 1 : 0) + "/1").color(groupStatusColor)
                ));
            }
        }

        return pane;
    }

    private UIElement buildResourceEntryRow(Quest quest, ItemTaskGroup group, int entryIndex, QuestTeamData team) {
        ResourceEntry entry = group.entries().get(entryIndex);
        long progress = QuestStateEvaluator.getEntryProgress(quest, group, entryIndex, team);
        long target = entry.requiredAmount();
        boolean done = progress >= target;
        int progressColor = done ? 0xFF1F8A2E : 0xFFCC2222;

        if (entry.kind() == ResourceEntry.Kind.ITEM) {
            QuestResourceSlot slot = new QuestResourceSlot(
                    () -> QuestIconResolver.resolveItemEntryStack(entry),
                    null,
                    () -> done
            );
            return ETUI.row(r -> r.gap(5).alignCross(Align.CENTER),
                    slot,
                    ETUI.label(() -> QuestIconResolver.resolveItemEntryStack(entry).getHoverName().getString())
                            .color(0xFF1F1F1F)
                            .weight(1f),
                    ETUI.label(progress + "/" + target).color(progressColor)
            );
        } else {
            QuestResourceSlot slot = new QuestResourceSlot(
                    () -> QuestIconResolver.resolveFluidEntryStack(entry),
                    null,
                    () -> done
            );
            return ETUI.row(r -> r.gap(5).alignCross(Align.CENTER),
                    slot,
                    ETUI.label(() -> QuestIconResolver.resolveFluidEntryStack(entry).getHoverName().getString())
                            .color(0xFF1F1F1F)
                            .weight(1f),
                    ETUI.label(progress + "/" + target + " mB").color(progressColor)
            );
        }
    }

    private UIElement buildRewardRow(
            QuestPackSnapshot snapshot,
            Quest quest,
            QuestReward reward,
            QuestTeamData team,
            PlayerQuestData player
    ) {
        boolean completed = team.isQuestCompleted(quest.id());
        boolean claimed = QuestStateEvaluator.isRewardClaimed(quest, reward, team, player);

        if (reward instanceof ItemReward itemReward) {
            QuestResourceSlot slot = new QuestResourceSlot(
                    () -> QuestIconResolver.resolveItemRewardStack(itemReward),
                    null,
                    () -> claimed
            );
            int rewardCount = Math.max(1, itemReward.item().count());
            String rewardLabel = QuestIconResolver.resolveItemRewardStack(itemReward).getHoverName().getString()
                    + (rewardCount > 1 ? " ×" + rewardCount : "");
            return ETUI.row(r -> r.gap(5).alignCross(Align.CENTER),
                    slot,
                    ETUI.label(rewardLabel)
                            .color(0xFF1F1F1F)
                            .weight(1f),
                    ETUI.richButton(Component.translatable("et_quest.ui.claim"))
                            .height(14)
                            .onClick(e -> ClientPacketDistributor.sendToServer(
                                    new ClaimRewardPayload(quest.id(), reward.id(), false, -1)))
                            .visible(completed && !claimed)
            );
        }

        if (reward instanceof XpReward xpReward) {
            String text = xpReward.xpLevels() > 0
                    ? "+" + xpReward.xpLevels() + " XP Levels"
                    : "+" + xpReward.xp() + " XP";
            return ETUI.row(r -> r.gap(5).alignCross(Align.CENTER),
                    ETUI.label(text).color(0xFF2E7D32).weight(1f),
                    ETUI.richButton(Component.translatable("et_quest.ui.claim"))
                            .height(14)
                            .onClick(e -> ClientPacketDistributor.sendToServer(
                                    new ClaimRewardPayload(quest.id(), reward.id(), false, -1)))
                            .visible(completed && !claimed)
            );
        }

        if (reward instanceof ChoiceReward choiceReward) {
            RewardTable table = snapshot.findRewardTable(choiceReward.tableId()).orElse(null);
            Column box = ETUI.column(c -> c.gap(2),
                    ETUI.label("Choice: " + (table != null ? table.title().toComponent().getString() : choiceReward.tableId()))
                            .color(0xFF5A3B00));
            if (table != null && completed && !claimed) {
                for (int i = 0; i < table.rewards().size(); i++) {
                    final int choiceIdx = i;
                    QuestReward option = table.rewards().get(i).reward();
                    String optLabel = option instanceof ItemReward ir
                            ? ir.item().count() + "x " + QuestIconResolver.resolveItemRewardStack(ir).getHoverName().getString()
                            : option.typeId().toString();
                    box.addChild(ETUI.button("Choose: " + optLabel).height(14).onClick(e ->
                            ClientPacketDistributor.sendToServer(
                                    new ClaimRewardPayload(quest.id(), reward.id(), false, choiceIdx))));
                }
            }
            return box;
        }

        return ETUI.label(reward.typeId().toString()).color(0xFF1F1F1F);
    }

    private void submitAllIncompleteGroups(Quest quest, QuestTeamData team) {
        for (TaskGroup group : quest.taskGroups()) {
            if (!QuestStateEvaluator.isGroupCompleted(quest, group, team)) {
                ClientPacketDistributor.sendToServer(new SubmitTaskPayload(quest.id(), group.id()));
            }
        }
    }

    private void claimAllQuestRewards(Quest quest, QuestTeamData team, PlayerQuestData player) {
        for (QuestReward reward : quest.rewards()) {
            if (!(reward instanceof ChoiceReward) && !QuestStateEvaluator.isRewardClaimed(quest, reward, team, player)) {
                ClientPacketDistributor.sendToServer(new ClaimRewardPayload(quest.id(), reward.id(), false, -1));
            }
        }
    }
}

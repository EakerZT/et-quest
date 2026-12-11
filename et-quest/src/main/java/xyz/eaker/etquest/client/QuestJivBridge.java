package xyz.eaker.etquest.client;

import xyz.eaker.etquest.model.Quest;

import java.util.function.BiConsumer;

/**
 * Decoupled client bridge allowing {@link xyz.eaker.etquest.client.ui.QuestScreen}
 * to invoke optional JIV features (bookmark subgroup + R/U/A hotkeys on hovered slots)
 * without hard-depending on JIV classes.
 */
public final class QuestJivBridge {
    @FunctionalInterface
    public interface HoveredKeyHandler {
        boolean handleKey(Object resource, int keyCode, int scanCode);
    }

    private static volatile BiConsumer<Quest, Boolean> bookmarkHandler;
    private static volatile HoveredKeyHandler hoveredKeyHandler;

    private QuestJivBridge() {
    }

    public static void setBookmarkHandler(BiConsumer<Quest, Boolean> handler) {
        bookmarkHandler = handler;
    }

    public static void setHoveredKeyHandler(HoveredKeyHandler handler) {
        hoveredKeyHandler = handler;
    }

    public static boolean isJivAvailable() {
        return bookmarkHandler != null;
    }

    /**
     * Sends the quest's item/fluid tasks to JIV's bookmark subgroup.
     */
    public static void bookmarkQuestRequirements(Quest quest, boolean fullAmount) {
        BiConsumer<Quest, Boolean> handler = bookmarkHandler;
        if (handler != null && quest != null) {
            handler.accept(quest, fullAmount);
        }
    }

    /**
     * Forwards a key press on a hovered item/fluid resource slot to JIV (R/U/A).
     */
    public static boolean handleHoveredKey(Object resource, int keyCode, int scanCode) {
        HoveredKeyHandler handler = hoveredKeyHandler;
        if (handler == null || resource == null) {
            return false;
        }
        return handler.handleKey(resource, keyCode, scanCode);
    }
}

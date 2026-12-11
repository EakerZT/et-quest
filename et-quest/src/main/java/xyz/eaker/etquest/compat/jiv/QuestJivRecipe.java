package xyz.eaker.etquest.compat.jiv;

import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.Quest;

/**
 * Wrapper pairing a {@link Quest} with its owning {@link Chapter} for JIV recipe display.
 */
public record QuestJivRecipe(Chapter chapter, Quest quest) {
}

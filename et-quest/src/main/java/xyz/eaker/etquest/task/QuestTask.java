package xyz.eaker.etquest.task;

import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.model.TextRef;

/**
 * Polymorphic quest task condition.
 */
public interface QuestTask {
    Codec<QuestTask> CODEC = QuestTaskRegistry.DISPATCH_CODEC;

    String id();

    Identifier typeId();

    TextRef title();

    boolean optionalTask();

    /**
     * Target progress count required for this task to be considered complete.
     */
    long maxProgress();
}

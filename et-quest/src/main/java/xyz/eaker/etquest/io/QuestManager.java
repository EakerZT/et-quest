package xyz.eaker.etquest.io;

import net.minecraft.core.HolderLookup;
import net.neoforged.fml.loading.FMLPaths;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.model.QuestPackSnapshot;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Central manager holding the active immutable {@link QuestPackSnapshot} and reload hooks.
 */
public final class QuestManager {
    private static final QuestManager INSTANCE = new QuestManager();

    private final AtomicReference<QuestPackSnapshot> currentSnapshot = new AtomicReference<>(QuestPackSnapshot.EMPTY);
    private final AtomicReference<QuestValidationResult> lastValidation = new AtomicReference<>(new QuestValidationResult(List.of()));
    private final List<Consumer<QuestPackSnapshot>> reloadListeners = new CopyOnWriteArrayList<>();

    private volatile Path questRootDir;
    private volatile HolderLookup.Provider lastRegistries;

    private QuestManager() {
    }

    public static QuestManager getInstance() {
        return INSTANCE;
    }

    public Path getQuestRootDir() {
        if (questRootDir == null) {
            questRootDir = FMLPaths.CONFIGDIR.get().resolve("et_quest").resolve("quests");
        }
        return questRootDir;
    }

    public void setQuestRootDir(Path dir) {
        this.questRootDir = dir;
    }

    public HolderLookup.Provider registries() {
        return lastRegistries;
    }

    public QuestPackSnapshot snapshot() {
        return currentSnapshot.get();
    }

    public QuestValidationResult lastValidation() {
        return lastValidation.get();
    }

    public void addReloadListener(Consumer<QuestPackSnapshot> listener) {
        reloadListeners.add(listener);
    }

    public void removeReloadListener(Consumer<QuestPackSnapshot> listener) {
        reloadListeners.remove(listener);
    }

    public QuestPackLoader.LoadOutcome reloadFromDisk() {
        return reloadFromDisk(lastRegistries);
    }

    /**
     * Loads and validates the quest pack from disk with RegistryOps support, atomically swapping the active snapshot.
     */
    public QuestPackLoader.LoadOutcome reloadFromDisk(HolderLookup.Provider registries) {
        if (registries != null) {
            this.lastRegistries = registries;
        }
        Path root = getQuestRootDir();
        try {
            QuestPackLoader.bootstrapDemoPackIfEmpty(root);
            QuestPackLoader.LoadOutcome outcome = QuestPackLoader.loadFromDirectory(root, this.lastRegistries);
            lastValidation.set(outcome.validation());
            if (outcome.validation().hasErrors()) {
                for (QuestValidationResult.Issue issue : outcome.validation().errors()) {
                    ETQuestMod.LOGGER.error("[Quest Validation] {} ({}): {}", issue.code(), issue.targetId(), issue.message());
                }
            }
            for (QuestValidationResult.Issue issue : outcome.validation().warnings()) {
                ETQuestMod.LOGGER.warn("[Quest Validation] {} ({}): {}", issue.code(), issue.targetId(), issue.message());
            }
            applySnapshot(outcome.snapshot());
            ETQuestMod.LOGGER.info("Loaded ET Quest pack: {} chapters, {} quests (hash={})",
                    outcome.snapshot().chapters().size(),
                    outcome.snapshot().questsById().size(),
                    outcome.snapshot().packHash());
            return outcome;
        } catch (IOException | RuntimeException e) {
            ETQuestMod.LOGGER.error("Failed to reload ET Quest pack from {}", root, e);
            QuestValidationResult failed = new QuestValidationResult(List.of(
                    QuestValidationResult.Issue.error("LOAD_ERROR", root.toString(), e.getMessage())
            ));
            lastValidation.set(failed);
            return new QuestPackLoader.LoadOutcome(currentSnapshot.get(), failed);
        }
    }

    public void applySnapshot(QuestPackSnapshot snapshot) {
        currentSnapshot.set(snapshot);
        for (Consumer<QuestPackSnapshot> listener : reloadListeners) {
            try {
                listener.accept(snapshot);
            } catch (RuntimeException e) {
                ETQuestMod.LOGGER.error("Error in QuestManager reload listener", e);
            }
        }
    }
}

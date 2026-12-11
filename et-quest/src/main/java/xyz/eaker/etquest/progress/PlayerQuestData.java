package xyz.eaker.etquest.progress;

import xyz.eaker.etlib.api.manager.ETManagedHolder;
import xyz.eaker.etlib.api.manager.IETManaged;
import xyz.eaker.etlib.api.manager.annotation.AutoPersist;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Per-player quest metadata (current team assignment, personal claimed rewards, pinned quests).
 */
public final class PlayerQuestData implements IETManaged {
    private final ETManagedHolder managedHolder = new ETManagedHolder(this);

    @AutoPersist
    public UUID teamId = new UUID(0L, 0L);

    /**
     * Key format: {@code "<questId>#<rewardId>"} for {@code team_reward == false}.
     */
    @AutoPersist
    public final Set<String> claimedRewards = new HashSet<>();

    @AutoPersist
    public final Set<String> pinnedQuests = new HashSet<>();

    public PlayerQuestData() {
    }

    public PlayerQuestData(UUID teamId) {
        this.teamId = teamId;
    }

    @Override
    public ETManagedHolder getManagedHolder() {
        return managedHolder;
    }

    public void clearQuestClaims(String questId) {
        String prefix = questId + "#";
        claimedRewards.removeIf(k -> k.startsWith(prefix));
    }
}

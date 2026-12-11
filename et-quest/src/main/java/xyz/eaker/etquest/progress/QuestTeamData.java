package xyz.eaker.etquest.progress;

import xyz.eaker.etlib.api.manager.ETManagedHolder;
import xyz.eaker.etlib.api.manager.IETManaged;
import xyz.eaker.etlib.api.manager.annotation.AutoPersist;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Persistent progress state shared by a team (or an individual player's solo team).
 */
public final class QuestTeamData implements IETManaged {
    private final ETManagedHolder managedHolder = new ETManagedHolder(this);

    @AutoPersist
    public UUID teamId = new UUID(0L, 0L);

    @AutoPersist
    public String name = "";

    @AutoPersist
    public final Set<UUID> members = new HashSet<>();

    /**
     * Key format: {@code "<questId>#<taskId>"} -> current progress count.
     */
    @AutoPersist
    public final Map<String, Long> taskProgress = new HashMap<>();

    /**
     * Key format: {@code "<questId>"} -> completion timestamp (epoch millis).
     */
    @AutoPersist
    public final Map<String, Long> completedQuests = new HashMap<>();

    /**
     * Key format: {@code "<questId>#<rewardId>"} for {@code team_reward == true}.
     */
    @AutoPersist
    public final Set<String> teamClaimedRewards = new HashSet<>();

    public QuestTeamData() {
    }

    public QuestTeamData(UUID teamId, String name, UUID owner) {
        this.teamId = teamId;
        this.name = name;
        this.members.add(owner);
    }

    @Override
    public ETManagedHolder getManagedHolder() {
        return managedHolder;
    }

    public static String taskKey(String questId, String taskId) {
        return questId + "#" + taskId;
    }

    public static String rewardKey(String questId, String rewardId) {
        return questId + "#" + rewardId;
    }

    public long getTaskProgress(String questId, String taskId) {
        return taskProgress.getOrDefault(taskKey(questId, taskId), 0L);
    }

    public void setTaskProgress(String questId, String taskId, long value) {
        String key = taskKey(questId, taskId);
        if (value <= 0L) {
            taskProgress.remove(key);
        } else {
            taskProgress.put(key, value);
        }
    }

    public boolean isQuestCompleted(String questId) {
        return completedQuests.containsKey(questId);
    }

    public void markQuestCompleted(String questId, long timestampMillis) {
        completedQuests.putIfAbsent(questId, timestampMillis);
    }

    public void clearQuestProgress(String questId) {
        completedQuests.remove(questId);
        String prefix = questId + "#";
        taskProgress.keySet().removeIf(k -> k.startsWith(prefix));
        teamClaimedRewards.removeIf(k -> k.startsWith(prefix));
    }
}

package xyz.eaker.etquest.progress;

import xyz.eaker.etquest.model.ProgressionMode;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestDependency;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.reward.QuestReward;
import xyz.eaker.etquest.task.ItemTaskGroup;
import xyz.eaker.etquest.task.ResourceEntry;
import xyz.eaker.etquest.task.TaskGroup;

import java.util.HashSet;
import java.util.Set;

/**
 * Pure, deterministic state machine evaluating quest visibility, unlock state, task group progress, and rewards.
 */
public final class QuestStateEvaluator {
    private QuestStateEvaluator() {
    }

    public static String entryKey(String groupId, int entryIndex) {
        return groupId + ":" + entryIndex;
    }

    public static long getEntryProgress(Quest quest, ItemTaskGroup group, int entryIndex, QuestTeamData team) {
        ResourceEntry entry = group.entries().get(entryIndex);
        if (team.isQuestCompleted(quest.id())) {
            return entry.requiredAmount();
        }
        return Math.min(entry.requiredAmount(), team.getTaskProgress(quest.id(), entryKey(group.id(), entryIndex)));
    }

    public static boolean isEntryCompleted(Quest quest, ItemTaskGroup group, int entryIndex, QuestTeamData team) {
        ResourceEntry entry = group.entries().get(entryIndex);
        return getEntryProgress(quest, group, entryIndex, team) >= entry.requiredAmount();
    }

    public static boolean isGroupCompleted(Quest quest, TaskGroup group, QuestTeamData team) {
        if (team.isQuestCompleted(quest.id())) {
            return true;
        }
        if (group instanceof ItemTaskGroup itemGroup) {
            for (int i = 0; i < itemGroup.entries().size(); i++) {
                ResourceEntry entry = itemGroup.entries().get(i);
                if (team.getTaskProgress(quest.id(), entryKey(group.id(), i)) < entry.requiredAmount()) {
                    return false;
                }
            }
            return true;
        }
        return team.getTaskProgress(quest.id(), group.id()) >= 1L;
    }

    public static int completedRequiredGroupCount(Quest quest, QuestTeamData team) {
        int count = 0;
        for (TaskGroup group : quest.taskGroups()) {
            if (!group.optional() && isGroupCompleted(quest, group, team)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Checks all non-optional task groups. Optional groups are skipped.
     * If a quest has no required groups, it is immediately considered completable.
     */
    public static boolean areAllRequiredGroupsCompleted(Quest quest, QuestTeamData team) {
        for (TaskGroup group : quest.taskGroups()) {
            if (!group.optional() && !isGroupCompleted(quest, group, team)) {
                return false;
            }
        }
        return true;
    }

    public static boolean isQuestStarted(Quest quest, QuestTeamData team) {
        if (team.isQuestCompleted(quest.id())) {
            return true;
        }
        for (TaskGroup group : quest.taskGroups()) {
            if (group instanceof ItemTaskGroup itemGroup) {
                for (int i = 0; i < itemGroup.entries().size(); i++) {
                    if (team.getTaskProgress(quest.id(), entryKey(group.id(), i)) > 0L) {
                        return true;
                    }
                }
            } else if (team.getTaskProgress(quest.id(), group.id()) > 0L) {
                return true;
            }
        }
        return false;
    }

    public static boolean areDependenciesMet(QuestPackSnapshot snapshot, Quest quest, QuestTeamData team) {
        if (quest.dependencies().isEmpty()) {
            return true;
        }
        int completedDeps = 0;
        int startedDeps = 0;
        int validDeps = 0;

        for (QuestDependency depRef : quest.dependencies()) {
            String depId = depRef.id();
            Quest dep = snapshot.findQuest(depId).orElse(null);
            if (dep == null) {
                continue;
            }
            validDeps++;
            if (team.isQuestCompleted(depId)) {
                completedDeps++;
                startedDeps++;
            } else if (isQuestStarted(dep, team)) {
                startedDeps++;
            }
        }

        if (validDeps == 0) {
            return true;
        }

        if (quest.minRequiredDependencies() > 0) {
            return completedDeps >= Math.min(quest.minRequiredDependencies(), validDeps);
        }

        return switch (quest.dependencyRequirement()) {
            case ALL_COMPLETED -> completedDeps >= validDeps;
            case ONE_COMPLETED -> completedDeps >= 1;
            case ALL_STARTED -> startedDeps >= validDeps;
            case ONE_STARTED -> startedDeps >= 1;
        };
    }

    public static boolean canStartTasks(QuestPackSnapshot snapshot, Quest quest, QuestTeamData team) {
        if (team.isQuestCompleted(quest.id())) {
            return false;
        }
        ProgressionMode mode = snapshot.effectiveProgressionMode(quest);
        if (mode == ProgressionMode.FLEXIBLE) {
            return true;
        }
        return areDependenciesMet(snapshot, quest, team);
    }

    public static boolean isQuestVisible(QuestPackSnapshot snapshot, Quest quest, QuestTeamData team) {
        return isQuestVisible(snapshot, quest, team, new HashSet<>());
    }

    private static boolean isQuestVisible(QuestPackSnapshot snapshot, Quest quest, QuestTeamData team, Set<String> visiting) {
        if (!visiting.add(quest.id())) {
            return true;
        }
        try {
            if (team.isQuestCompleted(quest.id())) {
                return true;
            }
            if (quest.invisible()) {
                int threshold = Math.max(1, quest.invisibleUntilTasks());
                int done = completedRequiredGroupCount(quest, team);
                if (done < threshold) {
                    return false;
                }
            }
            if (quest.hideUntilDepsComplete() && !areDependenciesMet(snapshot, quest, team)) {
                return false;
            }
            if (quest.hideUntilDepsVisible()) {
                for (QuestDependency depRef : quest.dependencies()) {
                    Quest dep = snapshot.findQuest(depRef.id()).orElse(null);
                    if (dep != null && !isQuestVisible(snapshot, dep, team, visiting)) {
                        return false;
                    }
                }
            }
            return true;
        } finally {
            visiting.remove(quest.id());
        }
    }

    public static boolean isRewardClaimed(Quest quest, QuestReward reward, QuestTeamData team, PlayerQuestData player) {
        String key = QuestTeamData.rewardKey(quest.id(), reward.id());
        return reward.teamReward()
                ? team.teamClaimedRewards.contains(key)
                : player.claimedRewards.contains(key);
    }

    public static boolean hasUnclaimedRewards(Quest quest, QuestTeamData team, PlayerQuestData player) {
        if (!team.isQuestCompleted(quest.id())) {
            return false;
        }
        for (QuestReward reward : quest.rewards()) {
            if (!isRewardClaimed(quest, reward, team, player)) {
                return true;
            }
        }
        return false;
    }

    public static QuestStatus getQuestStatus(QuestPackSnapshot snapshot, Quest quest, QuestTeamData team, PlayerQuestData player) {
        if (team.isQuestCompleted(quest.id())) {
            return hasUnclaimedRewards(quest, team, player)
                    ? QuestStatus.COMPLETED_UNCLAIMED
                    : QuestStatus.COMPLETED;
        }
        if (!areDependenciesMet(snapshot, quest, team)) {
            return QuestStatus.LOCKED;
        }
        if (isQuestStarted(quest, team)) {
            return QuestStatus.IN_PROGRESS;
        }
        return QuestStatus.AVAILABLE;
    }

    public static boolean checkAndCompleteQuest(QuestPackSnapshot snapshot, Quest quest, QuestTeamData team, long nowMillis) {
        if (team.isQuestCompleted(quest.id())) {
            return false;
        }
        if (!areDependenciesMet(snapshot, quest, team)) {
            return false;
        }
        if (areAllRequiredGroupsCompleted(quest, team)) {
            team.markQuestCompleted(quest.id(), nowMillis);
            return true;
        }
        return false;
    }

    public static boolean resetRepeatableIfAllClaimed(Quest quest, QuestTeamData team, PlayerQuestData player) {
        if (!quest.canRepeat() || !team.isQuestCompleted(quest.id())) {
            return false;
        }
        if (!hasUnclaimedRewards(quest, team, player)) {
            team.clearQuestProgress(quest.id());
            player.clearQuestClaims(quest.id());
            return true;
        }
        return false;
    }
}

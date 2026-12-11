package xyz.eaker.etquest.progress;

import xyz.eaker.etquest.model.ProgressionMode;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.reward.QuestReward;
import xyz.eaker.etquest.task.QuestTask;

import java.util.HashSet;
import java.util.Set;

/**
 * Pure, deterministic state machine evaluating quest visibility, unlock state, task progress, and rewards.
 */
public final class QuestStateEvaluator {
    private QuestStateEvaluator() {
    }

    public static boolean isTaskCompleted(Quest quest, QuestTask task, QuestTeamData team) {
        if (team.isQuestCompleted(quest.id())) {
            return true;
        }
        return team.getTaskProgress(quest.id(), task.id()) >= task.maxProgress();
    }

    public static int completedRequiredTaskCount(Quest quest, QuestTeamData team) {
        int count = 0;
        for (QuestTask task : quest.tasks()) {
            if (!task.optionalTask() && isTaskCompleted(quest, task, team)) {
                count++;
            }
        }
        return count;
    }

    public static boolean areAllRequiredTasksCompleted(Quest quest, QuestTeamData team) {
        if (quest.tasks().isEmpty()) {
            return true;
        }
        int requiredTotal = 0;
        int completed = 0;
        for (QuestTask task : quest.tasks()) {
            if (!task.optionalTask()) {
                requiredTotal++;
                if (team.getTaskProgress(quest.id(), task.id()) >= task.maxProgress()) {
                    completed++;
                }
            }
        }
        if (requiredTotal == 0) {
            return true;
        }
        int threshold = quest.minRequiredTasks() > 0
                ? Math.min(quest.minRequiredTasks(), requiredTotal)
                : requiredTotal;
        return completed >= threshold;
    }

    public static boolean isQuestStarted(Quest quest, QuestTeamData team) {
        if (team.isQuestCompleted(quest.id())) {
            return true;
        }
        for (QuestTask task : quest.tasks()) {
            if (team.getTaskProgress(quest.id(), task.id()) > 0L) {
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

        for (String depId : quest.dependencies()) {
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
                int done = completedRequiredTaskCount(quest, team);
                if (done < threshold) {
                    return false;
                }
            }
            if (quest.hideUntilDepsComplete() && !areDependenciesMet(snapshot, quest, team)) {
                return false;
            }
            if (quest.hideUntilDepsVisible()) {
                for (String depId : quest.dependencies()) {
                    Quest dep = snapshot.findQuest(depId).orElse(null);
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

    /**
     * Checks if a quest now meets completion criteria and marks it completed if so.
     *
     * @return true if the quest newly transitioned to completed
     */
    public static boolean checkAndCompleteQuest(QuestPackSnapshot snapshot, Quest quest, QuestTeamData team, long nowMillis) {
        if (team.isQuestCompleted(quest.id())) {
            return false;
        }
        if (!areDependenciesMet(snapshot, quest, team)) {
            return false;
        }
        if (areAllRequiredTasksCompleted(quest, team)) {
            team.markQuestCompleted(quest.id(), nowMillis);
            return true;
        }
        return false;
    }

    /**
     * If a quest is repeatable and all rewards have been claimed, resets its progress.
     */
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

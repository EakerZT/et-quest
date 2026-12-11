package xyz.eaker.etquest.network;

import xyz.eaker.etquest.io.QuestManager;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.progress.PlayerQuestData;
import xyz.eaker.etquest.progress.QuestTeamData;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Client-side reactive cache of the local player's team and personal quest progress.
 */
public final class ClientQuestState {
    private static final ClientQuestState INSTANCE = new ClientQuestState();

    private QuestTeamData teamData = new QuestTeamData(new UUID(0L, 0L), "", new UUID(0L, 0L));
    private PlayerQuestData playerData = new PlayerQuestData(new UUID(0L, 0L));
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();
    private final List<java.util.function.Consumer<String>> questCompletedListeners = new CopyOnWriteArrayList<>();

    private ClientQuestState() {
    }

    public static ClientQuestState getInstance() {
        return INSTANCE;
    }

    public QuestPackSnapshot snapshot() {
        return QuestManager.getInstance().snapshot();
    }

    public QuestTeamData teamData() {
        return teamData;
    }

    public PlayerQuestData playerData() {
        return playerData;
    }

    public void addChangeListener(Runnable listener) {
        changeListeners.add(listener);
    }

    public void removeChangeListener(Runnable listener) {
        changeListeners.remove(listener);
    }

    public void addQuestCompletedListener(java.util.function.Consumer<String> listener) {
        questCompletedListeners.add(listener);
    }

    public void applyFullSync(SyncProgressFullPayload payload) {
        QuestTeamData nextTeam = new QuestTeamData();
        nextTeam.teamId = payload.teamId();
        nextTeam.name = payload.teamName();
        nextTeam.taskProgress.putAll(payload.taskProgress());
        nextTeam.completedQuests.putAll(payload.completedQuests());
        nextTeam.teamClaimedRewards.addAll(payload.teamClaimedRewards());

        PlayerQuestData nextPlayer = new PlayerQuestData(payload.teamId());
        nextPlayer.claimedRewards.addAll(payload.personalClaimedRewards());
        nextPlayer.pinnedQuests.addAll(payload.pinnedQuests());

        this.teamData = nextTeam;
        this.playerData = nextPlayer;
        notifyChanged();
    }

    public void applyDelta(SyncProgressDeltaPayload delta) {
        switch (delta.kind()) {
            case TASK_PROGRESS -> teamData.setTaskProgress(delta.questId(), delta.targetId(), delta.numericValue());
            case QUEST_COMPLETED -> {
                boolean newlyCompleted = !teamData.isQuestCompleted(delta.questId());
                teamData.markQuestCompleted(delta.questId(), delta.numericValue());
                if (newlyCompleted) {
                    for (var listener : questCompletedListeners) {
                        listener.accept(delta.questId());
                    }
                }
            }
            case TEAM_REWARD_CLAIMED -> teamData.teamClaimedRewards.add(QuestTeamData.rewardKey(delta.questId(), delta.targetId()));
            case PERSONAL_REWARD_CLAIMED -> playerData.claimedRewards.add(QuestTeamData.rewardKey(delta.questId(), delta.targetId()));
            case QUEST_RESET -> {
                teamData.clearQuestProgress(delta.questId());
                playerData.clearQuestClaims(delta.questId());
            }
            case PIN_CHANGED -> {
                if (delta.numericValue() != 0L) {
                    playerData.pinnedQuests.add(delta.questId());
                } else {
                    playerData.pinnedQuests.remove(delta.questId());
                }
            }
        }
        notifyChanged();
    }

    public void clear() {
        this.teamData = new QuestTeamData(new UUID(0L, 0L), "", new UUID(0L, 0L));
        this.playerData = new PlayerQuestData(new UUID(0L, 0L));
        notifyChanged();
    }

    private void notifyChanged() {
        for (Runnable listener : changeListeners) {
            listener.run();
        }
    }
}

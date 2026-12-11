package xyz.eaker.etquest.progress;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedDataType;
import xyz.eaker.etlib.api.manager.ETManagedSavedData;
import xyz.eaker.etlib.api.manager.annotation.AutoPersist;
import xyz.eaker.etquest.ETQuestMod;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Overworld-level SavedData holding all teams' and players' quest progress.
 * Powered by {@code etlib} {@link ETManagedSavedData} + {@code @AutoPersist}.
 */
public final class QuestProgressSavedData extends ETManagedSavedData {
    public static final SavedDataType<QuestProgressSavedData> TYPE = ETManagedSavedData.createType(
            ETQuestMod.id("quest_progress"),
            QuestProgressSavedData::new
    );

    @AutoPersist
    public final Map<UUID, QuestTeamData> teams = new HashMap<>();

    @AutoPersist
    public final Map<UUID, PlayerQuestData> players = new HashMap<>();

    public QuestProgressSavedData() {
    }

    public static QuestProgressSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(TYPE);
    }

    public PlayerQuestData getOrCreatePlayer(UUID playerId, String playerName) {
        PlayerQuestData playerData = players.get(playerId);
        if (playerData == null) {
            UUID soloTeamId = playerId;
            QuestTeamData team = teams.computeIfAbsent(soloTeamId, id -> new QuestTeamData(id, playerName, playerId));
            team.members.add(playerId);
            playerData = new PlayerQuestData(soloTeamId);
            players.put(playerId, playerData);
            markDirty();
        } else if (!teams.containsKey(playerData.teamId)) {
            QuestTeamData team = new QuestTeamData(playerData.teamId, playerName, playerId);
            teams.put(team.teamId, team);
            markDirty();
        }
        return playerData;
    }

    public QuestTeamData getOrCreateTeamForPlayer(UUID playerId, String playerName) {
        PlayerQuestData player = getOrCreatePlayer(playerId, playerName);
        return teams.get(player.teamId);
    }

    public Optional<QuestTeamData> findTeam(UUID teamId) {
        return Optional.ofNullable(teams.get(teamId));
    }

    /**
     * Moves a player into another existing team (Party join).
     */
    public boolean joinTeam(UUID playerId, String playerName, UUID targetTeamId) {
        QuestTeamData target = teams.get(targetTeamId);
        if (target == null) {
            return false;
        }
        PlayerQuestData player = getOrCreatePlayer(playerId, playerName);
        QuestTeamData oldTeam = teams.get(player.teamId);
        if (oldTeam != null) {
            oldTeam.members.remove(playerId);
        }
        player.teamId = targetTeamId;
        target.members.add(playerId);
        markDirty();
        return true;
    }

    /**
     * Leaves the current party and returns the player to their solo team.
     */
    public QuestTeamData leaveTeam(UUID playerId, String playerName) {
        PlayerQuestData player = getOrCreatePlayer(playerId, playerName);
        QuestTeamData oldTeam = teams.get(player.teamId);
        if (oldTeam != null && !oldTeam.teamId.equals(playerId)) {
            oldTeam.members.remove(playerId);
        }
        QuestTeamData solo = teams.computeIfAbsent(playerId, id -> new QuestTeamData(id, playerName, playerId));
        solo.members.add(playerId);
        player.teamId = solo.teamId;
        markDirty();
        return solo;
    }
}

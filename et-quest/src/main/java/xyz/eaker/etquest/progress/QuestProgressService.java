package xyz.eaker.etquest.progress;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.io.QuestManager;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.model.RewardTable;
import xyz.eaker.etquest.network.ClaimRewardPayload;
import xyz.eaker.etquest.network.PinQuestPayload;
import xyz.eaker.etquest.network.SubmitTaskPayload;
import xyz.eaker.etquest.network.SyncProgressDeltaPayload;
import xyz.eaker.etquest.network.SyncProgressFullPayload;
import xyz.eaker.etquest.network.SyncQuestPackPayload;
import xyz.eaker.etquest.reward.ChoiceReward;
import xyz.eaker.etquest.reward.ItemReward;
import xyz.eaker.etquest.reward.QuestReward;
import xyz.eaker.etquest.reward.XpReward;
import xyz.eaker.etquest.task.CheckmarkTask;
import xyz.eaker.etquest.task.ItemTask;
import xyz.eaker.etquest.task.QuestTask;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Authoritative server-side service executing task detection, submission, reward claiming, and sync.
 */
public final class QuestProgressService {
    private static final QuestProgressService INSTANCE = new QuestProgressService();
    private final AtomicReference<QuestTaskIndex> taskIndex = new AtomicReference<>(QuestTaskIndex.build(QuestPackSnapshot.EMPTY));

    private QuestProgressService() {
        QuestManager.getInstance().addReloadListener(snapshot -> taskIndex.set(QuestTaskIndex.build(snapshot)));
    }

    public static QuestProgressService getInstance() {
        return INSTANCE;
    }

    public void syncAllToPlayer(ServerPlayer player) {
        QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
        PacketDistributor.sendToPlayer(player, SyncQuestPackPayload.fromSnapshot(snapshot));
        syncProgressToPlayer(player);
    }

    public void syncProgressToPlayer(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        QuestProgressSavedData saved = QuestProgressSavedData.get(server);
        PlayerQuestData playerData = saved.getOrCreatePlayer(player.getUUID(), player.getName().getString());
        QuestTeamData teamData = saved.getOrCreateTeamForPlayer(player.getUUID(), player.getName().getString());
        PacketDistributor.sendToPlayer(player, SyncProgressFullPayload.of(teamData, playerData));
    }

    public void broadcastQuestPack(MinecraftServer server) {
        SyncQuestPackPayload payload = SyncQuestPackPayload.fromSnapshot(QuestManager.getInstance().snapshot());
        PacketDistributor.sendToAllPlayers(payload);
    }

    /**
     * Evaluates non-consumed {@link ItemTask}s against the player's inventory using the inverted index.
     */
    public void checkInventoryTasks(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
        if (snapshot.questsById().isEmpty()) {
            return;
        }
        QuestTaskIndex index = taskIndex.get();
        Inventory inv = player.getInventory();
        Set<QuestTaskIndex.ItemTaskBinding> candidates = new HashSet<>();

        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            candidates.addAll(index.findByItem(itemId));
        }
        // Also check tag-based bindings when present
        if (!index.allItemTagBindings().isEmpty()) {
            for (var entry : index.allItemTagBindings().entrySet()) {
                TagKey<Item> tagKey = TagKey.create(Registries.ITEM, entry.getKey());
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack stack = inv.getItem(i);
                    if (!stack.isEmpty() && stack.is(tagKey)) {
                        candidates.addAll(entry.getValue());
                        break;
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            return;
        }

        QuestProgressSavedData saved = QuestProgressSavedData.get(server);
        QuestTeamData team = saved.getOrCreateTeamForPlayer(player.getUUID(), player.getName().getString());

        for (QuestTaskIndex.ItemTaskBinding binding : candidates) {
            Quest quest = binding.quest();
            ItemTask task = binding.task();
            if (task.consumeItems() || task.onlyFromCrafting()) {
                continue;
            }
            if (!QuestStateEvaluator.canStartTasks(snapshot, quest, team)) {
                continue;
            }
            long current = team.getTaskProgress(quest.id(), task.id());
            if (current >= task.maxProgress()) {
                continue;
            }
            long found = countMatchingItems(inv, task);
            long next = Math.min(task.maxProgress(), Math.max(current, found));
            if (next > current) {
                updateTaskProgress(server, player, saved, snapshot, team, quest, task, next);
            }
        }
    }

    public void handleSubmitTask(ServerPlayer player, SubmitTaskPayload payload) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
        Quest quest = snapshot.findQuest(payload.questId()).orElse(null);
        if (quest == null) {
            return;
        }
        QuestTask task = quest.findTask(payload.taskId()).orElse(null);
        if (task == null) {
            return;
        }

        QuestProgressSavedData saved = QuestProgressSavedData.get(server);
        QuestTeamData team = saved.getOrCreateTeamForPlayer(player.getUUID(), player.getName().getString());
        if (!QuestStateEvaluator.canStartTasks(snapshot, quest, team)) {
            return;
        }

        long current = team.getTaskProgress(quest.id(), task.id());
        if (current >= task.maxProgress()) {
            return;
        }

        if (task instanceof CheckmarkTask) {
            updateTaskProgress(server, player, saved, snapshot, team, quest, task, 1L);
        } else if (task instanceof ItemTask itemTask) {
            long needed = itemTask.maxProgress() - current;
            if (itemTask.consumeItems()) {
                long consumed = consumeMatchingItems(player.getInventory(), itemTask, needed);
                if (consumed > 0L) {
                    updateTaskProgress(server, player, saved, snapshot, team, quest, task, current + consumed);
                }
            } else {
                long found = countMatchingItems(player.getInventory(), itemTask);
                long next = Math.min(itemTask.maxProgress(), Math.max(current, found));
                if (next > current) {
                    updateTaskProgress(server, player, saved, snapshot, team, quest, task, next);
                }
            }
        }
    }

    public void handleClaimReward(ServerPlayer player, ClaimRewardPayload payload) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
        QuestProgressSavedData saved = QuestProgressSavedData.get(server);
        PlayerQuestData playerData = saved.getOrCreatePlayer(player.getUUID(), player.getName().getString());
        QuestTeamData team = saved.getOrCreateTeamForPlayer(player.getUUID(), player.getName().getString());

        if (payload.claimAll()) {
            for (Chapter chapter : snapshot.chapters()) {
                for (Quest quest : chapter.quests()) {
                    if (!team.isQuestCompleted(quest.id())) {
                        continue;
                    }
                    for (QuestReward reward : quest.rewards()) {
                        if (!reward.excludeFromClaimAll() && !QuestStateEvaluator.isRewardClaimed(quest, reward, team, playerData)) {
                            grantAndRecordReward(server, saved, snapshot, player, team, playerData, quest, reward, -1);
                        }
                    }
                }
            }
            return;
        }

        Quest quest = snapshot.findQuest(payload.questId()).orElse(null);
        if (quest == null || !team.isQuestCompleted(quest.id())) {
            return;
        }
        QuestReward reward = quest.findReward(payload.rewardId()).orElse(null);
        if (reward == null || QuestStateEvaluator.isRewardClaimed(quest, reward, team, playerData)) {
            return;
        }
        grantAndRecordReward(server, saved, snapshot, player, team, playerData, quest, reward, payload.choiceIndex());
    }

    public void handlePinQuest(ServerPlayer player, PinQuestPayload payload) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        QuestProgressSavedData saved = QuestProgressSavedData.get(server);
        PlayerQuestData playerData = saved.getOrCreatePlayer(player.getUUID(), player.getName().getString());
        if (payload.pinned()) {
            playerData.pinnedQuests.add(payload.questId());
        } else {
            playerData.pinnedQuests.remove(payload.questId());
        }
        saved.markDirty();
        PacketDistributor.sendToPlayer(player, new SyncProgressDeltaPayload(
                SyncProgressDeltaPayload.Kind.PIN_CHANGED,
                payload.questId(),
                "",
                payload.pinned() ? 1L : 0L
        ));
    }

    private void updateTaskProgress(
            MinecraftServer server,
            ServerPlayer actor,
            QuestProgressSavedData saved,
            QuestPackSnapshot snapshot,
            QuestTeamData team,
            Quest quest,
            QuestTask task,
            long newValue
    ) {
        team.setTaskProgress(quest.id(), task.id(), newValue);
        saved.markDirty();
        sendDeltaToTeam(server, team, new SyncProgressDeltaPayload(
                SyncProgressDeltaPayload.Kind.TASK_PROGRESS,
                quest.id(),
                task.id(),
                newValue
        ));

        long now = System.currentTimeMillis();
        if (QuestStateEvaluator.checkAndCompleteQuest(snapshot, quest, team, now)) {
            saved.markDirty();
            sendDeltaToTeam(server, team, new SyncProgressDeltaPayload(
                    SyncProgressDeltaPayload.Kind.QUEST_COMPLETED,
                    quest.id(),
                    "",
                    now
            ));
            if (actor != null) {
                Component questBracket = Component.literal("[")
                        .append(quest.title().toComponent())
                        .append("]")
                        .withStyle(ChatFormatting.GREEN);
                Component announcement = Component.translatable(
                        "et_quest.chat.quest_completed",
                        actor.getDisplayName(),
                        questBracket
                );
                server.getPlayerList().broadcastSystemMessage(announcement, false);
            }
        }
    }

    private void grantAndRecordReward(
            MinecraftServer server,
            QuestProgressSavedData saved,
            QuestPackSnapshot snapshot,
            ServerPlayer player,
            QuestTeamData team,
            PlayerQuestData playerData,
            Quest quest,
            QuestReward reward,
            int choiceIndex
    ) {
        if (!grantReward(snapshot, player, reward, choiceIndex)) {
            return;
        }
        String key = QuestTeamData.rewardKey(quest.id(), reward.id());
        if (reward.teamReward()) {
            team.teamClaimedRewards.add(key);
            sendDeltaToTeam(server, team, new SyncProgressDeltaPayload(
                    SyncProgressDeltaPayload.Kind.TEAM_REWARD_CLAIMED,
                    quest.id(),
                    reward.id(),
                    1L
            ));
        } else {
            playerData.claimedRewards.add(key);
            PacketDistributor.sendToPlayer(player, new SyncProgressDeltaPayload(
                    SyncProgressDeltaPayload.Kind.PERSONAL_REWARD_CLAIMED,
                    quest.id(),
                    reward.id(),
                    1L
            ));
        }

        if (QuestStateEvaluator.resetRepeatableIfAllClaimed(quest, team, playerData)) {
            sendDeltaToTeam(server, team, new SyncProgressDeltaPayload(
                    SyncProgressDeltaPayload.Kind.QUEST_RESET,
                    quest.id(),
                    "",
                    0L
            ));
        }
        saved.markDirty();
    }

    private boolean grantReward(QuestPackSnapshot snapshot, ServerPlayer player, QuestReward reward, int choiceIndex) {
        if (reward instanceof ItemReward itemReward) {
            Item item = BuiltInRegistries.ITEM.getValue(itemReward.item().id());
            if (item == null) {
                ETQuestMod.LOGGER.warn("ItemReward references unknown item: {}", itemReward.item().id());
                return false;
            }
            int bonus = itemReward.randomBonus() > 0 ? player.getRandom().nextInt(itemReward.randomBonus() + 1) : 0;
            int total = Math.max(1, itemReward.item().count() + bonus);
            giveItemStack(player, new ItemStack(item, total));
            return true;
        }
        if (reward instanceof XpReward xpReward) {
            if (xpReward.xp() > 0) {
                player.giveExperiencePoints(xpReward.xp());
            }
            if (xpReward.xpLevels() > 0) {
                player.giveExperienceLevels(xpReward.xpLevels());
            }
            return true;
        }
        if (reward instanceof ChoiceReward choiceReward) {
            RewardTable table = snapshot.findRewardTable(choiceReward.tableId()).orElse(null);
            if (table == null || choiceIndex < 0 || choiceIndex >= table.rewards().size()) {
                return false;
            }
            QuestReward chosen = table.rewards().get(choiceIndex).reward();
            return grantReward(snapshot, player, chosen, -1);
        }
        return false;
    }

    private static void giveItemStack(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private static long countMatchingItems(Inventory inv, ItemTask task) {
        long total = 0L;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && matchesItemTask(stack, task)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static long consumeMatchingItems(Inventory inv, ItemTask task, long needed) {
        long remaining = needed;
        for (int i = 0; i < inv.getContainerSize() && remaining > 0L; i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && matchesItemTask(stack, task)) {
                int take = (int) Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
        if (remaining < needed) {
            inv.setChanged();
        }
        return needed - remaining;
    }

    private static boolean matchesItemTask(ItemStack stack, ItemTask task) {
        if (task.ingredient().item().isPresent()) {
            Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            return task.ingredient().item().get().equals(itemId);
        }
        if (task.ingredient().tag().isPresent()) {
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, task.ingredient().tag().get());
            return stack.is(tagKey);
        }
        return false;
    }

    private static void sendDeltaToTeam(MinecraftServer server, QuestTeamData team, SyncProgressDeltaPayload delta) {
        List<ServerPlayer> online = server.getPlayerList().getPlayers();
        for (ServerPlayer member : online) {
            UUID id = member.getUUID();
            if (team.members.contains(id)) {
                PacketDistributor.sendToPlayer(member, delta);
            }
        }
    }
}

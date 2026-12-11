package xyz.eaker.etquest.progress;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.network.PacketDistributor;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.io.QuestManager;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.MatchComponentsMode;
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
import xyz.eaker.etquest.task.BiomeTaskGroup;
import xyz.eaker.etquest.task.CheckTaskGroup;
import xyz.eaker.etquest.task.DimensionTaskGroup;
import xyz.eaker.etquest.task.ItemTaskGroup;
import xyz.eaker.etquest.task.ResourceEntry;
import xyz.eaker.etquest.task.TaskGroup;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Authoritative server-side service executing task group detection (item/fluid with Data Components,
 * dimension, biome, check), partial cumulative submission, reward claiming, and delta sync.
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
        MinecraftServer server = player.level().getServer();
        QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
        PacketDistributor.sendToPlayer(player, SyncQuestPackPayload.fromSnapshot(
                snapshot, server != null ? server.registryAccess() : null));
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
        SyncQuestPackPayload payload = SyncQuestPackPayload.fromSnapshot(
                QuestManager.getInstance().snapshot(), server.registryAccess());
        PacketDistributor.sendToAllPlayers(payload);
    }

    /**
     * Evaluates non-consumed item entries, dimension groups, and biome groups for a player.
     */
    public void checkPlayerTasks(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
        if (snapshot.questsById().isEmpty()) {
            return;
        }
        QuestTaskIndex index = taskIndex.get();
        QuestProgressSavedData saved = QuestProgressSavedData.get(server);
        QuestTeamData team = saved.getOrCreateTeamForPlayer(player.getUUID(), player.getName().getString());

        // 1. Non-consumed item entries via inverted index
        Inventory inv = player.getInventory();
        Set<QuestTaskIndex.ItemEntryBinding> itemCandidates = new HashSet<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            itemCandidates.addAll(index.findByItem(itemId));
        }
        if (!index.allItemTagBindings().isEmpty()) {
            for (var entry : index.allItemTagBindings().entrySet()) {
                TagKey<Item> tagKey = TagKey.create(Registries.ITEM, entry.getKey());
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack stack = inv.getItem(i);
                    if (!stack.isEmpty() && stack.is(tagKey)) {
                        itemCandidates.addAll(entry.getValue());
                        break;
                    }
                }
            }
        }
        for (QuestTaskIndex.ItemEntryBinding binding : itemCandidates) {
            if (binding.group().consume()) continue;
            if (!QuestStateEvaluator.canStartTasks(snapshot, binding.quest(), team)) continue;
            String key = QuestStateEvaluator.entryKey(binding.group().id(), binding.entryIndex());
            long current = team.getTaskProgress(binding.quest().id(), key);
            long target = binding.entry().requiredAmount();
            if (current >= target) continue;
            long found = countMatchingItems(inv, binding.entry());
            long next = Math.min(target, Math.max(current, found));
            if (next > current) {
                updateProgressKey(server, player, saved, snapshot, team, binding.quest(), key, next);
            }
        }

        // 2. Dimension groups
        Identifier currentDim = player.level().dimension().identifier();
        for (QuestTaskIndex.DimensionBinding binding : index.findByDimension(currentDim)) {
            if (!QuestStateEvaluator.canStartTasks(snapshot, binding.quest(), team)) continue;
            String key = binding.group().id();
            if (team.getTaskProgress(binding.quest().id(), key) < 1L) {
                updateProgressKey(server, player, saved, snapshot, team, binding.quest(), key, 1L);
            }
        }

        // 3. Biome groups
        List<QuestTaskIndex.BiomeBinding> biomeBindings = index.allBiomeBindings();
        if (!biomeBindings.isEmpty()) {
            Holder<Biome> currentBiome = player.level().getBiome(player.blockPosition());
            Identifier currentBiomeId = currentBiome.unwrapKey().map(k -> k.identifier()).orElse(null);
            for (QuestTaskIndex.BiomeBinding binding : biomeBindings) {
                if (!QuestStateEvaluator.canStartTasks(snapshot, binding.quest(), team)) continue;
                String key = binding.group().id();
                if (team.getTaskProgress(binding.quest().id(), key) >= 1L) continue;
                BiomeTaskGroup bg = binding.group();
                boolean matched = false;
                if (bg.biome().isPresent() && bg.biome().get().equals(currentBiomeId)) {
                    matched = true;
                } else if (bg.biomeTag().isPresent()) {
                    TagKey<Biome> tagKey = TagKey.create(Registries.BIOME, bg.biomeTag().get());
                    matched = currentBiome.is(tagKey);
                }
                if (matched) {
                    updateProgressKey(server, player, saved, snapshot, team, binding.quest(), key, 1L);
                }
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
        TaskGroup group = quest.findTaskGroup(payload.taskId()).orElse(null);
        if (group == null) {
            return;
        }

        QuestProgressSavedData saved = QuestProgressSavedData.get(server);
        QuestTeamData team = saved.getOrCreateTeamForPlayer(player.getUUID(), player.getName().getString());
        if (!QuestStateEvaluator.canStartTasks(snapshot, quest, team)) {
            return;
        }

        if (group instanceof CheckTaskGroup) {
            if (team.getTaskProgress(quest.id(), group.id()) < 1L) {
                updateProgressKey(server, player, saved, snapshot, team, quest, group.id(), 1L);
            }
        } else if (group instanceof ItemTaskGroup itemGroup) {
            for (int i = 0; i < itemGroup.entries().size(); i++) {
                ResourceEntry entry = itemGroup.entries().get(i);
                String key = QuestStateEvaluator.entryKey(itemGroup.id(), i);
                long current = team.getTaskProgress(quest.id(), key);
                long target = entry.requiredAmount();
                if (current >= target) {
                    continue;
                }
                long needed = target - current;
                if (entry.kind() == ResourceEntry.Kind.ITEM) {
                    if (itemGroup.consume()) {
                        long consumed = consumeMatchingItems(player.getInventory(), entry, needed);
                        if (consumed > 0L) {
                            updateProgressKey(server, player, saved, snapshot, team, quest, key, current + consumed);
                        }
                    } else {
                        long found = countMatchingItems(player.getInventory(), entry);
                        long next = Math.min(target, Math.max(current, found));
                        if (next > current) {
                            updateProgressKey(server, player, saved, snapshot, team, quest, key, next);
                        }
                    }
                } else if (entry.kind() == ResourceEntry.Kind.FLUID) {
                    long delta = itemGroup.consume()
                            ? consumeMatchingFluidBuckets(player, entry, needed)
                            : countMatchingFluidBuckets(player.getInventory(), entry);
                    long next = itemGroup.consume()
                            ? Math.min(target, current + delta)
                            : Math.min(target, Math.max(current, delta));
                    if (next > current) {
                        updateProgressKey(server, player, saved, snapshot, team, quest, key, next);
                    }
                }
            }
        } else if (group instanceof DimensionTaskGroup || group instanceof BiomeTaskGroup) {
            checkPlayerTasks(player);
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

    private void updateProgressKey(
            MinecraftServer server,
            ServerPlayer actor,
            QuestProgressSavedData saved,
            QuestPackSnapshot snapshot,
            QuestTeamData team,
            Quest quest,
            String progressKey,
            long newValue
    ) {
        team.setTaskProgress(quest.id(), progressKey, newValue);
        saved.markDirty();
        sendDeltaToTeam(server, team, new SyncProgressDeltaPayload(
                SyncProgressDeltaPayload.Kind.TASK_PROGRESS,
                quest.id(),
                progressKey,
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
            ItemStack stack = new ItemStack(item, total);
            if (!itemReward.item().components().isEmpty()) {
                stack.applyComponents(itemReward.item().components());
            }
            giveItemStack(player, stack);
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

    private static long countMatchingItems(Inventory inv, ResourceEntry entry) {
        long total = 0L;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && matchesItemEntry(stack, entry)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static long consumeMatchingItems(Inventory inv, ResourceEntry entry, long needed) {
        long remaining = needed;
        for (int i = 0; i < inv.getContainerSize() && remaining > 0L; i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && matchesItemEntry(stack, entry)) {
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

    public static boolean matchesItemEntry(ItemStack stack, ResourceEntry entry) {
        boolean baseMatch = false;
        if (entry.item().isPresent()) {
            Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            baseMatch = entry.item().get().equals(itemId);
        } else if (entry.tag().isPresent()) {
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, entry.tag().get());
            baseMatch = stack.is(tagKey);
        }
        if (!baseMatch) {
            return false;
        }
        return matchesComponents(stack, entry.components(), entry.matchComponents());
    }

    public static boolean matchesComponents(ItemStack stack, DataComponentPatch required, MatchComponentsMode mode) {
        if (mode == MatchComponentsMode.IGNORE) {
            return true;
        }
        if (required == null || required.isEmpty()) {
            return mode != MatchComponentsMode.STRICT || stack.getComponentsPatch().isEmpty();
        }
        if (mode == MatchComponentsMode.STRICT) {
            return stack.getComponentsPatch().equals(required);
        }
        // FUZZY: every explicitly required component in the patch must match on the stack
        for (Map.Entry<DataComponentType<?>, Optional<?>> e : required.entrySet()) {
            DataComponentType<?> type = e.getKey();
            Optional<?> expected = e.getValue();
            if (expected.isPresent()) {
                if (!Objects.equals(stack.get(type), expected.get())) {
                    return false;
                }
            } else if (stack.has(type)) {
                return false;
            }
        }
        return true;
    }

    private static long countMatchingFluidBuckets(Inventory inv, ResourceEntry entry) {
        long totalMb = 0L;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BucketItem bucket && matchesFluid(bucket.content, entry)) {
                totalMb += 1000L * stack.getCount();
            }
        }
        return totalMb;
    }

    private static long consumeMatchingFluidBuckets(ServerPlayer player, ResourceEntry entry, long neededMb) {
        Inventory inv = player.getInventory();
        long bucketsNeeded = neededMb / 1000L;
        if (bucketsNeeded <= 0L) {
            return 0L;
        }
        long consumedBuckets = 0L;
        for (int i = 0; i < inv.getContainerSize() && consumedBuckets < bucketsNeeded; i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BucketItem bucket && matchesFluid(bucket.content, entry)) {
                int take = (int) Math.min(bucketsNeeded - consumedBuckets, stack.getCount());
                stack.shrink(take);
                consumedBuckets += take;
                giveItemStack(player, new ItemStack(Items.BUCKET, take));
            }
        }
        if (consumedBuckets > 0L) {
            inv.setChanged();
        }
        return consumedBuckets * 1000L;
    }

    private static boolean matchesFluid(Fluid fluid, ResourceEntry entry) {
        if (fluid == null || fluid == Fluids.EMPTY) {
            return false;
        }
        if (entry.fluid().isPresent()) {
            return entry.fluid().get().equals(BuiltInRegistries.FLUID.getKey(fluid));
        }
        if (entry.fluidTag().isPresent()) {
            TagKey<Fluid> tagKey = TagKey.create(Registries.FLUID, entry.fluidTag().get());
            return fluid.builtInRegistryHolder().is(tagKey);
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

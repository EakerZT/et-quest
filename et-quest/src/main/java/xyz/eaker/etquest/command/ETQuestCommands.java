package xyz.eaker.etquest.command;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import xyz.eaker.etquest.io.QuestManager;
import xyz.eaker.etquest.io.QuestPackLoader;
import xyz.eaker.etquest.progress.QuestProgressSavedData;
import xyz.eaker.etquest.progress.QuestProgressService;
import xyz.eaker.etquest.progress.QuestTeamData;

/**
 * Server commands under {@code /etquest}: reload and lightweight party management.
 */
public final class ETQuestCommands {
    private ETQuestCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("etquest")
                .then(Commands.literal("reload")
                        .executes(ctx -> {
                            QuestPackLoader.LoadOutcome outcome = QuestManager.getInstance()
                                    .reloadFromDisk(ctx.getSource().getServer().registryAccess());
                            QuestProgressService.getInstance().broadcastQuestPack(ctx.getSource().getServer());
                            int chapters = outcome.snapshot().chapters().size();
                            int quests = outcome.snapshot().questsById().size();
                            int errors = outcome.validation().errors().size();
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal("Reloaded ET Quest: " + chapters + " chapters, "
                                            + quests + " quests (" + errors + " validation errors)."),
                                    true
                            );
                            return 1;
                        }))
                .then(Commands.literal("party")
                        .then(Commands.literal("info")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    QuestProgressSavedData saved = QuestProgressSavedData.get(ctx.getSource().getServer());
                                    QuestTeamData team = saved.getOrCreateTeamForPlayer(player.getUUID(), player.getName().getString());
                                    ctx.getSource().sendSuccess(
                                            () -> Component.literal("Quest Party: " + team.name + " (" + team.members.size() + " members)"),
                                            false
                                    );
                                    return 1;
                                }))
                        .then(Commands.literal("join")
                                .then(Commands.argument("target", EntityArgument.player())
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                            QuestProgressSavedData saved = QuestProgressSavedData.get(ctx.getSource().getServer());
                                            QuestTeamData targetTeam = saved.getOrCreateTeamForPlayer(target.getUUID(), target.getName().getString());
                                            saved.joinTeam(player.getUUID(), player.getName().getString(), targetTeam.teamId);
                                            QuestProgressService.getInstance().syncProgressToPlayer(player);
                                            ctx.getSource().sendSuccess(
                                                    () -> Component.literal("Joined quest party of " + target.getName().getString()),
                                                    false
                                            );
                                            return 1;
                                        })))
                        .then(Commands.literal("leave")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    QuestProgressSavedData saved = QuestProgressSavedData.get(ctx.getSource().getServer());
                                    saved.leaveTeam(player.getUUID(), player.getName().getString());
                                    QuestProgressService.getInstance().syncProgressToPlayer(player);
                                    ctx.getSource().sendSuccess(
                                            () -> Component.literal("Left quest party and returned to solo progress."),
                                            false
                                    );
                                    return 1;
                                }))));
    }
}

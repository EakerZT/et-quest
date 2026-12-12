package xyz.eaker.etquest.compat.jiv;

import eakerzt.jiv.api.constants.VanillaTypes;
import eakerzt.jiv.api.gui.builder.IRecipeLayoutBuilder;
import eakerzt.jiv.api.gui.builder.IRecipeSlotBuilder;
import eakerzt.jiv.api.gui.builder.IRecipeUIContext;
import eakerzt.jiv.api.gui.drawable.IDrawable;
import eakerzt.jiv.api.gui.ingredient.IRecipeSlotDrawable;
import eakerzt.jiv.api.helpers.IGuiHelper;
import eakerzt.jiv.api.neoforge.NeoForgeTypes;
import eakerzt.jiv.api.recipe.IFocusGroup;
import eakerzt.jiv.api.recipe.RecipeIngredientRole;
import eakerzt.jiv.api.recipe.category.IRecipeCategory;
import eakerzt.jiv.api.recipe.types.IRecipeType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jspecify.annotations.Nullable;
import xyz.eaker.etlib.api.ui.ETUI;
import xyz.eaker.etlib.ui.core.Align;
import xyz.eaker.etlib.ui.core.UIElement;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.client.ui.QuestIconResolver;
import xyz.eaker.etquest.client.ui.QuestScreen;
import xyz.eaker.etquest.io.QuestManager;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.RewardTable;
import xyz.eaker.etquest.network.ClientQuestState;
import xyz.eaker.etquest.progress.QuestStateEvaluator;
import xyz.eaker.etquest.progress.QuestStatus;
import xyz.eaker.etquest.reward.ChoiceReward;
import xyz.eaker.etquest.reward.ItemReward;
import xyz.eaker.etquest.reward.QuestReward;
import xyz.eaker.etquest.task.ItemTaskGroup;
import xyz.eaker.etquest.task.ResourceEntry;
import xyz.eaker.etquest.task.TaskGroup;

import java.util.ArrayList;
import java.util.List;

/**
 * GTNH-inspired JIV recipe category displaying quests as inspectable recipes:
 * - Inputs: ItemTask & FluidTask (with JIV native non-consumed ∞ marker & fluid amount labels)
 * - Outputs: ItemReward & ChoiceReward table items (with JIV native chance markers)
 * - Declarative etlib card UI with a "View in Quest Book" bidirectional jump button.
 */
public final class QuestRecipeCategory implements IRecipeCategory<QuestJivRecipe> {
    public static final IRecipeType<QuestJivRecipe> RECIPE_TYPE =
            IRecipeType.create(ETQuestMod.MOD_ID, "quest", QuestJivRecipe.class);

    private static final int WIDTH = 176;
    private static final int HEIGHT = 64;

    private final IDrawable icon;

    public QuestRecipeCategory(IGuiHelper guiHelper) {
        this.icon = guiHelper.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(Items.WRITABLE_BOOK));
    }

    @Override
    public IRecipeType<QuestJivRecipe> getRecipeType() {
        return RECIPE_TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("et_quest.jiv.category.title");
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public @Nullable IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, QuestJivRecipe recipe, IFocusGroup focuses) {
        Quest quest = recipe.quest();
        int inputIndex = 0;
        for (TaskGroup group : quest.taskGroups()) {
            if (group instanceof ItemTaskGroup itemGroup) {
                for (ResourceEntry entry : itemGroup.entries()) {
                    if (entry.kind() == ResourceEntry.Kind.ITEM) {
                        List<ItemStack> candidates = QuestIconResolver.resolveItemEntryCandidates(entry);
                        if (!candidates.isEmpty()) {
                            int x = 4 + (inputIndex % 4) * 18;
                            int y = 24 + (inputIndex / 4) * 18;
                            IRecipeSlotBuilder slot = builder.addSlot(RecipeIngredientRole.INPUT, x, y)
                                    .setStandardSlotBackground()
                                    .addItemStacks(candidates)
                                    .setNonConsumed(!itemGroup.consume());
                            slot.setSlotName("in_" + inputIndex);
                            inputIndex++;
                        }
                    } else if (entry.kind() == ResourceEntry.Kind.FLUID) {
                        List<FluidStack> candidates = QuestIconResolver.resolveFluidEntryCandidates(entry);
                        if (!candidates.isEmpty()) {
                            int x = 4 + (inputIndex % 4) * 18;
                            int y = 24 + (inputIndex / 4) * 18;
                            IRecipeSlotBuilder slot = builder.addSlot(RecipeIngredientRole.INPUT, x, y)
                                    .setStandardSlotBackground()
                                    .addIngredients(NeoForgeTypes.FLUID_STACK, candidates)
                                    .setShowFluidAmount(true)
                                    .setNonConsumed(!itemGroup.consume());
                            slot.setSlotName("in_" + inputIndex);
                            inputIndex++;
                        }
                    }
                }
            }
        }

        int outputIndex = 0;
        for (QuestReward reward : quest.rewards()) {
            if (reward instanceof ItemReward itemReward) {
                ItemStack stack = QuestIconResolver.resolveItemRewardStack(itemReward);
                if (!stack.isEmpty()) {
                    int x = 102 + (outputIndex % 4) * 18;
                    int y = 24 + (outputIndex / 4) * 18;
                    builder.addSlot(RecipeIngredientRole.OUTPUT, x, y)
                            .setStandardSlotBackground()
                            .addItemStacks(List.of(stack))
                            .setSlotName("out_" + outputIndex);
                    outputIndex++;
                }
            } else if (reward instanceof ChoiceReward choiceReward) {
                RewardTable table = QuestManager.getInstance().snapshot()
                        .findRewardTable(choiceReward.tableId()).orElse(null);
                if (table != null && !table.rewards().isEmpty()) {
                    double totalWeight = table.emptyWeight()
                            + table.rewards().stream().mapToDouble(RewardTable.Entry::weight).sum();
                    for (RewardTable.Entry entry : table.rewards()) {
                        if (entry.reward() instanceof ItemReward ir) {
                            ItemStack stack = QuestIconResolver.resolveItemRewardStack(ir);
                            if (!stack.isEmpty()) {
                                int x = 102 + (outputIndex % 4) * 18;
                                int y = 24 + (outputIndex / 4) * 18;
                                IRecipeSlotBuilder slot = builder.addSlot(RecipeIngredientRole.OUTPUT, x, y)
                                        .setStandardSlotBackground()
                                        .addItemStacks(List.of(stack))
                                        .setSlotName("out_" + outputIndex);
                                if (totalWeight > 0.0 && entry.weight() > 0.0 && entry.weight() < totalWeight) {
                                    slot.setChance(Math.min(1.0, entry.weight() / totalWeight));
                                }
                                outputIndex++;
                            }
                        }
                    }
                }
            }
        }
    }

    @Override
    public @Nullable UIElement buildRecipeUI(IRecipeUIContext ctx, QuestJivRecipe recipe, IFocusGroup focuses) {
        ClientQuestState state = ClientQuestState.getInstance();
        QuestStatus status = QuestStateEvaluator.getQuestStatus(
                state.snapshot(), recipe.quest(), state.teamData(), state.playerData());

        String badge = switch (status) {
            case COMPLETED -> "[✔] ";
            case COMPLETED_UNCLAIMED -> "[★] ";
            case IN_PROGRESS -> "[…] ";
            case AVAILABLE -> "[ ] ";
            case LOCKED -> "[🔒] ";
        };
        String headerText = badge
                + recipe.chapter().title().toComponent().getString()
                + " › "
                + recipe.quest().title().toComponent().getString();

        UIElement header = ETUI.row(r -> r.gap(4).alignCross(Align.CENTER),
                ETUI.label(headerText).color(0xFF303030).weight(1f),
                ETUI.richButton(Component.translatable("et_quest.jiv.view_in_book"))
                        .height(14)
                        .onClick(e -> QuestScreen.openAndFocus(recipe.quest().id()))
        );

        List<UIElement> inputWidgets = new ArrayList<>();
        for (IRecipeSlotDrawable slot : ctx.slots(RecipeIngredientRole.INPUT)) {
            inputWidgets.add(ctx.slot(slot));
        }
        List<UIElement> outputWidgets = new ArrayList<>();
        for (IRecipeSlotDrawable slot : ctx.slots(RecipeIngredientRole.OUTPUT)) {
            outputWidgets.add(ctx.slot(slot));
        }

        UIElement body;
        if (!inputWidgets.isEmpty() && !outputWidgets.isEmpty()) {
            body = ETUI.row(r -> r.gap(6).alignCross(Align.CENTER),
                    buildSlotGrid(inputWidgets, 4),
                    ETUI.label("→").color(0xFF555555),
                    buildSlotGrid(outputWidgets, 3)
            );
        } else if (!inputWidgets.isEmpty()) {
            body = buildSlotGrid(inputWidgets, 7);
        } else if (!outputWidgets.isEmpty()) {
            body = buildSlotGrid(outputWidgets, 7);
        } else {
            body = ETUI.row(r -> r.gap(2));
        }

        return ETUI.column(c -> {
            c.gap(4);
            c.padding(4);
        }, header, body);
    }

    private static UIElement buildSlotGrid(List<UIElement> widgets, int maxCols) {
        int cols = Math.max(1, maxCols);
        List<UIElement> rows = new ArrayList<>();
        for (int i = 0; i < widgets.size(); i += cols) {
            List<UIElement> slice = widgets.subList(i, Math.min(i + cols, widgets.size()));
            rows.add(ETUI.row(r -> r.gap(2), slice));
        }
        return ETUI.column(c -> c.gap(2), rows);
    }
}

package xyz.eaker.etquest.compat.jiv;

import com.mojang.blaze3d.platform.InputConstants;
import eakerzt.jiv.api.IModPlugin;
import eakerzt.jiv.api.JivPlugin;
import eakerzt.jiv.api.constants.VanillaTypes;
import eakerzt.jiv.api.ingredients.ITypedIngredient;
import eakerzt.jiv.api.neoforge.NeoForgeTypes;
import eakerzt.jiv.api.recipe.IFocus;
import eakerzt.jiv.api.recipe.IRecipeManager;
import eakerzt.jiv.api.recipe.RecipeIngredientRole;
import eakerzt.jiv.api.registration.IRecipeCategoryRegistration;
import eakerzt.jiv.api.registration.IRecipeRegistration;
import eakerzt.jiv.api.runtime.IBookmarkManager;
import eakerzt.jiv.api.runtime.IIngredientManager;
import eakerzt.jiv.api.runtime.IJivKeyMappings;
import eakerzt.jiv.api.runtime.IJivRuntime;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.client.QuestJivBridge;
import xyz.eaker.etquest.client.ui.QuestIconResolver;
import xyz.eaker.etquest.io.QuestManager;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.network.ClientQuestState;
import xyz.eaker.etquest.progress.QuestStateEvaluator;
import xyz.eaker.etquest.progress.QuestTeamData;
import xyz.eaker.etquest.task.ItemTaskGroup;
import xyz.eaker.etquest.task.ResourceEntry;
import xyz.eaker.etquest.task.TaskGroup;

import java.util.ArrayList;
import java.util.List;

/**
 * Optional JIV plugin providing bidirectional integration:
 * 1) "Bookmark Group" action in QuestScreen -> JIV {@link IBookmarkManager#addSubgroup}
 * 2) Quest recipe category ({@code et_quest:quest}) with spoiler protection & hot-reload refresh.
 */
@JivPlugin
public final class ETQuestJivPlugin implements IModPlugin {
    private static final Identifier PLUGIN_UID = ETQuestMod.id("jiv_plugin");

    private volatile IJivRuntime runtime;
    private volatile List<QuestJivRecipe> registeredRecipes = List.of();
    private boolean listenersAttached = false;

    @Override
    public Identifier getPluginUid() {
        return PLUGIN_UID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new QuestRecipeCategory(registration.getJivHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        List<QuestJivRecipe> recipes = collectQuestRecipes(QuestManager.getInstance().snapshot());
        this.registeredRecipes = recipes;
        registration.addRecipes(QuestRecipeCategory.RECIPE_TYPE, recipes);
    }

    @Override
    public void onRuntimeAvailable(IJivRuntime jivRuntime) {
        this.runtime = jivRuntime;
        QuestJivBridge.setBookmarkHandler(this::handleBookmarkQuest);
        QuestJivBridge.setHoveredKeyHandler(this::handleHoveredKey);
        syncSpoilerVisibility();

        if (!listenersAttached) {
            listenersAttached = true;
            ClientQuestState.getInstance().addChangeListener(this::syncSpoilerVisibility);
            QuestManager.getInstance().addReloadListener(this::onQuestPackReloaded);
        }
    }

    @Override
    public void onRuntimeUnavailable() {
        this.runtime = null;
        QuestJivBridge.setBookmarkHandler(null);
        QuestJivBridge.setHoveredKeyHandler(null);
    }

    private boolean handleHoveredKey(Object resource, int keyCode, int scanCode) {
        IJivRuntime rt = this.runtime;
        if (rt == null || resource == null) {
            return false;
        }
        InputConstants.Key inputKey = InputConstants.getKey(new net.minecraft.client.input.KeyEvent(keyCode, scanCode, 0));
        IJivKeyMappings keys = rt.getKeyMappings();
        boolean showRecipe = keys.getShowRecipe().isActiveAndMatches(inputKey);
        boolean showUses = keys.getShowUses().isActiveAndMatches(inputKey);
        boolean toggleBookmark = keys.getBookmark().isActiveAndMatches(inputKey);
        if (!showRecipe && !showUses && !toggleBookmark) {
            return false;
        }

        ITypedIngredient<?> typed = toTypedIngredient(rt.getIngredientManager(), resource);
        if (typed == null) {
            return false;
        }

        if (showRecipe) {
            IFocus<?> focus = rt.getJivHelpers().getFocusFactory().createFocus(RecipeIngredientRole.OUTPUT, typed);
            rt.getRecipesGui().show(focus);
            return true;
        }
        if (showUses) {
            IFocus<?> focus = rt.getJivHelpers().getFocusFactory().createFocus(RecipeIngredientRole.INPUT, typed);
            rt.getRecipesGui().show(focus);
            return true;
        }
        if (toggleBookmark) {
            IBookmarkManager bm = rt.getBookmarkManager();
            if (bm.contains(typed)) {
                bm.remove(typed);
            } else {
                bm.add(typed);
            }
            return true;
        }
        return false;
    }

    private static ITypedIngredient<?> toTypedIngredient(IIngredientManager manager, Object resource) {
        if (resource instanceof ItemStack stack && !stack.isEmpty()) {
            return manager.createTypedIngredient(VanillaTypes.ITEM_STACK, stack.copyWithCount(1), false).orElse(null);
        }
        if (resource instanceof FluidStack fluid && !fluid.isEmpty()) {
            return manager.createTypedIngredient(NeoForgeTypes.FLUID_STACK, fluid.copyWithAmount(1000), false).orElse(null);
        }
        return null;
    }

    private void handleBookmarkQuest(Quest quest, boolean fullAmount) {
        IJivRuntime rt = this.runtime;
        if (rt == null || quest == null) {
            return;
        }
        IIngredientManager ingredientManager = rt.getIngredientManager();
        IBookmarkManager bookmarkManager = rt.getBookmarkManager();
        QuestTeamData team = ClientQuestState.getInstance().teamData();

        List<IBookmarkManager.GroupEntry> entries = new ArrayList<>();
        for (TaskGroup group : quest.taskGroups()) {
            if (group instanceof ItemTaskGroup itemGroup) {
                for (int i = 0; i < itemGroup.entries().size(); i++) {
                    ResourceEntry entry = itemGroup.entries().get(i);
                    long done = QuestStateEvaluator.getEntryProgress(quest, itemGroup, i, team);
                    long target = fullAmount ? entry.requiredAmount() : Math.max(0L, entry.requiredAmount() - done);
                    if (target <= 0L) {
                        continue;
                    }
                    if (entry.kind() == ResourceEntry.Kind.ITEM) {
                        ItemStack stack = QuestIconResolver.resolveItemEntryStack(entry);
                        if (!stack.isEmpty()) {
                            ItemStack single = stack.copyWithCount(1);
                            ingredientManager.createTypedIngredient(VanillaTypes.ITEM_STACK, single, false)
                                    .ifPresent(typed -> entries.add(new IBookmarkManager.GroupEntry(typed, target)));
                        }
                    } else if (entry.kind() == ResourceEntry.Kind.FLUID) {
                        FluidStack fluid = QuestIconResolver.resolveFluidEntryStack(entry);
                        if (!fluid.isEmpty()) {
                            FluidStack normalized = fluid.copyWithAmount(1000);
                            ingredientManager.createTypedIngredient(NeoForgeTypes.FLUID_STACK, normalized, false)
                                    .ifPresent(typed -> entries.add(new IBookmarkManager.GroupEntry(typed, target)));
                        }
                    }
                }
            }
        }

        if (!entries.isEmpty()) {
            // Plain bookmark subgroup (todo=false, linked=false) rather than a linked crafting chain
            bookmarkManager.addSubgroup(entries, false, false);
        }
    }

    private void onQuestPackReloaded(QuestPackSnapshot snapshot) {
        IJivRuntime rt = this.runtime;
        if (rt == null) {
            return;
        }
        IRecipeManager manager = rt.getRecipeManager();
        if (!registeredRecipes.isEmpty()) {
            manager.hideRecipes(QuestRecipeCategory.RECIPE_TYPE, registeredRecipes);
        }
        List<QuestJivRecipe> updated = collectQuestRecipes(snapshot);
        this.registeredRecipes = updated;
        if (!updated.isEmpty()) {
            manager.addRecipes(QuestRecipeCategory.RECIPE_TYPE, updated);
        }
        syncSpoilerVisibility();
    }

    private void syncSpoilerVisibility() {
        IJivRuntime rt = this.runtime;
        if (rt == null || registeredRecipes.isEmpty()) {
            return;
        }
        QuestPackSnapshot snapshot = QuestManager.getInstance().snapshot();
        QuestTeamData team = ClientQuestState.getInstance().teamData();

        List<QuestJivRecipe> toHide = new ArrayList<>();
        List<QuestJivRecipe> toShow = new ArrayList<>();
        for (QuestJivRecipe recipe : registeredRecipes) {
            if (QuestStateEvaluator.isQuestVisible(snapshot, recipe.quest(), team)) {
                toShow.add(recipe);
            } else {
                toHide.add(recipe);
            }
        }
        IRecipeManager manager = rt.getRecipeManager();
        if (!toHide.isEmpty()) {
            manager.hideRecipes(QuestRecipeCategory.RECIPE_TYPE, toHide);
        }
        if (!toShow.isEmpty()) {
            manager.unhideRecipes(QuestRecipeCategory.RECIPE_TYPE, toShow);
        }
    }

    private static List<QuestJivRecipe> collectQuestRecipes(QuestPackSnapshot snapshot) {
        List<QuestJivRecipe> list = new ArrayList<>();
        for (Chapter chapter : snapshot.chapters()) {
            if (chapter.alwaysInvisible()) {
                continue;
            }
            for (Quest quest : chapter.quests()) {
                boolean hasItemOrFluid = quest.taskGroups().stream()
                        .anyMatch(g -> g instanceof ItemTaskGroup ig && !ig.entries().isEmpty());
                boolean hasItemReward = quest.rewards().stream()
                        .anyMatch(r -> r instanceof xyz.eaker.etquest.reward.ItemReward
                                || r instanceof xyz.eaker.etquest.reward.ChoiceReward);
                if (hasItemOrFluid || hasItemReward) {
                    list.add(new QuestJivRecipe(chapter, quest));
                }
            }
        }
        return List.copyOf(list);
    }
}

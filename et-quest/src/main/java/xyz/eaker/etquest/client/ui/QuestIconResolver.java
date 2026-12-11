package xyz.eaker.etquest.client.ui;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import xyz.eaker.etquest.model.IconRef;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.reward.ItemReward;
import xyz.eaker.etquest.reward.QuestReward;
import xyz.eaker.etquest.task.ItemTaskGroup;
import xyz.eaker.etquest.task.ResourceEntry;
import xyz.eaker.etquest.task.TaskGroup;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves quest icons, {@link ResourceEntry} items/fluids (with {@link DataComponentPatch}),
 * and rewards into live {@link ItemStack} / {@link FluidStack} instances for rendering and JIV.
 */
public final class QuestIconResolver {
    private QuestIconResolver() {
    }

    public static ItemStack resolveIcon(IconRef icon) {
        if (icon != null && icon.item().isPresent()) {
            Item item = BuiltInRegistries.ITEM.getValue(icon.item().get());
            if (item != null && item != Items.AIR) {
                ItemStack stack = new ItemStack(item, Math.max(1, icon.count()));
                if (icon.components() != null && !icon.components().isEmpty()) {
                    stack.applyComponents(icon.components());
                }
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    public static ItemStack resolveQuestIcon(Quest quest) {
        ItemStack explicit = resolveIcon(quest.icon());
        if (!explicit.isEmpty()) {
            return explicit;
        }
        for (TaskGroup group : quest.taskGroups()) {
            if (group instanceof ItemTaskGroup itemGroup) {
                for (ResourceEntry entry : itemGroup.entries()) {
                    if (entry.kind() == ResourceEntry.Kind.ITEM) {
                        ItemStack stack = resolveItemEntryStack(entry);
                        if (!stack.isEmpty()) {
                            return stack;
                        }
                    }
                }
            }
        }
        for (QuestReward reward : quest.rewards()) {
            if (reward instanceof ItemReward itemReward) {
                ItemStack stack = resolveItemRewardStack(itemReward);
                if (!stack.isEmpty()) {
                    return stack;
                }
            }
        }
        return new ItemStack(Items.BOOK);
    }

    public static List<ItemStack> resolveItemEntryCandidates(ResourceEntry entry) {
        if (entry.kind() != ResourceEntry.Kind.ITEM) {
            return List.of();
        }
        int displayCount = (int) Math.min(Integer.MAX_VALUE, entry.requiredAmount());
        DataComponentPatch patch = entry.components();
        if (entry.item().isPresent()) {
            Item item = BuiltInRegistries.ITEM.getValue(entry.item().get());
            if (item != null && item != Items.AIR) {
                ItemStack stack = new ItemStack(item, displayCount);
                if (patch != null && !patch.isEmpty()) {
                    stack.applyComponents(patch);
                }
                return List.of(stack);
            }
            return List.of();
        }
        if (entry.tag().isPresent()) {
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, entry.tag().get());
            List<ItemStack> list = new ArrayList<>();
            BuiltInRegistries.ITEM.getTagOrEmpty(tagKey).forEach(holder -> {
                Item item = holder.value();
                if (item != Items.AIR) {
                    ItemStack stack = new ItemStack(item, displayCount);
                    if (patch != null && !patch.isEmpty()) {
                        stack.applyComponents(patch);
                    }
                    list.add(stack);
                }
            });
            return list;
        }
        return List.of();
    }

    public static ItemStack resolveItemEntryStack(ResourceEntry entry) {
        List<ItemStack> candidates = resolveItemEntryCandidates(entry);
        if (candidates.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int idx = (int) ((System.currentTimeMillis() / 1000L) % candidates.size());
        return candidates.get(idx);
    }

    public static List<FluidStack> resolveFluidEntryCandidates(ResourceEntry entry) {
        if (entry.kind() != ResourceEntry.Kind.FLUID) {
            return List.of();
        }
        int displayAmount = (int) Math.min(Integer.MAX_VALUE, entry.requiredAmount());
        DataComponentPatch patch = entry.components();
        if (entry.fluid().isPresent()) {
            Fluid fluid = BuiltInRegistries.FLUID.getValue(entry.fluid().get());
            if (fluid != null && fluid != Fluids.EMPTY) {
                FluidStack stack = new FluidStack(fluid, displayAmount);
                if (patch != null && !patch.isEmpty()) {
                    stack.applyComponents(patch);
                }
                return List.of(stack);
            }
            return List.of();
        }
        if (entry.fluidTag().isPresent()) {
            TagKey<Fluid> tagKey = TagKey.create(Registries.FLUID, entry.fluidTag().get());
            List<FluidStack> list = new ArrayList<>();
            for (Holder<Fluid> holder : BuiltInRegistries.FLUID.getTagOrEmpty(tagKey)) {
                Fluid fluid = holder.value();
                if (fluid != Fluids.EMPTY) {
                    FluidStack stack = new FluidStack(fluid, displayAmount);
                    if (patch != null && !patch.isEmpty()) {
                        stack.applyComponents(patch);
                    }
                    list.add(stack);
                }
            }
            return list;
        }
        return List.of();
    }

    public static FluidStack resolveFluidEntryStack(ResourceEntry entry) {
        List<FluidStack> candidates = resolveFluidEntryCandidates(entry);
        if (candidates.isEmpty()) {
            return FluidStack.EMPTY;
        }
        int idx = (int) ((System.currentTimeMillis() / 1000L) % candidates.size());
        return candidates.get(idx);
    }

    public static ItemStack resolveItemRewardStack(ItemReward reward) {
        Item item = BuiltInRegistries.ITEM.getValue(reward.item().id());
        if (item == null || item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(item, Math.max(1, reward.item().count()));
        if (reward.item().components() != null && !reward.item().components().isEmpty()) {
            stack.applyComponents(reward.item().components());
        }
        return stack;
    }

    public static String formatCompactCount(long value) {
        if (value >= 1_000_000L) {
            return String.format("%.1fM", value / 1_000_000.0);
        }
        if (value >= 10_000L) {
            return (value / 1000L) + "k";
        }
        return Long.toString(value);
    }
}

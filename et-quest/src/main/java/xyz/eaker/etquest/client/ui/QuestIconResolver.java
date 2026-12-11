package xyz.eaker.etquest.client.ui;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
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
import xyz.eaker.etquest.task.FluidTask;
import xyz.eaker.etquest.task.ItemTask;
import xyz.eaker.etquest.task.QuestTask;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves quest icons, tasks, and rewards into live {@link ItemStack} / {@link FluidStack}
 * instances for rendering and JIV hover integration (with 1-second tag cycling).
 */
public final class QuestIconResolver {
    private QuestIconResolver() {
    }

    public static ItemStack resolveIcon(IconRef icon) {
        if (icon != null && icon.item().isPresent()) {
            Item item = BuiltInRegistries.ITEM.getValue(icon.item().get());
            if (item != null && item != Items.AIR) {
                return new ItemStack(item, Math.max(1, icon.count()));
            }
        }
        return ItemStack.EMPTY;
    }

    public static ItemStack resolveQuestIcon(Quest quest) {
        ItemStack explicit = resolveIcon(quest.icon());
        if (!explicit.isEmpty()) {
            return explicit;
        }
        for (QuestTask task : quest.tasks()) {
            if (task instanceof ItemTask itemTask) {
                ItemStack stack = resolveItemTaskStack(itemTask);
                if (!stack.isEmpty()) {
                    return stack;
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

    public static List<ItemStack> resolveItemTaskCandidates(ItemTask task) {
        int displayCount = (int) Math.min(Integer.MAX_VALUE, Math.max(1L, task.count()));
        if (task.ingredient().item().isPresent()) {
            Item item = BuiltInRegistries.ITEM.getValue(task.ingredient().item().get());
            if (item != null && item != Items.AIR) {
                return List.of(new ItemStack(item, displayCount));
            }
            return List.of();
        }
        if (task.ingredient().tag().isPresent()) {
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, task.ingredient().tag().get());
            List<ItemStack> list = new ArrayList<>();
            BuiltInRegistries.ITEM.getTagOrEmpty(tagKey).forEach(holder -> {
                Item item = holder.value();
                if (item != Items.AIR) {
                    list.add(new ItemStack(item, displayCount));
                }
            });
            return list;
        }
        return List.of();
    }

    public static ItemStack resolveItemTaskStack(ItemTask task) {
        List<ItemStack> candidates = resolveItemTaskCandidates(task);
        if (candidates.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int idx = (int) ((System.currentTimeMillis() / 1000L) % candidates.size());
        return candidates.get(idx);
    }

    public static List<FluidStack> resolveFluidTaskCandidates(FluidTask task) {
        int displayAmount = (int) Math.min(Integer.MAX_VALUE, Math.max(1L, task.amount()));
        if (task.fluid().isPresent()) {
            Fluid fluid = BuiltInRegistries.FLUID.getValue(task.fluid().get());
            if (fluid != null && fluid != Fluids.EMPTY) {
                return List.of(new FluidStack(fluid, displayAmount));
            }
            return List.of();
        }
        if (task.fluidTag().isPresent()) {
            TagKey<Fluid> tagKey = TagKey.create(Registries.FLUID, task.fluidTag().get());
            List<FluidStack> list = new ArrayList<>();
            for (Holder<Fluid> holder : BuiltInRegistries.FLUID.getTagOrEmpty(tagKey)) {
                Fluid fluid = holder.value();
                if (fluid != Fluids.EMPTY) {
                    list.add(new FluidStack(fluid, displayAmount));
                }
            }
            return list;
        }
        return List.of();
    }

    public static FluidStack resolveFluidTaskStack(FluidTask task) {
        List<FluidStack> candidates = resolveFluidTaskCandidates(task);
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
        return new ItemStack(item, Math.max(1, reward.item().count()));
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

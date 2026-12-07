package com.qshop.trade;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 物品数量辅助方法。
 */
public final class ItemHelper {

    private ItemHelper() {
    }

    /**
     * 判断两个物品栈是否是"同一种物品"。
     *
     * <p>{@link ItemStack#isSameItemSameTags} 用 {@code Objects.equals} 比较 NBT,
     * 因此"没有 NBT 标签"(null)与"空标签 {@code {}}"(empty CompoundTag)会被判成不同物品。
     * 这个差异对玩家不可见:商店配置里手写/脚本生成的物品通常没有 tag,而游戏内从背包
     * 取出、或经其它模组 {@code getOrCreateTag()} 触碰过的同一件物品会带一个空标签,
     * 结果就是配置里写好的交易条目在背包里"一件都找不到"(无法交易、收购判定为物品不足)。
     *
     * <p>所以这里先按原版严格比较(保留 Forge 能力兼容性检查),不相等时再对
     * "一方无标签、另一方空标签"的情况放宽。
     */
    public static boolean sameItem(ItemStack a, ItemStack b) {
        if (a == null || b == null) {
            return false;
        }
        if (ItemStack.isSameItemSameTags(a, b)) {
            return true;
        }
        if (!a.is(b.getItem())) {
            return false;
        }
        return isEmptyTag(a.getTag()) && isEmptyTag(b.getTag());
    }

    /** 空标签与无标签等价(用于合并同类物品) */
    public static String stackKey(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return stack.getItem().getDescriptionId() + "|" + (isEmptyTag(tag) ? "" : tag.toString());
    }

    private static boolean isEmptyTag(CompoundTag tag) {
        return tag == null || tag.isEmpty();
    }

    /** 统计玩家背包(含副手)中匹配物品的件数 */
    public static int countItems(Player player, ItemStack target) {
        if (target.isEmpty()) {
            return 0;
        }
        int count = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (sameItem(s, target)) {
                count += s.getCount();
            }
        }
        return count;
    }

    /** 从背包扣除指定数量的匹配物品(不足时返回 false 且不扣除) */
    public static boolean removeItems(Player player, ItemStack target, int amount) {
        if (countItems(player, target) < amount) {
            return false;
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize() && amount > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!sameItem(s, target)) {
                continue;
            }
            int take = Math.min(amount, s.getCount());
            s.shrink(take);
            amount -= take;
            if (s.isEmpty()) {
                inv.setItem(i, ItemStack.EMPTY);
            }
        }
        return true;
    }

    /** 背包主物品栏(36格)是否能容纳该物品(整组) */
    public static boolean canFit(Player player, ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        return canFitAll(player, List.of(stack));
    }

    /**
     * 背包主物品栏(36格)是否能同时容纳多组物品：
     * 完整模拟已有半满堆叠与空槽位的消耗，避免多种不同物品竞争同一个空槽而误判。
     */
    public static boolean canFitAll(Player player, List<ItemStack> stacks) {
        if (stacks == null || stacks.isEmpty()) {
            return true;
        }
        Inventory inv = player.getInventory();
        int mainSlots = inv.items.size();
        ItemStack[] simStacks = new ItemStack[mainSlots];
        int[] simCounts = new int[mainSlots];
        for (int i = 0; i < mainSlots; i++) {
            ItemStack s = inv.items.get(i);
            simStacks[i] = s.isEmpty() ? ItemStack.EMPTY : s;
            simCounts[i] = s.isEmpty() ? 0 : s.getCount();
        }
        Map<String, ItemStack> merged = new LinkedHashMap<>();
        for (ItemStack s : stacks) {
            if (s == null || s.isEmpty()) {
                continue;
            }
            String key = stackKey(s);
            ItemStack m = merged.get(key);
            if (m == null) {
                merged.put(key, s.copy());
            } else {
                m.grow(s.getCount());
            }
        }
        for (ItemStack target : merged.values()) {
            int remaining = target.getCount();
            int max = Math.max(1, Math.min(target.getMaxStackSize(), inv.getMaxStackSize()));
            // 先补满已有同类堆叠
            for (int i = 0; i < mainSlots && remaining > 0; i++) {
                if (!simStacks[i].isEmpty() && sameItem(simStacks[i], target) && simCounts[i] < max) {
                    int add = Math.min(remaining, max - simCounts[i]);
                    simCounts[i] += add;
                    remaining -= add;
                }
            }
            // 再占用空槽位
            for (int i = 0; i < mainSlots && remaining > 0; i++) {
                if (simStacks[i].isEmpty()) {
                    int add = Math.min(remaining, max);
                    simStacks[i] = target;
                    simCounts[i] = add;
                    remaining -= add;
                }
            }
            if (remaining > 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * 给予物品,放不下则丢在地上。
     *
     * <p>一个交易单位可能被放大成很多物品,不能把超过物品自身堆叠上限的
     * ItemStack 直接交给 Inventory.add,否则某些物品会被写成非法的超大堆叠。
     * 这里按每个 ItemStack 的实际堆叠上限拆分后再放入背包。</p>
     */
    public static void give(Player player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        int maxStackSize = Math.max(1, stack.getMaxStackSize());
        int remaining = stack.getCount();
        while (remaining > 0) {
            int amount = Math.min(remaining, maxStackSize);
            ItemStack copy = stack.copy();
            copy.setCount(amount);
            boolean added = player.getInventory().add(copy);
            if (!added || !copy.isEmpty()) {
                player.drop(copy, false);
            }
            remaining -= amount;
        }
    }

    public static void giveAll(Player player, List<ItemStack> stacks) {
        for (ItemStack s : stacks) {
            give(player, s);
        }
    }

    public static List<ItemStack> scaled(List<ItemStack> stacks, int units) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : stacks) {
            ItemStack c = s.copy();
            c.setCount(s.getCount() * units);
            out.add(c);
        }
        return out;
    }
}

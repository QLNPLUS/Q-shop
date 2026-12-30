package com.qshop.trade;

import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;

import java.util.LinkedHashSet;
import java.util.List;

/** Fabric item-only transaction boundary. The enclosing trade owns the wallet and ledger. */
final class FabricTradeStorage {
    record Result(boolean transferred, String callbackFailure) {}

    private FabricTradeStorage() {}

    static int maxCapacityUnits(Storage<ItemVariant> output, List<ItemStack> rewards, int maxUnits) {
        int low = 0;
        int high = maxUnits;
        while (low < high) {
            int mid = (int) (low + ((long) high - low + 1L) / 2L);
            if (fits(output, rewards, mid)) low = mid;
            else high = mid - 1;
        }
        return low;
    }

    private static boolean fits(Storage<ItemVariant> output, List<ItemStack> rewards, int units) {
        // Keep legacy conservative addon capacity: do not count slots that inputs might later free.
        // All rewards share one aborted transaction, so each leg sees previous staged legs.
        try (Transaction simulation = Transaction.openOuter()) {
            for (ItemStack stack : rewards) {
                long amount = (long) stack.getCount() * units;
                if (output.insert(normalizedVariant(stack), amount, simulation) != amount) return false;
            }
            return true;
        }
    }

    static int count(Storage<ItemVariant> storage, ItemStack target) {
        int count = 0;
        for (StorageView<ItemVariant> view : storage.nonEmptyViews()) {
            if (matches(view.getResource(), target)) {
                count += (int) Math.min(Integer.MAX_VALUE - count, Math.max(0L, view.getAmount()));
                if (count == Integer.MAX_VALUE) break;
            }
        }
        return count;
    }

    private static boolean extractMatching(Storage<ItemVariant> input, ItemStack target,
                                           long amount, Transaction transaction) {
        // Vanilla/Forge trades treat absent and empty NBT equally. Fabric storage extracts an
        // exact ItemVariant, so use the actual matching resource while keeping distinct real tags.
        var matches = new LinkedHashSet<ItemVariant>();
        for (StorageView<ItemVariant> view : input.nonEmptyViews()) {
            ItemVariant actual = view.getResource();
            if (matches(actual, target)) matches.add(actual);
        }
        long remaining = amount;
        for (ItemVariant variant : matches) {
            long extracted = input.extract(variant, remaining, transaction);
            if (extracted < 0 || extracted > remaining) return false;
            remaining -= extracted;
            if (remaining == 0) return true;
        }
        return false;
    }

    private static boolean matches(ItemVariant variant, ItemStack stack) {
        return ItemHelper.sameItem(variant.toStack(), stack);
    }

    private static ItemVariant normalizedVariant(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.isEmpty()) return ItemVariant.of(stack);
        ItemStack normalized = stack.copy();
        normalized.remove(DataComponents.CUSTOM_DATA);
        return ItemVariant.of(normalized);
    }
    static Result transfer(Storage<ItemVariant> input, Storage<ItemVariant> output,
                           List<ItemStack> pay, List<ItemStack> reward, int units) {
        return transfer(input, output, pay, reward, units, () -> true);
    }

    static Result transfer(Storage<ItemVariant> input, Storage<ItemVariant> output,
                           List<ItemStack> pay, List<ItemStack> reward, int units,
                           BooleanSupplier beforeCommit) {
        if (units <= 0) return new Result(false, null);
        if (pay.isEmpty() && reward.isEmpty()) return new Result(beforeCommit.getAsBoolean(), null);
        boolean[] committed = {false};
        try (Transaction transaction = Transaction.openOuter()) {
            transaction.addCloseCallback((closed, result) -> committed[0] = result.wasCommitted());
            for (ItemStack stack : pay) {
                long amount = (long) stack.getCount() * units;
                if (!extractMatching(input, stack, amount, transaction)) return new Result(false, null);
            }
            for (ItemStack stack : reward) {
                long amount = (long) stack.getCount() * units;
                if (output.insert(normalizedVariant(stack), amount, transaction) != amount) return new Result(false, null);
            }
            if (!beforeCommit.getAsBoolean()) return new Result(false, null);
            transaction.commit();
            return new Result(committed[0], null);
        } catch (RuntimeException failure) {
            // Fabric marks the item result COMMITTED before invoking close observers.
            // Refunding an already committed result would duplicate the delivered items.
            return new Result(committed[0], failure.getClass().getSimpleName());
        }
    }
}

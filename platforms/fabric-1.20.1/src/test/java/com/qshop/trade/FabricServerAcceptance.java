package com.qshop.trade;

import com.qshop.api.DynamicPricingMath;
import com.qshop.config.QShopCommonConfig;
import com.qshop.data.PurchaseCounts;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopTab;
import com.qshop.trade.core.TradeCurrencyMath;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/** Mapped Java 17 check, exercising Fabric Transfer transactions with a conforming in-memory storage. */
public final class FabricServerAcceptance {
    private static int checks;

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        config();
        requirementsAndLimits();
        nativeStorage();
        System.out.println("Fabric server acceptance passed: " + checks + " checks");
    }

    private static void config() throws Exception {
        Path root = Files.createTempDirectory(Files.createDirectories(Path.of("build", "fabric-server-acceptance")), "config-");
        Path fabricConfig = root.resolve("qshop-fabric.json");
        Path oldForge = root.resolve("qshop-common.toml");
        try {
            Files.writeString(oldForge, "[server]\nopaque-forge-sentinel = true\n");
            QShopCommonConfig.load(root);
            check(Files.exists(fabricConfig), "instance defaults written");
            check(!QShopCommonConfig.allowOverflowPurchases() && !QShopCommonConfig.enableDecimalCurrency(),
                    "server permissions and currency precision safe defaults");
            check(QShopCommonConfig.limitResetWorldTime() == 18000 && QShopCommonConfig.showTradeMessages(),
                    "clock and message defaults");
            QShopCommonConfig.setSearchActive(true);
            QShopCommonConfig.load(root);
            check(QShopCommonConfig.searchActive(), "client preference native restart");
            check(Files.readString(oldForge).contains("opaque-forge-sentinel"), "no legacy TOML mutation");
            Files.writeString(fabricConfig, """
                    {"server":{"limitReset":{"worldTime":23999},"currency":{"enableDecimalCurrency":true},
                    "death":{"defaultCurrencyRetention":0.1,"currencyRetention":["coins=0.5","tokens:0.25"]}},
                    "client":{"guiScale":1.4},"customFutureKey":{"preserve":true}}
                    """);
            QShopCommonConfig.load(root);
            check(QShopCommonConfig.limitResetWorldTime() == 23999 && QShopCommonConfig.enableDecimalCurrency(),
                    "server overrides");
            check(QShopCommonConfig.currencyRetention("coins") == 0.5
                    && QShopCommonConfig.currencyRetention("tokens") == 0.25
                    && QShopCommonConfig.currencyRetention("other") == 0.1, "death rules");
            QShopCommonConfig.setGuiScale(1.8);
            check(Files.readString(fabricConfig).contains("customFutureKey"), "preserve unknown JSON keys");
            String bad = "{broken:";
            Files.writeString(fabricConfig, bad);
            QShopCommonConfig.load(root);
            check(!QShopCommonConfig.enableDecimalCurrency() && QShopCommonConfig.limitResetWorldTime() == 18000,
                    "malformed config falls back safely");
            QShopCommonConfig.setSearchActive(true);
            check(bad.equals(Files.readString(fabricConfig)), "malformed file remains untouched");
        } finally {
            if (Files.exists(fabricConfig)) Files.delete(fabricConfig);
            Files.deleteIfExists(oldForge);
            Files.delete(root);
        }
    }

    private static void requirementsAndLimits() {
        ShopEntry entry = new ShopEntry();
        ShopTab tab = new ShopTab();
        check(RequirementCheck.satisfied(null, entry) && RequirementCheck.satisfied(null, tab),
                "unrestricted entry and tab still available");
        entry.requiredQuests.add("must_finish");
        tab.requiredStages.add("unverified_stage");
        check(!RequirementCheck.satisfied(null, entry) && !RequirementCheck.satisfied(null, tab),
                "unavailable providers never authorize an authored requirement");
        check(RequirementCheck.missing(null, entry).equals(List.of("quest:must_finish"))
                && RequirementCheck.missing(null, tab).equals(List.of("stage:unverified_stage")), "diagnostics identify both gates");
        check(RequirementCheck.missing(null, List.of(""), List.of()).equals(List.of("quest:?")),
                "invalid authored requirement denied, not silently dropped");
        PurchaseCounts initial = new PurchaseCounts();
        initial.addCount("shop|oak", 2, "d-4");
        initial.addCount("shop|birch", 1, "d-4");
        PurchaseCounts reopened = new PurchaseCounts();
        reopened.deserialize(initial.serialize());
        check(reopened.getCount("shop|oak", "d-4") == 2 && reopened.getCount("shop|birch", "d-4") == 1,
                "native limit persistence counts completed exchanges, not item quantities");
        check(reopened.getCount("shop|oak", "d-5") == 0 && reopened.getCount("shop|birch", "d-4") == 1,
                "limit roll-over is entry-specific");
        DynamicPricing d = new DynamicPricing();
        d.enabled = true;
        d.mode = DynamicPricing.CurveMode.RANDOM;
        d.randomV2 = true;
        d.stepPercent = 0;
        d.randomVolumeImpactPercent = 10;
        check(DynamicPricingMath.volumePerUnit(d, 8) == 1, "one bundle of eight items is one market unit");
        check(TradeCurrencyMath.total(100, 0, d, true, -1, 0, 1, 1, .8442748367682174) == 85,
                "integer market prices still round up");
        check(TradeCurrencyMath.total(.335, 2, d, false, 1, 0, 3, 1, 1) == 1.01,
                "fixed currency leg preserves configured decimal precision");
    }

    private static void nativeStorage() {
        Slot input = new Slot(64, false);
        ItemStack oak = new ItemStack(Items.OAK_LOG, 8);
        ItemVariant emptyTaggedOak = ItemVariant.of(Items.OAK_LOG, new CompoundTag());
        seed(input, emptyTaggedOak, 24);
        ItemStack diamond = tagged(Items.DIAMOND, 4);
        ItemStack emerald = tagged(Items.EMERALD, 1);
        check(FabricTradeStorage.count(input, oak) == 24, "empty and missing NBT match in extracted input");
        check(FabricTradeStorage.count(input, tagged(Items.OAK_LOG, 1)) == 0, "real NBT remains distinct");
        Slot output = new Slot(8, false);
        check(FabricTradeStorage.maxCapacityUnits(output, List.of(diamond), Integer.MAX_VALUE) == 2,
                "binary search handles integer max request and actual capacity");
        check(output.amount == 0, "simulations never publish inventory output");
        check(FabricTradeStorage.maxCapacityUnits(output, List.of(diamond, emerald), 1) == 0,
                "simulated outputs compete for one actual storage slot");
        var refused = FabricTradeStorage.transfer(input, output, List.of(oak), List.of(diamond, emerald), 1);
        check(!refused.transferred() && output.amount == 0 && input.amount == 24,
                "native rollback restores both staged output and extracted input");
        var committed = FabricTradeStorage.transfer(input, output, List.of(oak), List.of(diamond), 2);
        check(committed.transferred() && committed.callbackFailure() == null
                && input.amount == 8 && output.amount == 8, "native Fabric item commit applies all legs once");
        Slot failingObserver = new Slot(8, true);
        var notified = FabricTradeStorage.transfer(input, failingObserver, List.of(oak), List.of(diamond), 1);
        check(notified.transferred() && notified.callbackFailure() != null
                && input.amount == 0 && failingObserver.amount == 4,
                "observer after committed storage cannot trigger a duplicate refund");
        Slot oversized = new Slot(Long.MAX_VALUE, false);
        seed(oversized, emptyTaggedOak, Long.MAX_VALUE);
        check(FabricTradeStorage.count(oversized, oak) == Integer.MAX_VALUE, "amount capacity never overflows int");
    }

    private static ItemStack tagged(Item item, int count) {
        ItemStack stack = new ItemStack(item, count);
        stack.getOrCreateTag().putString("qshop_fixture", "tagged");
        return stack;
    }

    private static void seed(Slot slot, ItemVariant variant, long amount) {
        try (Transaction transaction = Transaction.openOuter()) {
            check(slot.insert(variant, amount, transaction) == amount, "fixture native slot seed");
            transaction.commit();
        }
    }

    private record Snapshot(ItemVariant variant, long amount) {}

    private static final class Slot extends SnapshotParticipant<Snapshot>
            implements Storage<ItemVariant>, StorageView<ItemVariant> {
        private final long capacity;
        private final boolean throwsOnCommit;
        private ItemVariant variant;
        private long amount;

        Slot(long capacity, boolean throwsOnCommit) {
            this.capacity = capacity;
            this.throwsOnCommit = throwsOnCommit;
        }

        @Override
        public long insert(ItemVariant resource, long max, TransactionContext transaction) {
            if (amount != 0 && !resource.equals(variant)) return 0;
            long inserted = Math.min(max, capacity - amount);
            if (inserted == 0) return 0;
            updateSnapshots(transaction);
            amount += inserted;
            variant = resource;
            if (throwsOnCommit) transaction.addOuterCloseCallback(result -> {
                if (result.wasCommitted()) throw new IllegalStateException("test observer");
            });
            return inserted;
        }

        @Override
        public long extract(ItemVariant resource, long max, TransactionContext transaction) {
            if (!resource.equals(variant)) return 0;
            long extracted = Math.min(max, amount);
            if (extracted == 0) return 0;
            updateSnapshots(transaction);
            amount -= extracted;
            if (amount == 0) variant = null;
            return extracted;
        }

        @Override public Iterator<StorageView<ItemVariant>> iterator() {
            return amount == 0 ? Collections.emptyIterator() : List.<StorageView<ItemVariant>>of(this).iterator();
        }
        @Override public boolean isResourceBlank() { return amount == 0; }
        @Override public ItemVariant getResource() { return variant; }
        @Override public long getAmount() { return amount; }
        @Override public long getCapacity() { return capacity; }
        @Override protected Snapshot createSnapshot() { return new Snapshot(variant, amount); }
        @Override protected void readSnapshot(Snapshot old) {
            variant = old.variant();
            amount = old.amount();
        }
    }
}

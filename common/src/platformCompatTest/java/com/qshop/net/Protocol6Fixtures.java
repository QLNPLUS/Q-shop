package com.qshop.net;

import com.qshop.currency.Currency;
import com.qshop.network.ShopViewModel;
import com.qshop.network.TradeRequest;
import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.EntryLayoutMode;
import com.qshop.shop.ShopCommand;
import com.qshop.shop.ShopEntryType;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Runs current packet implementations against independently frozen protocol-6 wire bodies. */
public final class Protocol6Fixtures {
    private static final String UUID = "00000000-0000-4000-8000-000000000204";
    private static final String BASELINE = "9c767dae57212f36902eb6e37f822fd97463231a";
    private static final HexFormat HEX = HexFormat.of();
    private static int checks;

    public static void main(String[] args) throws IOException {
        if (args.length != 2 && args.length != 3) throw new IllegalArgumentException("target fixturePath [capture]");
        boolean capture = args.length == 3 && args[2].equals("capture");
        if (args.length == 3 && !capture) throw new IllegalArgumentException("unexpected argument");
        Protocol6Target.bootstrap();
        Path path = Path.of(args[1]);
        boolean linked = linkedWire();
        if (linked) path = path.getParent().resolveSibling("protocol7").resolve(path.getFileName());
        var fixtures = new LinkedHashMap<String, byte[]>();
        byte[] trade = encodeTrade(new TradePacket("fixture", 2, 3, 1, UUID));
        check(Arrays.equals(trade, HEX.parseHex("076669787475726500000002000000030000000124"
                + HEX.formatHex(UUID.getBytes(java.nio.charset.StandardCharsets.US_ASCII))
                + (linked ? "ffffffffffffffff0000000000000000" : ""))), "independent TradePacket body");
        fixtures.put("trade", trade);
        if (linked) {
            byte[] grouped = encodeTrade(linkedTrade());
            check(HEX.formatHex(grouped).endsWith("000000000000007b0000000000005909"), "independent linked token and nonce");
            fixtures.put("linked-trade", grouped);
        }
        fixtures.put("raw-trade", encodeTrade(new TradePacket("店", -1, 5, 0, "")));
        fixtures.put("open", Protocol6Target.encodeOpen(open(true)));
        fixtures.put("open-default", Protocol6Target.encodeOpen(open(false)));
        fixtures.put("edit", Protocol6Target.encodeEdit(edit(true)));
        fixtures.put("edit-default", Protocol6Target.encodeEdit(edit(false)));
        String header = (linked ? "# QShop linked market body with quote token and nonce" : "# QShop protocol-6 baseline " + BASELINE) + " target=" + args[0];
        if (capture) {
            fixtures.forEach(Protocol6Fixtures::checkRoundTrip);
            var lines = new java.util.ArrayList<String>();
            lines.add(header);
            fixtures.forEach((key, value) -> lines.add(key + "=" + HEX.formatHex(value)));
            Files.createDirectories(path.getParent());
            Files.write(path, lines, java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE);
            System.out.println("QSHOP_PROTOCOL6 BASELINE_CAPTURE target=" + args[0]);
        } else {
            List<String> lines = Files.readAllLines(path);
            check(lines.size() == fixtures.size() + 1 && lines.get(0).equals(header), "golden fixture identity");
            var expectedKeys = fixtures.keySet().iterator();
            for (int i = 1; i < lines.size(); i++) {
                String[] pair = lines.get(i).split("=", 2);
                check(pair.length == 2 && pair[0].equals(expectedKeys.next())
                                && Arrays.equals(fixtures.get(pair[0]), HEX.parseHex(pair[1])),
                        "frozen encoding " + pair[0]);
                checkRoundTrip(pair[0], HEX.parseHex(pair[1]));
            }
        }
        byte[] truncated = Arrays.copyOf(trade, trade.length - 1);
        try {
            decodeTrade(truncated);
            throw new AssertionError("truncated TradePacket unexpectedly decoded");
        } catch (RuntimeException expected) {
            checks++;
        }
        if (!capture) {
            checkPresentation();
            System.out.println((linked ? "QSHOP_LINKED_WIRE" : "QSHOP_PROTOCOL6") + " PASS target=" + args[0] + " checks=" + checks);
        }
    }

    private static boolean linkedWire() {
        try {
            TradePacket.class.getDeclaredField("marketToken");
            return true;
        } catch (NoSuchFieldException oldAdapter) {
            return false;
        }
    }

    private static TradePacket linkedTrade() {
        try {
            var type = com.qshop.network.TradeRequest.class;
            return TradePacket.class.getConstructor(type, long.class, long.class).newInstance(
                    new com.qshop.network.TradeRequest("fixture",2,3,1,UUID),123L,22793L);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static void setLinkedQuote(ClientShopEntry entry, DynamicPricing policy) {
        try {
            ClientShopEntry.class.getField("marketQuotePricing").set(entry,policy);
            ClientShopEntry.class.getField("marketQuoteToken").setLong(entry,123L);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static void verifyLinkedQuote(ClientShopEntry entry) {
        try {
            var group = (DynamicPricing)ClientShopEntry.class.getField("marketQuotePricing").get(entry);
            check(group != null && group.stepVolume == 64 && group.randomVolumeImpactPercent == 1
                    && group.marketUnitsPerTrade == 64 && group.minMultiplier == .9 && group.maxMultiplier == 1.1
                    && ClientShopEntry.class.getField("marketQuoteToken").getLong(entry) == 123L,
                    "v7 authoritative market quote and stamp survive the wire");
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static void checkPresentation() {
        OpenShopPacket packet = open(true);
        var snapshot = packet.snapshot();
        var view = new ShopViewModel(snapshot);
        var tab = snapshot.tabs().get(0);
        var offer = tab.entries().get(0);
        check(view.sameShop("fixture") && !view.sameShop("other") && view.editingAllowed(), "shop and edit view");
        check(view.initialServerTab(tab.uuid()) == 2 && view.initialServerTab("unavailable") == 2
                && new ShopViewModel(open(false).snapshot()).initialServerTab(null) == 0, "stable tab selection");
        check(!view.tabRequirementsVisible(false, false, false)
                && view.tabRequirementsVisible(true, false, false)
                && view.tabRequirementsVisible(false, false, true), "edit tab visibility");
        check(offer.uuid().equals(UUID) && offer.serverIndex() == 3 && offer.payItemCount() == 1
                && offer.rewardCurrencies().size() == 2 && offer.price().ready()
                && !tab.entries().get(1).price().ready(), "snapshot entry identities and quote readiness");
        packet.balances.put("coins", 0d);
        packet.tabs.get(0).entries.get(0).dynamicPriceHistory.clear();
        packet.tabs.clear();
        check(snapshot.balances().get("coins") == 1100d && snapshot.tabs().size() == 1
                && offer.price().history().size() == 28, "immutable projection of current payload");

        DynamicPricing curve = pricing();
        check(ShopViewModel.limitCap(90, 7, 30, 4) == 26
                && ShopViewModel.limitCap(-1, 0, 30, 30) == 0, "whole recipe limit preview");
        check(ShopViewModel.trend(curve, -1, 0, .9375d) == -1, "price trend preview");
        check(ShopViewModel.amount(100d, 0, 1, true, curve, -1, 0, .9375d) == 94d
                && ShopViewModel.amount(5d, 0, 2, false, curve, -1, 0, .9375d) == 10d,
                "quote and non-quote previews");
        check(ShopViewModel.affordableUnits(9d, 5d, 0, 10, false, curve, 0, 0, 1d) == 1,
                "wallet affordability clamps whole units");
        var request = new TradeRequest("fixture", 2, 3, 0, UUID);
        check(request.units() == 0 && request.hasTab(3) && request.hasEntryIndex(4)
                && request.matchesEntry(UUID) && !request.matchesEntry("stale") && !request.hasTab(2)
                && !new TradeRequest("fixture", 2, 3, 1, "").hasTab(3), "raw request and stale guard");
    }

    private static void checkRoundTrip(String key, byte[] golden) {
        byte[] encoded;
        switch (key) {
            case "trade", "raw-trade", "linked-trade" -> encoded = encodeTrade(decodeTrade(golden));
            case "open", "open-default" -> {
                OpenShopPacket packet = Protocol6Target.decodeOpen(golden);
                if (key.equals("open")) {
                    ClientTab tab = packet.tabs.get(0);
                    ClientShopEntry item = tab.entries.get(0), pending = tab.entries.get(1);
                    check(packet.refresh && packet.editing && packet.dataVersion == 710 && packet.activeTab == 0
                            && packet.entries == tab.entries && tab.serverIndex == 2 && item.serverIndex == 3
                            && item.uuid.equals(UUID) && !tab.requirementsMet && !pending.dynamicQuoteReady,
                            "open metadata/index/UUID/readiness");
                    check(item.dynamicPriceHistory.size() == 24 && item.dynamicPriceHistory.get(0) == 104 / 128d
                            && item.dynamicPriceHistory.get(23) == 127 / 128d && item.dynamicQuoteReady
                            && item.dynamicVolume == 3_000_000_123L && item.dynamicMarketMultiplier == .9375,
                            "open bounded ordered price history and volume");
                    check(item.dynamicPricing.randomV2 && item.dynamicPricing.quoteSide.equals("REWARD")
                            && item.dynamicPricing.quoteCurrency.equals("coins")
                            && item.dynamicPricing.referenceUnits == 65_537L
                            && item.dynamicPricing.randomInterval == DynamicPricing.RandomInterval.REAL_10M
                            && item.payItems.get(0).getCount() == 8 && item.rewardCurrencies.size() == 2,
                            "open V2 quote leg/config and item quantities");
                    if (linkedWire()) {
                        check(item.dynamicPricing.marketId.equals("example:fixture")
                                && item.dynamicPricing.marketUnitsPerTrade == 64, "v7 edit metadata survives");
                        verifyLinkedQuote(item);
                    }
                } else {
                    check(!packet.refresh && packet.tabs.isEmpty() && packet.entries.isEmpty(), "empty open defaults");
                }
                encoded = Protocol6Target.encodeOpen(packet);
            }
            case "edit", "edit-default" -> {
                EditShopPacket packet = Protocol6Target.decodeEdit(golden);
                if (key.equals("edit")) {
                    check(packet.entryIndex == -1 && packet.tabIndex == 2 && packet.preferCommand && packet.dynamicPricing.randomV2
                            && packet.dynamicPricing.quoteSide.equals("REWARD") && packet.commands.get(0).op
                            && packet.dynamicPricing.maxPeriods == 5 && packet.dynamicPricing.idleGrace == 3
                            && packet.rewardItems.get(0).getCount() == 4,
                            "edit V2 config/commands/item metadata");
                } else {
                    check(!packet.dynamicPricing.enabled && !packet.preferCommand && packet.payItems.isEmpty(),
                            "disabled edit defaults");
                }
                encoded = Protocol6Target.encodeEdit(packet);
            }
            default -> throw new AssertionError("unexpected golden fixture " + key);
        }
        check(Arrays.equals(golden, encoded), "baseline decode and canonical re-encode " + key);
    }

    private static OpenShopPacket open(boolean rich) {
        if (!rich) return new OpenShopPacket("fixture", "", "", ItemStack.EMPTY, List.of(), Map.of(), List.of(), false);
        ClientTab tab = new ClientTab();
        tab.serverIndex = 2;
        tab.requirementsMet = false;
        tab.showWhenRequirementsNotMet = true;
        tab.hideWhenEmpty = false;
        tab.name = "Market";
        tab.description = "fixture tab";
        tab.uuid = "00000000-0000-4000-8000-000000000103";
        tab.icon = new ItemStack(Items.EMERALD);
        tab.requiredQuests.add("quest-fixture");
        tab.requiredStages.add("stage-fixture");
        tab.requiredStageDescriptions.add("fixture text");
        for (boolean ready : new boolean[]{true, false}) {
            ClientShopEntry entry = new ClientShopEntry();
            entry.serverIndex = ready ? 3 : 6;
            entry.uuid = ready ? UUID : "00000000-0000-4000-8000-000000000207";
            entry.requirementsMet = ready;
            entry.type = ShopEntryType.BARTER;
            entry.displayName = "木材";
            entry.description = "mixed fixture";
            entry.displayItem = new ItemStack(Items.OAK_LOG);
            entry.payItems.add(new ItemStack(Items.OAK_LOG, 8));
            entry.payCurrencies.add(new CurrencyAmount("points", 3));
            entry.rewardItems.add(new ItemStack(Items.APPLE, 4));
            entry.rewardCurrencies.addAll(List.of(new CurrencyAmount("coins", 100), new CurrencyAmount("tokens", 5)));
            entry.layoutMode = EntryLayoutMode.DOUBLE;
            entry.globalLimit = 90;
            entry.playerLimit = 30;
            entry.usedGlobal = 7;
            entry.usedPlayer = 4;
            entry.showWhenRequirementsNotMet = true;
            entry.dynamicPricing = pricing();
            entry.dynamicQuoteReady = ready;
            if (ready && linkedWire()) {
                entry.dynamicPricing.marketId = "example:fixture";
                entry.dynamicPricing.marketUnitsPerTrade = 64;
                var group = new DynamicPricing();
                group.minMultiplier = .9;
                group.maxMultiplier = 1.1;
                group.stepVolume = 64;
                group.randomVolumeImpactPercent = 1;
                group.randomInterval = DynamicPricing.RandomInterval.REAL_1H;
                setLinkedQuote(entry, entry.dynamicPricing.forMarketQuote(group));
            }
            entry.dynamicVolume = 3_000_000_123L;
            entry.dynamicMarketMultiplier = .9375;
            if (ready) for (int i = 0; i < 28; i++) entry.dynamicPriceHistory.add((100 + i) / 128d);
            tab.entries.add(entry);
        }
        return new OpenShopPacket("fixture", "Market", "coins", new ItemStack(Items.OAK_LOG), List.of(tab),
                Map.of("coins", 1100d), List.of(new Currency("coins", "Coins", "fixture.coins",
                0x123456, "C", Currency.SymbolPosition.PREFIX, true, 0)), true, 710, true);
    }

    private static EditShopPacket edit(boolean rich) {
        if (!rich) return new EditShopPacket();
        OpenShopPacket p = open(true);
        ClientShopEntry entry = p.tabs.get(0).entries.get(0);
        EditShopPacket packet = new EditShopPacket();
        packet.shopId = "fixture";
        packet.tabIndex = 2;
        packet.entryIndex = -1;
        packet.displayName = entry.displayName;
        packet.description = entry.description;
        packet.displayItem = entry.displayItem;
        packet.payItems.addAll(entry.payItems);
        packet.payCurrencies.addAll(entry.payCurrencies);
        packet.rewardItems.addAll(entry.rewardItems);
        packet.rewardCurrencies.addAll(entry.rewardCurrencies);
        packet.commands.add(new ShopCommand("say example", true, false));
        packet.requiredStages.add("fixture");
        packet.requiredStageDescriptions.add("stage description");
        packet.layoutMode = EntryLayoutMode.DOUBLE;
        packet.globalLimit = 90;
        packet.playerLimit = 30;
        packet.showWhenRequirementsNotMet = true;
        packet.preferCommand = true;
        packet.dynamicPricing = pricing();
        return packet;
    }

    private static DynamicPricing pricing() {
        DynamicPricing p = new DynamicPricing();
        p.enabled = true;
        p.mode = DynamicPricing.CurveMode.RANDOM;
        p.scope = DynamicPricing.Scope.PLAYER;
        p.direction = DynamicPricing.Direction.DECREASE;
        p.randomInterval = DynamicPricing.RandomInterval.REAL_10M;
        p.randomVolumeImpactPercent = 2.5;
        p.quoteSide = "REWARD";
        p.quoteCurrency = "coins";
        p.randomV2 = true;
        p.referenceUnits = 65_537L;
        p.maxPeriods = 5;
        p.idleGrace = 3;
        p.sanitize();
        return p;
    }

    private static byte[] encodeTrade(TradePacket packet) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try { TradePacket.encode(packet, buf); return bytes(buf); } finally { buf.release(); }
    }

    private static TradePacket decodeTrade(byte[] raw) {
        var buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(raw));
        try { TradePacket packet = TradePacket.decode(buf); consumed(buf); return packet; } finally { buf.release(); }
    }

    static byte[] bytes(FriendlyByteBuf buf) {
        byte[] data = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), data);
        return data;
    }

    static void consumed(FriendlyByteBuf buf) {
        check(buf.readableBytes() == 0, "packet body fully consumed");
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }
}

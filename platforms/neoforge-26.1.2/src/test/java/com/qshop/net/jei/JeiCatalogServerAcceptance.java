package com.qshop.net.jei;

import com.qshop.net.ClientShopEntry;
import com.qshop.net.ClientTab;
import com.qshop.net.OpenShopPacket;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopEntryType;
import com.qshop.shop.ShopTab;
import com.qshop.shop.ShopJson;
import com.qshop.shop.JeiJsonChecks;
import com.google.gson.JsonObject;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.registries.BaseMappedRegistry;
import net.neoforged.neoforge.network.negotiation.NegotiableNetworkComponent;
import net.neoforged.neoforge.network.negotiation.NetworkComponentNegotiator;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Local synthetic checks for projection privacy, optional snapshots and stale-safe focus envelopes. */
public final class JeiCatalogServerAcceptance {
    private static final UUID TAB = UUID.fromString("11111111-0000-4000-8000-000000000001");
    private static final UUID ENTRY = UUID.fromString("22222222-0000-4000-8000-000000000002");
    private static final StableEntryRef REF = new StableEntryRef("fixture_market", TAB, ENTRY);
    private static int checks;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    private static void rejected(Runnable task, String label) {
        try {
            task.run();
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError(label);
    }

    public static void main(String[] args) {
        bootstrap();
        compatibility();
        JeiJsonChecks.run();
        publicDescriptionJson();
        Shop shop = new Shop();
        shop.id = REF.shopId();
        shop.displayName = "Fixture";
        shop.jeiDescription = " \u00a7a商店\u00a0简介 ";
        ShopTab tab = new ShopTab();
        tab.uuid = TAB.toString();
        tab.name = "Public tab";
        tab.description = "子店\n\u3000说明\u202e";
        ShopEntry entry = new ShopEntry();
        entry.uuid = ENTRY.toString();
        entry.type = ShopEntryType.BUY;
        entry.price = 100;
        entry.currencyId = "coins";
        entry.item = new ItemStack(Items.OAK_LOG, 8);
        CompoundTag privateData = new CompoundTag();
        privateData.putString("qshop_synthetic_private_item_field", "do_not_transmit_fixture");
        entry.item.set(DataComponents.CUSTOM_DATA, CustomData.of(privateData));
        entry.requiredStages.add("qshop_synthetic_private_stage");
        entry.requiredStageDescriptions.add("qshop_synthetic_private_stage_explanation");
        entry.description = "\u2066交易\t\u00a7r说明\n  附注";
        check(JeiCatalogService.safeLabel("a\nb\u0000").equals("a b"), "format/control sanitization");
        check(JeiCatalogService.safeLabel("x".repeat(200)).length() == JeiCatalogSnapshot.MAX_LABEL,
                "label bounded before encoding");
        var projected = JeiCatalogService.projectRow(REF, shop, tab, entry, true, JeiCatalogProtocol.V2);
        check(projected != null && projected.ref().equals(REF) && projected.canOpen(), "stable genuine projection");
        check(projected.quoteReady() && projected.payCurrencies().equals(
                List.of(new JeiCatalogSnapshot.CurrencyLeg("coins", 100))), "fixed quote exact and ordered");
        check(projected.payItems().isEmpty() && projected.rewardItems().size() == 1
                && projected.rewardItems().get(0).count() == 8, "all actual item legs and count");
        check(projected.entryName().equals("minecraft:oak_log")
                && !projected.rewardItems().get(0).variantExact()
                && projected.rewardItems().get(0).stack().getComponentsPatch().isEmpty(), "never expose original stack metadata");

        check(projected.shopDescription().equals("商店 简介")
                && projected.tabDescription().equals("子店 说明")
                && projected.entryDescription().equals("交易 说明 附注"),
                "public shop, subshop and offer text is plain and Unicode safe");
        String rocket = new String(Character.toChars(0x1f680));
        String boundary = "长".repeat(382) + rocket;
        check(JeiCatalogService.safeDescription(boundary + "其余").equals(boundary),
                "384 UTF-16 cap preserves a fitting supplementary Unicode pair");
        check(JeiCatalogService.safeDescription("长".repeat(383) + rocket).equals("长".repeat(383)),
                "truncation never cuts a surrogate pair");
        check(JeiCatalogService.safeDescription("a" + (char) 0xd800 + "b").equals("ab"),
                "invalid unpaired surrogate never leaves the catalog");
        check(JeiCatalogService.safeDescription(" \r\n\u202a\u00a7a").isEmpty(),
                "formatting-only descriptions are absent");
        var snapshot = new JeiCatalogSnapshot(9, true, List.of(projected));
        var legacy = JeiCatalogService.projectRow(REF, shop, tab, entry, true, JeiCatalogProtocol.V1);
        check(legacy != null && legacy.shopDescription().isEmpty() && legacy.tabDescription().isEmpty()
                && legacy.entryDescription().isEmpty(), "v1 projection omits public descriptions too");
        FriendlyByteBuf oldWire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            JeiCatalogCodec.writeSnapshot(snapshot, oldWire, JeiCatalogProtocol.V1);
            check(ByteBufUtil.hexDump(oldWire).equals("000000000000000901010e666978747572655f6d61726b6574111111110000400080000000000000012222222200004000800000000000000207466978747572650a5075626c696320746162116d696e6563726166743a6f616b5f6c6f670001116d696e6563726166743a6f616b5f6c6f6708000105636f696e734059000000000000000101"),
                    "new server v1 response is byte-exact to the frozen legacy fixture even with richly described input");
            check(new JeiCatalogSnapshot(9, true, List.of(legacy)).equals(
                    JeiCatalogCodec.readSnapshot(oldWire, JeiCatalogProtocol.V1)),
                    "new client reads the old v1 body with empty description fields");
        } finally {
            oldWire.release();
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            JeiCatalogCodec.writeSnapshot(snapshot, buf, JeiCatalogProtocol.V2);
            check(buf.readableBytes() <= 32 + JeiCatalogService.estimatedBytes(projected, JeiCatalogProtocol.V2), "measured UTF-8 budget conservative");
            String wire = buf.toString(StandardCharsets.ISO_8859_1);
            check(!wire.contains("qshop_synthetic_private") && !wire.contains("do_not_transmit_fixture"),
                    "snapshot wire has neither tag nor requirement metadata");
            check(snapshot.equals(JeiCatalogCodec.readSnapshot(buf, JeiCatalogProtocol.V2)), "optional catalog round trip");
        } finally {
            buf.release();
        }

        shop.jeiDescription = boundary;
        tab.description = boundary;
        entry.description = boundary;
        var maxText = JeiCatalogService.projectRow(REF, shop, tab, entry, true, JeiCatalogProtocol.V2);
        FriendlyByteBuf unicodeWire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var unicodeSnapshot = new JeiCatalogSnapshot(10, true, List.of(maxText));
            JeiCatalogCodec.writeSnapshot(unicodeSnapshot, unicodeWire, JeiCatalogProtocol.V2);
            check(unicodeWire.readableBytes() <= 32 + JeiCatalogService.estimatedBytes(maxText, JeiCatalogProtocol.V2),
                    "all three max-length CJK and emoji descriptions are charged to the byte budget");
            check(unicodeSnapshot.equals(JeiCatalogCodec.readSnapshot(unicodeWire, JeiCatalogProtocol.V2)),
                    "full valid Unicode survives the v2 codec");
        } finally {
            unicodeWire.release();
        }
        entry.dynamicPricing = new DynamicPricing();
        entry.dynamicPricing.enabled = true;
        entry.dynamicPricing.stepPercent = 10;
        entry.dynamicPricing.stepVolume = 5;
        var dynamic = JeiCatalogService.projectRow(REF, shop, tab, entry, false, JeiCatalogProtocol.V2);
        check(dynamic != null && !dynamic.quoteReady() && !dynamic.canOpen()
                        && dynamic.payCurrencies().get(0).amount() == 100,
                "dynamic rows are reference-only, with no live market/ledger lookup");
        entry.type = ShopEntryType.COMMAND;
        check(JeiCatalogService.projectRow(REF, shop, tab, entry, false, JeiCatalogProtocol.V2) == null, "never project command rows");
        entry.type = ShopEntryType.BUY;

        rejected(() -> new StableEntryRef("bad|id", TAB, ENTRY), "ambiguous shop key");
        rejected(() -> new JeiCatalogSnapshot(1, false, List.of(projected)), "disabled response must not contain rows");
        rejected(() -> new JeiCatalogSnapshot(2, true,
                Collections.nCopies(JeiCatalogSnapshot.MAX_ROWS + 1, projected)), "row maximum");
        rejected(() -> new JeiCatalogSnapshot.ItemAmount(Identifier.fromNamespaceAndPath("minecraft", "stone"), 0, true),
                "empty item line cannot be represented");

        ClientTab realTab = new ClientTab();
        realTab.uuid = TAB.toString();
        realTab.serverIndex = 3;
        ClientShopEntry realEntry = ClientShopEntry.from(entry, 7, true, 0, 0);
        realEntry.uuid = ENTRY.toString();
        realTab.entries.add(realEntry);
        OpenShopPacket ordinary = new OpenShopPacket(REF.shopId(), shop.displayName, "coins",
                ItemStack.EMPTY, List.of(realTab), java.util.Map.of("coins", 70.0), List.of(), false, 2, false);
        RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        OpenShopPacket reconstructed = JeiCatalogCodec.decodeOpen(JeiCatalogCodec.encodeOpen(ordinary, registries), registries);
        var response = new JeiOpenFocus(44, REF, reconstructed);
        check(response.requestId() == 44 && response.shop().tabs.get(0).serverIndex == 3
                && response.shop().tabs.get(0).entries.get(0).serverIndex == 7,
                "correlated optional response carries ordinary true native slot indexes");
        reconstructed.editing = true;
        rejected(() -> new JeiOpenFocus(44, REF, reconstructed), "focus cannot enable editing");
        reconstructed.editing = false;
        reconstructed.tabs.get(0).entries.get(0).uuid = UUID.randomUUID().toString();
        rejected(() -> new JeiOpenFocus(44, REF, reconstructed), "focus cannot substitute another stable row");

        JeiCatalogNetwork.Ingress ingress = new JeiCatalogNetwork.Ingress();
        check(ingress.permit(false, -100), "first catalog allowed even at negative monotonic tick");
        check(!ingress.permit(false, -99) && ingress.permit(true, -99), "catalog and click use separate buckets");
        check(!ingress.permit(true, 2) && ingress.permit(true, 750_000_000L), "click floor");
        check(ingress.permit(false, 4_000_000_000L), "catalog cool-down refresh");

        System.out.println("JEI catalog server acceptance passed: " + checks + " checks");
    }

    private static void bootstrap() {
        // JavaExec has no live mod classloader. Bind the same minimal FML/vanilla test
        // context as QShop's native protocol acceptance, without launching a world.
        try {
            var ctor = FMLLoader.class.getDeclaredConstructor(ClassLoader.class, String[].class, Dist.class,
                    boolean.class, java.nio.file.Path.class);
            if (!ctor.trySetAccessible()) throw new AssertionError("FML fixture constructor inaccessible");
            var loader = ctor.newInstance(Thread.currentThread().getContextClassLoader(), new String[0],
                    Dist.DEDICATED_SERVER, false, java.nio.file.Path.of("").toAbsolutePath());
            var modList = FMLLoader.class.getDeclaredField("loadingModList");
            if (!modList.trySetAccessible()) throw new AssertionError("FML fixture mod list inaccessible");
            modList.set(loader, LoadingModList.of(List.of(), List.of(), List.of(),
                    List.of(), List.of(), java.util.Map.of()));
            // The native negotiator uses the loaded-mod collection for tooltip labels.
            ModList loadedMods = ModList.of(List.of(), List.of());
            var setLoadedMods = ModList.class.getDeclaredMethod("setLoadedMods", List.class);
            if (!setLoadedMods.trySetAccessible()) throw new AssertionError("FML fixture indexed mods inaccessible");
            setLoadedMods.invoke(loadedMods, List.of());
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            Items.OAK_LOG.builtInRegistryHolder().bindComponents(DataComponents.COMMON_ITEM_COMPONENTS);
            var sync = BaseMappedRegistry.class.getDeclaredMethod("setSync", boolean.class);
            if (!sync.trySetAccessible()) throw new AssertionError("NeoForge fixture registry inaccessible");
            sync.invoke(BuiltInRegistries.ITEM, true);
            sync.invoke(BuiltInRegistries.DATA_COMPONENT_TYPE, true);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot initialize the NeoForge native JEI codec fixture", failure);
        }
    }

    private static void compatibility() {
        var v1 = JeiCatalogProtocol.V1;
        var v2 = JeiCatalogProtocol.V2;
        var old = endpoints(v1);
        var up = java.util.stream.Stream.concat(old.stream(), endpoints(v2).stream()).toList();
        check(v1.path.equals("jei_catalog") && v1.wireVersion.equals("1") && !v1.descriptions,
                "legacy optional catalog body remains separately versioned");
        check(v2.path.equals("jei_catalog_v2") && v2.wireVersion.equals("2") && v2.descriptions,
                "metadata is a distinctly named optional endpoint");
        var absent = NetworkComponentNegotiator.negotiate(up, List.of());
        check(absent.success() && absent.components().isEmpty(), "absent optional JEI payloads do not block NeoForge");
        var newest = NetworkComponentNegotiator.negotiate(up, up);
        check(newest.success() && newest.components().size() == 8, "native negotiation agrees on both groups");
        var fallback = NetworkComponentNegotiator.negotiate(old, up);
        check(fallback.success() && fallback.components().size() == 4
                        && JeiCatalogProtocol.select(true, false) == v1,
                "only mutually advertised optional group is selected");
        check(JeiCatalogProtocol.select(true, true) == v2 && JeiCatalogProtocol.select(false, false) == null,
                "prefer v2 only when both peers support its group");
        var wrong = new NegotiableNetworkComponent(old.get(0).id(), "different", old.get(0).flow(), true);
        var wrongResult = NetworkComponentNegotiator.negotiate(old, List.of(wrong));
        check(wrongResult.components().stream().noneMatch(c -> c.id().equals(wrong.id())),
                "incompatible wire versions never negotiate one payload identity");
    }

    private static List<NegotiableNetworkComponent> endpoints(JeiCatalogProtocol version) {
        return java.util.stream.Stream.of("request", "response", "open", "focus")
                .map(name -> new NegotiableNetworkComponent(Identifier.fromNamespaceAndPath("qshop", version.path + "/" + name),
                        version.wireVersion, Optional.of(name.equals("open") || name.equals("request")
                                ? PacketFlow.SERVERBOUND : PacketFlow.CLIENTBOUND), true)).toList();
    }

    private static void publicDescriptionJson() {
        JsonObject json = new JsonObject();
        json.addProperty("id", "metadata_only");
        json.addProperty("description", "qshop_synthetic_private_root_note");
        json.addProperty("notes", "qshop_synthetic_private_note");
        Shop legacy = ShopJson.shopFromJson(json);
        check(legacy.jeiDescription.isEmpty() && !ShopJson.shopToJson(legacy).has("jeiDescription"),
                "legacy generic description and notes are never opted in or written as metadata");
        json.addProperty("jeiDescription", 7);
        check(ShopJson.shopFromJson(json).jeiDescription.isEmpty(), "a non-string opt-in is absent");
        json.addProperty("jeiDescription", " \t");
        check(!ShopJson.shopToJson(ShopJson.shopFromJson(json)).has("jeiDescription"),
                "blank opt-in does not churn old JSON");
        json.addProperty("jeiDescription", "商店公开说明");
        check("商店公开说明".equals(ShopJson.shopToJson(ShopJson.shopFromJson(json))
                        .get("jeiDescription").getAsString()),
                "explicit public shop description survives loading and saving");
    }
}

package com.qshop.shop;

import com.qshop.api.QShopAddonApi;
import com.qshop.net.OpenShopPacket;
import com.qshop.net.Protocol6Target;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.network.connection.ConnectionType;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Predicate;

import static com.qshop.api.RequesterVisibility.Mode.HIDDEN;
import static com.qshop.api.RequesterVisibility.Mode.INHERIT;
import static com.qshop.api.RequesterVisibility.Mode.SHOWN;

/** Native projection fixture; provider live/offline claims are covered by Minecraft runtime QA. */
public final class RequesterPickerChecks {
    private static final String TAB = "aaaaaaaa-bbbb-4aaa-8000-000000000001";
    private static final String OFFER = "aaaaaaaa-bbbb-4aaa-8000-000000000002";
    private static final String OTHER = "aaaaaaaa-bbbb-4aaa-8000-000000000003";
    private static final String PRIVATE = "synthetic-requester-secret";
    private static int assertions;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        assertions++;
    }

    public static void main(String[] args) {
        Protocol6Target.bootstrap();
        var owner = UUID.fromString("aaaaaaaa-bbbb-4aaa-8000-000000000004");
        check(QShopAddonApi.requesterPickerProtocol() == 1, "additive picker protocol");
        check(QShopAddonApi.listRequesterPickerShops(null, owner, e -> true).isEmpty()
                && QShopAddonApi.requesterPicker(null, owner, "synthetic_shop", e -> true) == null
                && !QShopAddonApi.isRequesterOfferVisible(null, owner, "synthetic_shop", 0, 0),
                "reject an absent live server viewer and absence of server authority");

        Shop shop = new Shop();
        shop.id = "synthetic_stock";
        shop.displayName = "Public catalog";
        shop.dataVersion = 44;
        shop.icon = privateItem(1);
        ShopTab tab = new ShopTab();
        tab.uuid = TAB.toUpperCase(java.util.Locale.ROOT);
        tab.name = "Crafting materials";
        tab.description = "Public tab description";
        tab.icon = privateItem(1);
        tab.requiredQuests.add(PRIVATE + "-tab");
        tab.showWhenRequirementsNotMet = true;
        shop.tabs.add(tab);

        ShopEntry offer = new ShopEntry();
        offer.uuid = OFFER.toUpperCase(java.util.Locale.ROOT);
        offer.type = ShopEntryType.BUY;
        offer.displayName = "Equivalent trade";
        offer.description = "Public entry description";
        offer.item = privateItem(4);
        offer.displayItem = privateItem(1);
        offer.currencyId = "coins";
        offer.price = 100;
        offer.globalLimit = 3;
        offer.playerLimit = 2;
        offer.dynamicPricing.enabled = true;
        offer.dynamicPricing.mode = DynamicPricing.CurveMode.RANDOM;
        offer.dynamicPricing.randomV2 = true;
        offer.dynamicPricing.stepPercent = 10;
        offer.requiredQuests.add(PRIVATE + "-entry");
        offer.requiredStages.add(PRIVATE + "-stage");
        offer.requiredStageDescriptions.add(PRIVATE + "-stage-hint");
        offer.commands.add(new ShopCommand(PRIVATE + "-command", false, false));
        offer.showWhenRequirementsNotMet = true;
        tab.entries.add(offer);

        OpenShopPacket packet = project(shop);
        check(packet != null && !packet.editing && !packet.refresh && packet.dataVersion == 44,
                "plain read-only snapshot");
        check(packet.balances.isEmpty() && packet.tabs.size() == 1 && packet.entries.size() == 1,
                "no viewer/owner balances");
        var row = packet.tabs.getFirst();
        var e = packet.entries.getFirst();
        check(row.serverIndex == 0 && row.uuid.equals(TAB) && e.serverIndex == 0 && e.uuid.equals(OFFER),
                "canonical UUIDs and real server indexes");
        check(row.icon.getComponentsPatch().isEmpty() && packet.icon.getComponentsPatch().isEmpty()
                && e.item.getComponentsPatch().isEmpty() && e.displayItem.getComponentsPatch().isEmpty(),
                "item icons have no server custom data");
        check(e.rewardItems.getFirst().getCount() == 4 && e.rewardItems.getFirst().getComponentsPatch().isEmpty(),
                "return offered count but remove item components");
        check(e.payCurrencies.getFirst().amount() == 100 && e.dynamicVolume == 0
                && e.dynamicMarketMultiplier == 1.0 && e.dynamicPriceHistory.isEmpty(),
                "configured base only, no mutable market data");
        check(row.requirementsMet && e.requirementsMet && row.requiredQuests.isEmpty()
                && e.requiredQuests.isEmpty() && e.requiredStages.isEmpty() && e.requiredStageDescriptions.isEmpty(),
                "enforced requirements do not disclose gated metadata");
        check(e.commands.isEmpty() && e.globalLimit == -1 && e.playerLimit == -1
                && e.usedGlobal == 0 && e.usedPlayer == 0 && !e.showWhenRequirementsNotMet,
                "no command text, owner counters or locked-row hint");
        check(row.description.equals("Public tab description") && e.description.equals("Public entry description"),
                "intentional public descriptions retained");
        check(tab.requiredQuests.size() == 1 && offer.requiredQuests.size() == 1 && offer.commands.size() == 1
                && offer.item.has(DataComponents.CUSTOM_DATA) && offer.playerLimit == 2 && offer.globalLimit == 3,
                "projection doesn't mutate source object");
        check(!tab.uuid.equals(TAB) && !offer.uuid.equals(OFFER), "never rewrites original identities during projection");

        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), ConnectionType.NEOFORGE);
        try {
            OpenShopPacket.STREAM_CODEC.encode(buf, packet);
            check(!buf.toString(StandardCharsets.ISO_8859_1).contains(PRIVATE), "private strings absent on actual native wire");
            var decoded = OpenShopPacket.STREAM_CODEC.decode(buf);
            check(buf.readableBytes() == 0 && !decoded.editing && !decoded.refresh && decoded.balances.isEmpty(),
                    "native codec round trip for Requester transport");
            check(decoded.tabs.getFirst().uuid.equals(TAB) && decoded.entries.getFirst().uuid.equals(OFFER)
                    && decoded.entries.getFirst().rewardItems.getFirst().getCount() == 4,
                    "native codec preserves exact stable references and visible item legs");
        } finally {
            buf.release();
        }


        // Rendering inputs survive the very same native wire used by Requester; the private server data still does not.
        String name = "Synthetic variant A";
        offer.item.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
        offer.displayItem.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
        tab.icon.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
        OpenShopPacket styled = project(shop);
        RegistryFriendlyByteBuf variantBuf = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), ConnectionType.NEOFORGE);
        try {
            OpenShopPacket.encode(styled, variantBuf);
            check(!variantBuf.toString(StandardCharsets.ISO_8859_1).contains(PRIVATE),
                    "cosmetic fields do not weaken server-private metadata filtering");
            var decoded = OpenShopPacket.decode(variantBuf);
            var item = decoded.entries.get(0);
            check(name.equals(item.displayItem.getHoverName().getString()) && name.equals(item.item.getHoverName().getString())
                    && name.equals(item.rewardItems.get(0).getHoverName().getString())
                    && name.equals(decoded.tabs.get(0).icon.getHoverName().getString()),
                    "public variant name survives tab, offer icon, base stack and reward leg after actual codec round trip");
        } finally { variantBuf.release(); }

        var gun = new CompoundTag();
        gun.putString("GunId", "tacz:example_a");
        gun.putString("GunFireMode", "SEMI");
        gun.putInt("GunCurrentAmmoCount", 7);
        gun.putString("owner_data", PRIVATE);
        var part = new CompoundTag(); part.putString("id", "tacz:attachment"); part.putByte("Count", (byte)1);
        var sub = new CompoundTag(); sub.putString("AttachmentId", "tacz:optic_a"); sub.putString("owner_data", PRIVATE);
        part.put("tag", sub); gun.put("AttachmentSCOPE", part);
        var projected = RequesterPreviewData.variant(gun, false);
        var expected = gun.copy(); expected.remove("owner_data");
        var safePart = part.copy(); var safeSub = sub.copy(); safeSub.remove("owner_data");
        safePart.put("tag", safeSub); expected.put("AttachmentSCOPE", safePart);
        check(expected.equals(projected) && !projected.equals(gun),
                "TaCZ model ID, mode, count & nested attachment identity copied, outer/inner private data omitted");

        offer.displayItem.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("x".repeat(20000)));
        check(project(shop) == null, "oversized cosmetic offer omitted instead of substituting the wrong item");
        offer.displayItem = privateItem(1);

        tab.requesterVisibility = SHOWN;
        offer.requesterVisibility = SHOWN;
        shop.requesterVisibility = HIDDEN;
        check(project(shop) == null, "hard shop veto despite explicit shown descendants");
        shop.requesterVisibility = INHERIT;
        tab.requesterVisibility = HIDDEN;
        check(project(shop) == null, "hard tab veto despite explicit shown offer");
        tab.requesterVisibility = SHOWN;
        offer.requesterVisibility = HIDDEN;
        check(project(shop) == null, "entry veto");
        offer.requesterVisibility = SHOWN;
        check(RequesterPickerService.project(shop, yes(), t -> false, yes(), yes(), false) == null,
                "only tabs authorized for both actors, even if normal native tab could show locked");
        check(RequesterPickerService.project(shop, yes(), yes(), x -> false, yes(), false) == null,
                "only offers authorized for both actors, even if shown explicitly");
        check(RequesterPickerService.project(shop, yes(), yes(), yes(), x -> false, false) == null,
                "stock-hidden offer suppressed");
        check(RequesterPickerService.project(shop, x -> false, yes(), yes(), yes(), false) == null,
                "unsupported trade never listed");
        check(RequesterPickerService.project(shop, yes(), yes(), x -> false, yes(), true) == null,
                "shop listing cannot reveal an otherwise denied direct target");
        check(RequesterPickerService.project(shop, yes(), yes(), yes(), yes(), true) != null,
                "list marker exists for valid identical predicate");
        ShopEntry alias = offer.copy();
        alias.uuid = OFFER;
        tab.entries.add(alias);
        check(project(shop) == null, "duplicate canonical identity safely rejected");
        alias.uuid = OTHER;
        alias.requesterVisibility = HIDDEN;
        check(project(shop).entries.size() == 1, "hidden sibling omitted");
        offer.uuid = "not-a-uuid";
        check(project(shop) == null, "invalid stable identity does not fall back to index");
        offer.uuid = OFFER;
        ShopTab hiddenBefore = new ShopTab();
        hiddenBefore.uuid = OTHER;
        hiddenBefore.requesterVisibility = HIDDEN;
        shop.tabs.add(0, hiddenBefore);
        tab.entries.remove(alias);
        tab.entries.add(0, alias);
        packet = project(shop);
        check(packet != null && packet.tabs.get(0).serverIndex == 1 && packet.entries.get(0).serverIndex == 1,
                "a filtered tab and entry never remap server selection indexes");
        hiddenBefore.uuid = TAB;
        check(project(shop) == null, "duplicate tab identities are rejected even if one row is hidden");

        System.out.println("QShop NeoForge 26.1.2 Requester picker checks passed: " + assertions);
    }

    private static OpenShopPacket project(Shop shop) {
        return RequesterPickerService.project(shop, yes(), yes(), yes(), yes(), false);
    }

    private static <T> Predicate<T> yes() { return object -> true; }

    private static ItemStack privateItem(int count) {
        ItemStack stack = new ItemStack(Items.OAK_LOG, count);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("owner_data", PRIVATE);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(nbt));
        return stack;
    }
}

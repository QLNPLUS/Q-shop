package com.qshop.compat.jei;

import com.qshop.QShopMod;
import com.qshop.net.jei.JeiCatalogSnapshot.Entry;
import com.qshop.net.jei.JeiCatalogSnapshot.ItemAmount;
import com.qshop.net.jei.StableEntryRef;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;

/** Stable identity plus the real input/output layout (no icon or currency stand-ins). */
final class JeiTrade {
    final StableEntryRef ref;
    final List<ItemAmount> pay;
    final List<ItemAmount> reward;
    final ResourceLocation registryName;

    JeiTrade(Entry entry) {
        this.ref = entry.ref();
        this.pay = List.copyOf(entry.payItems());
        this.reward = List.copyOf(entry.rewardItems());
        // Hex-encode the shop ID instead of normalizing it: names which only differ in
        // punctuation/case must not collide. Slash marks an intentionally synthetic JEI ID.
        String shopKey = HexFormat.of().formatHex(ref.shopId().getBytes(StandardCharsets.UTF_8));
        this.registryName = ResourceLocation.fromNamespaceAndPath(QShopMod.MODID, "/shop/" + shopKey + "/" + ref.tabUuid() + "/" + ref.entryUuid());
    }

    boolean sameItems(Entry entry) {
        return pay.equals(entry.payItems()) && reward.equals(entry.rewardItems());
    }
}

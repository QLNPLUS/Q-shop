package com.qshop.shop;

import com.qshop.api.RequesterVisibility;
import com.qshop.trade.RequirementCheck;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

import static com.qshop.api.RequesterVisibility.Mode.INHERIT;

/** Native Requester access checks. Do not create IDs, run quotes or mutate any wallet or inventory. */
public final class RequesterOfferAccess {
    private RequesterOfferAccess() {}

    public static boolean eligible(MinecraftServer server, UUID ownerId, String shopId,
                                   int tabIndex, int entryIndex) {
        if (server == null || !server.isSameThread() || ownerId == null || shopId == null
                || tabIndex < 0 || entryIndex < 0) return false;
        Shop shop = ShopManager.get(shopId);
        if (shop == null || !shopId.equals(shop.id) || tabIndex >= shop.tabs.size()) return false;
        ShopTab tab = shop.tabs.get(tabIndex);
        if (entryIndex >= tab.entries.size()) return false;
        ShopEntry entry = tab.entries.get(entryIndex);
        if (!RequesterVisibility.shown(shop.requesterVisibility, tab.requesterVisibility,
                entry.requesterVisibility)) return false;
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
        return ownerRequirements(server, ownerId, owner, tab)
                && ownerRequirements(server, ownerId, owner, entry);
    }

    public static boolean showShop(Shop shop) {
        return RequesterVisibility.shown(shop.requesterVisibility, INHERIT, INHERIT);
    }

    public static boolean showTab(Shop shop, ShopTab tab) {
        return RequesterVisibility.shown(shop.requesterVisibility, tab.requesterVisibility, INHERIT);
    }

    public static boolean showEntry(Shop shop, ShopTab tab, ShopEntry entry) {
        return RequesterVisibility.shown(shop.requesterVisibility, tab.requesterVisibility, entry.requesterVisibility);
    }

    public static boolean ownerRequirements(MinecraftServer server, UUID ownerId, ServerPlayer online, ShopTab tab) {
        return online != null ? nativeRequirements(online, tab)
                : offlineRequirements(server, ownerId, tab.requiredQuests, tab.requiredStages);
    }

    public static boolean ownerRequirements(MinecraftServer server, UUID ownerId, ServerPlayer online, ShopEntry entry) {
        return online != null ? nativeRequirements(online, entry)
                : offlineRequirements(server, ownerId, entry.requiredQuests, entry.requiredStages);
    }

    private static boolean offlineRequirements(MinecraftServer server, UUID ownerId, List<String> quests, List<String> stages) {
        // GameStages can override checks through a live event, KubeJS can replace
        // its backend, and AStages may depend on live scope. Raw/cached flags are not authority.
        return stages.isEmpty() && OfflineFtbQuestAccess.allCompleted(server, ownerId, quests);
    }

    public static boolean nativeRequirements(ServerPlayer player, ShopTab tab) {
        boolean guarded = !tab.requiredQuests.isEmpty() || !tab.requiredStages.isEmpty();
        return RequesterVisibility.requirementsPass(guarded, player != null,
                () -> RequirementCheck.satisfied(player, tab));
    }

    public static boolean nativeRequirements(ServerPlayer player, ShopEntry entry) {
        boolean guarded = !entry.requiredQuests.isEmpty() || !entry.requiredStages.isEmpty();
        return RequesterVisibility.requirementsPass(guarded, player != null,
                () -> RequirementCheck.satisfied(player, entry));
    }
}

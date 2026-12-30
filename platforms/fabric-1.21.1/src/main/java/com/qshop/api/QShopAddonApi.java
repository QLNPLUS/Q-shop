package com.qshop.api;

import com.qshop.shop.ShopManager;
import com.qshop.compat.CobbleDollarsCompat;
import com.qshop.currency.CurrencyDisplays;
import com.qshop.net.OpenShopPacket;
import com.qshop.shop.RequesterOfferAccess;
import com.qshop.shop.RequesterPickerService;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopEntryType;
import com.qshop.trade.TradeService;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Stable Java entry point for QShop addon mods.
 *
 * <p>Addon code should depend on this facade instead of accessing ShopManager,
 * the wallet store, or the mutable JSON model directly. Container methods accept
 * Fabric Transfer API item storage and must run on the game server thread, outside
 * an existing transfer transaction. Forge item handlers are not Fabric API types.</p>
 */
public final class QShopAddonApi {

    public static final String API_VERSION = CurrencyService.API_VERSION;

    private QShopAddonApi() {
    }

    /**
     * Requester-specific policy and native quest/stage access for the actual owner.
     * Call on the server thread at discovery and immediately before work. A false result
     * makes the target unavailable; inventory, price, currency and trade limits are
     * checked separately by the transaction path. Offline FTB proof comes from current
     * effective-team progress, never a remembered permission. No trade or preview is performed.
     */
    public static boolean isRequesterOfferVisible(MinecraftServer server, UUID ownerId,
                                                  String exactShopId, int tabIndex, int entryIndex) {
        if (!RequesterOfferAccess.eligible(server, ownerId, exactShopId, tabIndex, entryIndex)) return false;
        var entry = ShopManager.get(exactShopId).tabs.get(tabIndex).entries.get(entryIndex);
        return CobbleDollarsCompat.requesterEligible(server.getPlayerList().getPlayer(ownerId), entry);
    }

    /** Native Requester picker feature level, probed by Requester before exposing its selection flow. */
    public static int requesterPickerProtocol() {
        return 1;
    }

    /** Display metadata from the already-filtered Requester picker, not a trade authority. */
    public record RequesterShop(String id, String displayName, ItemStack icon) {}

    /** List only shops with at least one eligible offer for both the viewer and the Requester owner. */
    public static List<RequesterShop> listRequesterPickerShops(ServerPlayer viewer, UUID ownerId,
                                                               Predicate<ShopEntry> supportedOffer) {
        return RequesterPickerService.shops(viewer, ownerId, supportedOffer);
    }

    /**
     * Return a read-only, Requester-filtered picker snapshot or null. Addons transport this over
     * their authenticated picker session; never send it as an ordinary QShop trade-screen open.
     */
    @Nullable
    public static OpenShopPacket requesterPicker(ServerPlayer viewer, UUID ownerId, String exactShopId,
                                                  Predicate<ShopEntry> supportedOffer) {
        return RequesterPickerService.picker(viewer, ownerId, exactShopId, supportedOffer);
    }

    public static CurrencyService currency() {
        return CurrencyService.INSTANCE;
    }

    /**
     * Registers an optional price display hook, so a currency with denominations can be drawn
     * as denomination text instead of one flat smallest-unit number.
     *
     * <p>Client-side only and purely cosmetic: amounts, balances and trade validation keep
     * using the smallest unit. Returning {@code null} from the hook leaves QShop's own
     * formatting in place, so other currencies and addons without a hook are unaffected.</p>
     */
    public static void registerPriceDisplay(CurrencyPriceDisplay display) {
        CurrencyDisplays.register(display);
    }

    /** Executes a SELL entry against an addon-provided Fabric item storage. */
    public static TradeResult sell(ServerPlayer player, Storage<ItemVariant> inventory,
                                   String shopRef, int tabIndex, int entryIndex,
                                   int requestedUnits) {
        return sell(player, inventory, shopRef, tabIndex, entryIndex, requestedUnits,
                CurrencyService.SOURCE_API, null);
    }

    /** Executes a SELL entry with an addon source and block position. */
    public static TradeResult sell(ServerPlayer player, Storage<ItemVariant> inventory,
                                   String shopRef, int tabIndex, int entryIndex,
                                   int requestedUnits, ResourceLocation source,
                                   @Nullable BlockPos sourcePos) {
        return TradeService.tradeHandler(player, inventory, shopRef, tabIndex, entryIndex,
                requestedUnits, ShopEntryType.SELL, source, sourcePos);
    }

    /** Executes a SELL entry using a tab UUID/index and entry UUID/index reference. */
    public static TradeResult sell(ServerPlayer player, Storage<ItemVariant> inventory,
                                   String shopRef, Object tabRef, Object entryRef,
                                   int requestedUnits) {
        return sell(player, inventory, shopRef, tabRef, entryRef, requestedUnits,
                CurrencyService.SOURCE_API, null);
    }

    /** Executes a SELL entry using a tab UUID/index and entry UUID/index reference. */
    public static TradeResult sell(ServerPlayer player, Storage<ItemVariant> inventory,
                                   String shopRef, Object tabRef, Object entryRef,
                                   int requestedUnits, ResourceLocation source,
                                   @Nullable BlockPos sourcePos) {
        return TradeService.tradeHandler(player, inventory, shopRef, tabRef, entryRef,
                requestedUnits, ShopEntryType.SELL, source, sourcePos);
    }

    /** Executes a BUY entry against an addon-provided Fabric item storage. */
    public static TradeResult buy(ServerPlayer player, Storage<ItemVariant> inventory,
                                  String shopRef, int tabIndex, int entryIndex,
                                  int requestedUnits) {
        return buy(player, inventory, shopRef, tabIndex, entryIndex, requestedUnits,
                CurrencyService.SOURCE_API, null);
    }

    /** Executes a BUY entry with an addon source and block position. */
    public static TradeResult buy(ServerPlayer player, Storage<ItemVariant> inventory,
                                  String shopRef, int tabIndex, int entryIndex,
                                  int requestedUnits, ResourceLocation source,
                                  @Nullable BlockPos sourcePos) {
        return TradeService.tradeHandler(player, inventory, shopRef, tabIndex, entryIndex,
                requestedUnits, ShopEntryType.BUY, source, sourcePos);
    }

    /** Executes a BUY entry using a tab UUID/index and entry UUID/index reference. */
    public static TradeResult buy(ServerPlayer player, Storage<ItemVariant> inventory,
                                  String shopRef, Object tabRef, Object entryRef,
                                  int requestedUnits) {
        return buy(player, inventory, shopRef, tabRef, entryRef, requestedUnits,
                CurrencyService.SOURCE_API, null);
    }

    /** Executes a BUY entry using a tab UUID/index and entry UUID/index reference. */
    public static TradeResult buy(ServerPlayer player, Storage<ItemVariant> inventory,
                                   String shopRef, Object tabRef, Object entryRef,
                                   int requestedUnits, ResourceLocation source,
                                   @Nullable BlockPos sourcePos) {
        return TradeService.tradeHandler(player, inventory, shopRef, tabRef, entryRef,
                requestedUnits, ShopEntryType.BUY, source, sourcePos);
    }

    /** Executes a BARTER entry using separate input and output handlers. */
    public static TradeResult barter(ServerPlayer player, Storage<ItemVariant> input,
                                     Storage<ItemVariant> output, String shopRef,
                                     int tabIndex, int entryIndex, int requestedUnits) {
        return barter(player, input, output, shopRef, tabIndex, entryIndex, requestedUnits,
                CurrencyService.SOURCE_API, null);
    }

    /** Executes a BARTER entry with an addon source and block position. */
    public static TradeResult barter(ServerPlayer player, Storage<ItemVariant> input,
                                     Storage<ItemVariant> output, String shopRef,
                                     int tabIndex, int entryIndex, int requestedUnits,
                                     ResourceLocation source, @Nullable BlockPos sourcePos) {
        return TradeService.barterHandler(player, input, output, shopRef, tabIndex, entryIndex,
                requestedUnits, source, sourcePos);
    }

    /** Executes a BARTER entry using UUID/index references. */
    public static TradeResult barter(ServerPlayer player, Storage<ItemVariant> input,
                                     Storage<ItemVariant> output, String shopRef,
                                     Object tabRef, Object entryRef, int requestedUnits) {
        return barter(player, input, output, shopRef, tabRef, entryRef, requestedUnits,
                CurrencyService.SOURCE_API, null);
    }

    /** Executes any shop entry (BUY, SELL, BARTER, multi-item/multi-currency) against addon handlers. */
    public static TradeResult trade(ServerPlayer player, @Nullable Storage<ItemVariant> input,
                                    @Nullable Storage<ItemVariant> output, String shopRef,
                                    Object tabRef, Object entryRef, int requestedUnits) {
        return trade(player, input, output, shopRef, tabRef, entryRef, requestedUnits,
                CurrencyService.SOURCE_API, null);
    }

    /** Executes any command-free shop entry against addon handlers with source metadata. */
    public static TradeResult trade(ServerPlayer player, @Nullable Storage<ItemVariant> input,
                                    @Nullable Storage<ItemVariant> output, String shopRef,
                                    Object tabRef, Object entryRef, int requestedUnits,
                                    ResourceLocation source, @Nullable BlockPos sourcePos) {
        return TradeService.executeContainerTrade(player, input, output, shopRef, tabRef, entryRef,
                requestedUnits, source, sourcePos);
    }

    /** Executes a BARTER entry using UUID/index references and an addon source. */
    public static TradeResult barter(ServerPlayer player, Storage<ItemVariant> input,
                                     Storage<ItemVariant> output, String shopRef,
                                     Object tabRef, Object entryRef, int requestedUnits,
                                     ResourceLocation source, @Nullable BlockPos sourcePos) {
        return TradeService.barterHandler(player, input, output, shopRef, tabRef, entryRef,
                requestedUnits, source, sourcePos);
    }
}

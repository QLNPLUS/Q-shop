package com.qshop.kubejs;

import com.qshop.shop.Shop;
import com.qshop.shop.ShopEntry;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;

/**
 * Optional Java trade callback bridge. Fabric does not install a KubeJS provider;
 * unregistered callbacks are no-ops. The server invokes each configured hook once.
 */public final class QShopTradeEvents {

    /** 购买前钩子:返回 false 表示脚本取消了交易 */
    public interface BeforeHook {
        boolean call(ServerPlayer player, Shop shop, int tabIndex, int entryIndex,
                     ShopEntry entry, int requestedUnits);
    }

    /** 购买后钩子(旧签名,向后兼容) */
    public interface AfterHook {
        void call(ServerPlayer player, Shop shop, int tabIndex, int entryIndex,
                  ShopEntry entry, int tradedUnits, int totalItems, boolean partial);
    }

    /** 购买后钩子(含动态价格/多货币实际结算明细) */
    public interface DetailedAfterHook {
        void call(ServerPlayer player, Shop shop, int tabIndex, int entryIndex,
                  ShopEntry entry, int tradedUnits, int totalItems, boolean partial,
                  double actualPrimaryTotal,
                  Map<String, Double> paidCurrencies,
                  Map<String, Double> rewardCurrencies);
    }

    public static BeforeHook before = null;
    public static AfterHook after = null;
    public static DetailedAfterHook afterDetailed = null;

    /** 购买前事件:返回 true 表示允许交易,false 表示被脚本取消 */
    public static boolean postBefore(ServerPlayer player, Shop shop, int tabIndex, int entryIndex,
                                     ShopEntry entry, int requestedUnits) {
        BeforeHook hook = before;
        if (hook == null) {
            return true;
        }
        return hook.call(player, shop, tabIndex, entryIndex, entry, requestedUnits);
    }

    public static void postAfter(ServerPlayer player, Shop shop, int tabIndex, int entryIndex,
                                 ShopEntry entry, int tradedUnits, int totalItems, boolean partial) {
        postAfter(player, shop, tabIndex, entryIndex, entry, tradedUnits, totalItems, partial,
                Double.NaN, null, null);
    }

    public static void postAfter(ServerPlayer player, Shop shop, int tabIndex, int entryIndex,
                                 ShopEntry entry, int tradedUnits, int totalItems, boolean partial,
                                 double actualPrimaryTotal,
                                 Map<String, Double> paidCurrencies,
                                 Map<String, Double> rewardCurrencies) {
        DetailedAfterHook detailed = afterDetailed;
        if (detailed != null) {
            detailed.call(player, shop, tabIndex, entryIndex, entry, tradedUnits, totalItems, partial,
                    actualPrimaryTotal, paidCurrencies, rewardCurrencies);
            return;
        }
        AfterHook hook = after;
        if (hook != null) {
            hook.call(player, shop, tabIndex, entryIndex, entry, tradedUnits, totalItems, partial);
        }
    }

    private QShopTradeEvents() {
    }
}

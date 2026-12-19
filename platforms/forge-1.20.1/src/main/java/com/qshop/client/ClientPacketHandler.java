package com.qshop.client;

import com.qshop.QShopMod;
import com.qshop.net.OpenShopPacket;
import com.qshop.net.SyncWalletPacket;
import com.qshop.net.jei.StableEntryRef;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import com.qshop.net.QShopNetwork;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.function.Predicate;

/**
 * 客户端数据包处理入口(仅在客户端加载)。
 */
@Mod.EventBusSubscriber(modid = QShopMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientPacketHandler {

    private ClientPacketHandler() {
    }

    @SubscribeEvent
    public static void bindPayloads(FMLClientSetupEvent event) {
        QShopNetwork.bindClientReceivers(new QShopNetwork.ClientReceivers(ClientPacketHandler::openShop,
                ClientPacketHandler::syncWallet, ClientPacketHandler::tradeSuccess));
    }

    public static void openShop(OpenShopPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        Screen current = mc.screen;
        // Picker payloads arrive on the authenticated addon session, never this ordinary route.
        if (current instanceof RequesterShopListScreen
                || current instanceof ShopScreen picker && picker.isRequesterPicker()) return;
        if (current instanceof ShopScreen old && old.view.sameShop(pkt.shopId)) {
            StableEntryRef focus = old.jeiFocus();
            if (focus != null) {
                old.interruptForDataRefresh();
                if (pkt.refresh) {
                    ShopScreen narrowed = ShopScreen.fromJeiFocus(pkt, focus, false);
                    if (narrowed == null) old.onClose();
                    else {
                        old.keepLinkedMarketViewForReplacement();
                        mc.setScreen(narrowed);
                    }
                } else {
                    old.keepLinkedMarketViewForReplacement();
                    mc.setScreen(new ShopScreen(pkt));
                }
                return;
            }
            // 数据刷新会使交易条目的索引/物品失效，先打断旧交易窗再替换界面。
            old.interruptForDataRefresh();
            // 保留滚动/编辑模式/tab 状态;服务端刷新时交易窗口已经被打断
            old.keepLinkedMarketViewForReplacement();
            mc.setScreen(new ShopScreen(pkt, old.scroll, old.editMode, old.activeServerTabIndex(), old.tabScroll()));
        } else if (pkt.refresh) {
            // 服务端刷新包,但玩家已不在该商店界面(关闭/切到其他界面):忽略
            return;
        } else {
            mc.setScreen(new ShopScreen(pkt));
        }
    }

    /** Applies a correlated JEI response through the same native shop and trade-preview screen. */
    public static boolean openJeiFocus(OpenShopPacket packet, StableEntryRef focus) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || packet.refresh) return false;
        ShopScreen shop = ShopScreen.fromJeiFocus(packet, focus, true);
        if (shop == null) return false;
        if (mc.screen instanceof ShopScreen old && old.view.sameShop(packet.shopId))
            old.keepLinkedMarketViewForReplacement();
        mc.setScreen(shop);
        return true;
    }

    /** Applies real optional-catalog revocation only to a view that was entered through JEI. */
    public static void closeInvalidJeiFocus(Predicate<StableEntryRef> allowed) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ShopScreen screen && screen.jeiFocus() != null && !allowed.test(screen.jeiFocus())) {
            screen.interruptForDataRefresh();
            screen.onClose();
        }
    }
    public static void syncWallet(SyncWalletPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ShopScreen screen && !screen.isRequesterPicker()) {
            screen.onWalletSync(pkt.balances);
        }
    }

    public static void tradeSuccess(com.qshop.net.TradeSuccessPacket packet) {
        if (packet.closeToken == 0L) {
            tradeSuccess();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean closed = false;
        // Do not dismiss the requester's picker or a different mod's GUI if the user switched screens.
        if (mc.screen instanceof ShopScreen shop && !shop.isRequesterPicker() && shop.view.sameShop(packet.shopToClose)) {
            shop.onClose();
            closed = mc.screen == null;
        }
        if (mc.getConnection() != null)
            com.qshop.net.QShopNetwork.sendToServer(com.qshop.net.TradePacket.closeReply(packet.closeToken, closed));
    }

    public static void tradeSuccess() {
        QShopSoundEffects.playTradeSuccess();
    }
}

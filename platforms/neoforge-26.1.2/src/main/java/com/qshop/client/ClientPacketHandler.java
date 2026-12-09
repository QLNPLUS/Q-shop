package com.qshop.client;

import com.qshop.QShopMod;
import com.qshop.net.OpenShopPacket;
import com.qshop.net.SyncWalletPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import com.qshop.net.TradeSuccessPacket;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/**
 * 客户端数据包处理入口(仅在客户端加载)。
 */
@EventBusSubscriber(modid = QShopMod.MODID, value = Dist.CLIENT)
public final class ClientPacketHandler {

    private ClientPacketHandler() {
    }

    @SubscribeEvent
    public static void bindPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(OpenShopPacket.TYPE, (packet, context) -> context.enqueueWork(() -> openShop(packet)));
        event.register(SyncWalletPacket.TYPE, (packet, context) -> context.enqueueWork(() -> syncWallet(packet)));
        event.register(TradeSuccessPacket.TYPE, (packet, context) -> context.enqueueWork(ClientPacketHandler::tradeSuccess));
    }

    public static void openShop(OpenShopPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        Screen current = mc.screen;
        if (current instanceof ShopScreen old && old.view.sameShop(pkt.shopId)) {
            // 数据刷新会使交易条目的索引/物品失效，先打断旧交易窗再替换界面。
            old.interruptForDataRefresh();
            // 保留滚动/编辑模式/tab 状态;服务端刷新时交易窗口已经被打断
            mc.setScreen(new ShopScreen(pkt, old.scroll, old.editMode, old.activeServerTabIndex(), old.tabScroll()));
        } else if (pkt.refresh) {
            // 服务端刷新包,但玩家已不在该商店界面(关闭/切到其他界面):忽略
            return;
        } else {
            // 回包可能在编辑对话框返回主界面前到达;仍沿用发起操作前的编辑模式。
            mc.setScreen(new ShopScreen(pkt, 0, ShopScreen.rememberedEditMode(), pkt.activeTab));
        }
    }

    public static void syncWallet(SyncWalletPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ShopScreen screen) {
            screen.onWalletSync(pkt.balances);
        }
    }

    public static void tradeSuccess() {
        QShopSoundEffects.playTradeSuccess();
    }
}

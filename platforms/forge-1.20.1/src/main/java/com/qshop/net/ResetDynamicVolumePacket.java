package com.qshop.net;

import com.qshop.shop.Shop;
import com.qshop.shop.ShopManager;
import com.qshop.trade.DynamicPricingService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端:编辑模式下手动重置单条交易条目的动态价格累计交易量。
 */
public class ResetDynamicVolumePacket {

    public String shopId = "";
    public int tabIndex = 0;
    public int entryIndex = 0;

    public ResetDynamicVolumePacket() {
    }

    public ResetDynamicVolumePacket(String shopId, int tabIndex, int entryIndex) {
        this.shopId = shopId;
        this.tabIndex = tabIndex;
        this.entryIndex = entryIndex;
    }

    public static void encode(ResetDynamicVolumePacket p, FriendlyByteBuf buf) {
        buf.writeUtf(p.shopId);
        buf.writeInt(p.tabIndex);
        buf.writeInt(p.entryIndex);
    }

    public static ResetDynamicVolumePacket decode(FriendlyByteBuf buf) {
        ResetDynamicVolumePacket p = new ResetDynamicVolumePacket();
        p.shopId = buf.readUtf();
        p.tabIndex = buf.readInt();
        p.entryIndex = buf.readInt();
        return p;
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        if (c.getDirection().getReceptionSide().isServer()) {
            c.enqueueWork(() -> {
                ServerPlayer player = c.getSender();
                if (player == null || !player.hasPermissions(2) || !player.isCreative()) {
                    return;
                }
                Shop shop = ShopManager.get(shopId);
                if (shop == null) {
                    return;
                }
                DynamicPricingService.resetEntry(player.getServer(), shop, tabIndex, entryIndex);
            });
        }
        c.setPacketHandled(true);
    }
}

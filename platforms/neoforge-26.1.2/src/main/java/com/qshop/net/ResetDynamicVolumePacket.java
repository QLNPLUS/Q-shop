package com.qshop.net;

import com.qshop.QShopMod;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopManager;
import com.qshop.trade.DynamicPricingService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 客户端 → 服务端:编辑模式下手动重置单条交易条目的动态价格累计交易量。
 */
public class ResetDynamicVolumePacket implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ResetDynamicVolumePacket> TYPE = new CustomPacketPayload.Type<>(
            Identifier.fromNamespaceAndPath(QShopMod.MODID, "reset_dynamic_volume"));
    public static final StreamCodec<FriendlyByteBuf, ResetDynamicVolumePacket> STREAM_CODEC =
            CustomPacketPayload.codec(ResetDynamicVolumePacket::encode, ResetDynamicVolumePacket::decode);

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

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            if (player == null || !player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER) || !player.isCreative()) {
                return;
            }
            Shop shop = ShopManager.get(shopId);
            if (shop == null) {
                return;
            }
            DynamicPricingService.resetEntry(player.level().getServer(), shop, tabIndex, entryIndex);
        });
    }

    @Override
    public CustomPacketPayload.Type<ResetDynamicVolumePacket> type() {
        return TYPE;
    }
}

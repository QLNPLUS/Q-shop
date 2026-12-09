package com.qshop.net;

import com.qshop.QShopMod;
import com.qshop.shop.ShopManager;
import com.qshop.trade.TradeService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.minecraft.server.level.ServerPlayer;


/** Client trade request: the displayed slot and its stable entry ID must still agree. */
public class TradePacket implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<TradePacket> TYPE = new CustomPacketPayload.Type<>(
            Identifier.fromNamespaceAndPath(QShopMod.MODID, "trade"));
    public static final StreamCodec<FriendlyByteBuf, TradePacket> STREAM_CODEC =
            CustomPacketPayload.codec(TradePacket::encode, TradePacket::decode);

    public String shopId = "";
    public int tabIndex = 0;
    public int entryIndex = 0;
    public int units = 1;
    public String entryUuid = "";

    public TradePacket() {
    }

    public TradePacket(String shopId, int tabIndex, int entryIndex, int units, String entryUuid) {
        this.shopId = shopId;
        this.tabIndex = tabIndex;
        this.entryIndex = entryIndex;
        this.units = units;
        this.entryUuid = entryUuid == null ? "" : entryUuid;
    }

    public static void encode(TradePacket p, FriendlyByteBuf buf) {
        buf.writeUtf(p.shopId);
        buf.writeInt(p.tabIndex);
        buf.writeInt(p.entryIndex);
        buf.writeInt(p.units);
        buf.writeUtf(p.entryUuid);
    }

    public static TradePacket decode(FriendlyByteBuf buf) {
        TradePacket p = new TradePacket();
        p.shopId = buf.readUtf();
        p.tabIndex = buf.readInt();
        p.entryIndex = buf.readInt();
        p.units = buf.readInt();
        p.entryUuid = buf.readUtf();
        return p;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            var shop = ShopManager.get(shopId);
            if (shop == null) {
                player.sendSystemMessage(Component.translatable("qshop.msg.shop_missing", shopId));
                return;
            }
            // Do not call entriesOf for an invalid tab: older callers use
            // its fallback-to-first-tab behavior. A stale click must fail.
            boolean valid = !entryUuid.isBlank() && tabIndex >= 0 && tabIndex < shop.tabs.size();
            if (valid) {
                var entries = shop.tabs.get(tabIndex).entries;
                valid = entryIndex >= 0 && entryIndex < entries.size()
                        && entryUuid.equals(entries.get(entryIndex).uuid);
            }
            if (!valid) {
                player.sendSystemMessage(Component.translatable("qshop.msg.trade_entry_changed"));
                ShopManager.openShop(player, shop, true);
                return;
            }
            TradeService.trade(player, shop.id, tabIndex, entryIndex, units);
        });
    }
    @Override
    public CustomPacketPayload.Type<TradePacket> type() {
        return TYPE;
    }

}

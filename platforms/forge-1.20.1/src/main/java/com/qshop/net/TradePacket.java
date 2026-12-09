package com.qshop.net;

import com.qshop.network.TradeRequest;
import com.qshop.shop.ShopManager;
import com.qshop.trade.TradeService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client trade request: the displayed slot and its stable entry ID must still agree. */
public class TradePacket {

    public String shopId = "";
    public int tabIndex = 0;
    public int entryIndex = 0;
    public int units = 1;
    public String entryUuid = "";

    public TradePacket() {
    }

    public TradePacket(String shopId, int tabIndex, int entryIndex, int units, String entryUuid) {
        this(new TradeRequest(shopId, tabIndex, entryIndex, units, entryUuid));
    }

    public TradePacket(TradeRequest request) {
        this.shopId = request.shopId();
        this.tabIndex = request.tabIndex();
        this.entryIndex = request.entryIndex();
        this.units = request.units();
        this.entryUuid = request.entryUuid();
    }

    private TradeRequest request() {
        return new TradeRequest(shopId, tabIndex, entryIndex, units, entryUuid);
    }

    public static void encode(TradePacket p, FriendlyByteBuf buf) {
        TradeRequest request = p.request();
        buf.writeUtf(request.shopId());
        buf.writeInt(request.tabIndex());
        buf.writeInt(request.entryIndex());
        buf.writeInt(request.units());
        buf.writeUtf(request.entryUuid());
    }

    public static TradePacket decode(FriendlyByteBuf buf) {
        return new TradePacket(new TradeRequest(
                buf.readUtf(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readUtf()));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        if (c.getDirection().getReceptionSide().isServer()) {
            c.enqueueWork(() -> {
                ServerPlayer player = c.getSender();
                if (player == null) return;
                TradeRequest request = request();
                var shop = ShopManager.get(request.shopId());
                if (shop == null) {
                    player.sendSystemMessage(Component.translatable("qshop.msg.shop_missing", request.shopId()));
                    return;
                }
                // Do not call entriesOf for an invalid tab: older callers use
                // its fallback-to-first-tab behavior. A stale click must fail.
                boolean valid = request.hasTab(shop.tabs.size());
                if (valid) {
                    var entries = shop.tabs.get(request.tabIndex()).entries;
                    valid = request.hasEntryIndex(entries.size())
                            && request.matchesEntry(entries.get(request.entryIndex()).uuid);
                }
                if (!valid) {
                    player.sendSystemMessage(Component.translatable("qshop.msg.trade_entry_changed"));
                    ShopManager.openShop(player, shop, true);
                    return;
                }
                TradeService.trade(player, shop.id, request.tabIndex(), request.entryIndex(), request.units());
            });
        }
        c.setPacketHandled(true);
    }
}

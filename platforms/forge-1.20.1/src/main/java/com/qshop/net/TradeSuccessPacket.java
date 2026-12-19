package com.qshop.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> client: informs the local player that a shop trade completed. */
public class TradeSuccessPacket {

    public final String shopToClose;
    public final long closeToken;
    public TradeSuccessPacket() { this("", 0L); }
    public TradeSuccessPacket(String shopToClose, long closeToken) {
        this.shopToClose = shopToClose;
        this.closeToken = closeToken;
    }

    public static void encode(TradeSuccessPacket packet, FriendlyByteBuf buf) {
        if (packet.closeToken != 0L) {
            buf.writeUtf(packet.shopToClose);
            buf.writeLong(packet.closeToken);
        }
    }

    public static TradeSuccessPacket decode(FriendlyByteBuf buf) {
        if (!buf.isReadable()) return new TradeSuccessPacket(); // legacy success has exactly zero bytes
        if (buf.readableBytes() < Long.BYTES + 2) throw new IllegalArgumentException("Incomplete shop close confirmation request");
        String shop = buf.readUtf();
        if (shop.isBlank() || buf.readableBytes() != Long.BYTES) throw new IllegalArgumentException("Invalid shop close confirmation request");
        long token = buf.readLong();
        if (token == 0L) throw new IllegalArgumentException("Missing shop close token");
        return new TradeSuccessPacket(shop, token);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        if (c.getDirection().getReceptionSide().isClient()) {
            c.enqueueWork(() -> QShopNetwork.clientReceivers().tradeSuccess().accept(this));
        }
        c.setPacketHandled(true);
    }
}

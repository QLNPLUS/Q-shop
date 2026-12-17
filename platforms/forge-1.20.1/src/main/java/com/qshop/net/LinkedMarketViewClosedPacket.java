package com.qshop.net;

import com.qshop.market.LinkedMarketWorld;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/** Removes a live market view for the sender without granting access to a shop. */
public record LinkedMarketViewClosedPacket(String shopId) {
    public static void encode(LinkedMarketViewClosedPacket packet, FriendlyByteBuf out) {
        out.writeUtf(packet.shopId, 256);
    }
    public static LinkedMarketViewClosedPacket decode(FriendlyByteBuf in) {
        return new LinkedMarketViewClosedPacket(in.readUtf(256));
    }
    public void handle(java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> ctx) {
        var c = ctx.get();
        if (c.getDirection().getReceptionSide().isServer()) c.enqueueWork(() -> close(c.getSender()));
        c.setPacketHandled(true);
    }
    private void close(ServerPlayer player) {
        if (player != null) LinkedMarketWorld.closeView(player.level().getServer(), player, shopId);
    }
}

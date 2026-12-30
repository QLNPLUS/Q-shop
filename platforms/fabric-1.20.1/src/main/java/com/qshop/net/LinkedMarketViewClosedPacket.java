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
    void handle(ServerPlayer player) {
        if (player != null) LinkedMarketWorld.closeView(player.level().getServer(), player, shopId);
    }
}

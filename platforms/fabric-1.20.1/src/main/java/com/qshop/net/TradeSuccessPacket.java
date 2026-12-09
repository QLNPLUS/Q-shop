package com.qshop.net;

import net.minecraft.network.FriendlyByteBuf;

/** Server -> client: informs the local player that a shop trade completed. */
public class TradeSuccessPacket {

    public static void encode(TradeSuccessPacket packet, FriendlyByteBuf buf) {
    }

    public static TradeSuccessPacket decode(FriendlyByteBuf buf) {
        return new TradeSuccessPacket();
    }

}

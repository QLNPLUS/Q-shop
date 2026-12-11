package com.qshop.client;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
/** Packet dispatch adapter for the native 26.1 GUI shared with the NeoForge target. */
public final class QShopClientNetwork {
    private QShopClientNetwork() {}
    public static void sendToServer(CustomPacketPayload payload) {
        QShopClient.sendToServer(payload);
    }
}

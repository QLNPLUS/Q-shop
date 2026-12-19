package com.qshop.client;

import com.qshop.net.OpenShopPacket;
import com.qshop.net.QShopNetwork;
import com.qshop.net.SyncWalletPacket;
import com.qshop.net.TradeSuccessPacket;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.concurrent.CompletableFuture;

public final class QShopClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientLoginNetworking.registerGlobalReceiver(QShopNetwork.LOGIN_CHANNEL, (client, handler, buf, listeners) ->
                CompletableFuture.completedFuture(QShopNetwork.isCompatibleProtocol(buf) ? QShopNetwork.protocolPayload() : null));
        ClientPlayNetworking.registerGlobalReceiver(OpenShopPacket.TYPE,
                (packet, context) -> ClientPacketHandler.openShop(packet));
        ClientPlayNetworking.registerGlobalReceiver(SyncWalletPacket.TYPE,
                (packet, context) -> ClientPacketHandler.syncWallet(packet));
        ClientPlayNetworking.registerGlobalReceiver(TradeSuccessPacket.TYPE,
                (packet, context) -> ClientPacketHandler.tradeSuccess(packet));
        JeiCatalogClientTransport.init();
    }

    public static boolean sendToServer(CustomPacketPayload payload) {
        if (Minecraft.getInstance().getConnection() == null || !ClientPlayNetworking.canSend(payload.type())) return false;
        ClientPlayNetworking.send(payload);
        return true;
    }
}

package com.qshop.client;

import com.qshop.QShopMod;
import com.qshop.net.QShopNetwork;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Physical-client only Fabric login and play receivers. */
public final class QShopClient implements ClientModInitializer {
    // Native 1.20.1 ServerboundCustomPayloadPacket limit.
    private static final int MAX_SERVERBOUND_BYTES = 32_767;

    @Override
    public void onInitializeClient() {
        ClientLoginNetworking.registerGlobalReceiver(QShopNetwork.LOGIN_CHANNEL, (client, handler, buf, listeners) ->
                CompletableFuture.completedFuture(QShopNetwork.isCompatibleProtocol(buf) ? QShopNetwork.protocolPayload() : null));
        receive(QShopNetwork.OPEN_SHOP, ClientPacketHandler::openShop);
        receive(QShopNetwork.SYNC_WALLET, ClientPacketHandler::syncWallet);
        receive(QShopNetwork.TRADE_SUCCESS, packet -> ClientPacketHandler.tradeSuccess(packet));
        JeiCatalogClientTransport.init();
    }

    private static <T> void receive(QShopNetwork.Payload<T> payload, Consumer<T> handler) {
        ClientPlayNetworking.registerGlobalReceiver(payload.id(), (client, connection, buf, sender) -> {
            final T message;
            try {
                message = payload.decode(buf);
            } catch (RuntimeException invalid) {
                QShopMod.LOGGER.debug("Ignoring invalid Q-Shop packet {}", payload.id());
                return;
            }
            client.execute(() -> {
                if (client.getConnection() == connection && connection.isAcceptingMessages()) {
                    handler.accept(message);
                }
            });
        });
    }

    public static boolean sendToServer(Object message) {
        var payload = QShopNetwork.serverboundPayload(message);
        if (Minecraft.getInstance().getConnection() == null || !ClientPlayNetworking.canSend(payload.id())) {
            return false;
        }
        final FriendlyByteBuf buf;
        try {
            buf = payload.encode(message);
        } catch (RuntimeException invalid) {
            QShopMod.LOGGER.debug("Could not encode Q-Shop packet {}", payload.id(), invalid);
            showTooLarge();
            return false;
        }
        if (buf.readableBytes() > MAX_SERVERBOUND_BYTES) {
            buf.release();
            showTooLarge();
            return false;
        }
        ClientPlayNetworking.send(payload.id(), buf);
        return true;
    }

    private static void showTooLarge() {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            com.qshop.notice.QShopLocalNotices.show(Component.translatableWithFallback("qshop.msg.packet_too_large",
                    "Could not send this shop edit. Reduce the item data or text and try again."), player::sendSystemMessage);
        }
    }
}

package com.qshop.net;

import com.qshop.QShopMod;
import com.qshop.api.CurrencyService;
import com.qshop.net.jei.JeiCatalogNetwork;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ClientboundPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** Typed Fabric play payloads and an explicit, fail-closed login handshake. */
public final class QShopNetwork {
    public static final int PROTOCOL_VERSION = 10;
    public static final Identifier LOGIN_CHANNEL =
            Identifier.fromNamespaceAndPath(QShopMod.MODID, "fabric_protocol");
    private static final Map<ServerLoginPacketListenerImpl, CompletableFuture<Void>> PENDING_LOGINS =
            new ConcurrentHashMap<>();
    private static final WalletSyncReadiness<ServerGamePacketListenerImpl> WALLET_READY = new WalletSyncReadiness<>();

    private QShopNetwork() {}

    public static void init() {
        ServerLoginNetworking.registerGlobalReceiver(LOGIN_CHANNEL, (server, handler, understood, buf, ignored, sender) -> {
            var gate = PENDING_LOGINS.remove(handler);
            if (gate == null) return;
            if (understood && isCompatibleProtocol(buf)) {
                gate.complete(null);
            } else {
                server.execute(() -> {
                    try {
                        handler.disconnect(Component.literal("A matching QShop for this Fabric version is required (protocol "
                                + PROTOCOL_VERSION + ")."));
                    } finally {
                        gate.complete(null);
                    }
                });
            }
        });
        ServerLoginConnectionEvents.QUERY_START.register((handler, server, sender, synchronizer) -> {
            var gate = new CompletableFuture<Void>();
            synchronizer.waitFor(gate);
            PENDING_LOGINS.put(handler, gate);
            sender.sendPacket(LOGIN_CHANNEL, protocolPayload());
        });
        ServerLoginConnectionEvents.DISCONNECT.register((handler, server) -> {
            var gate = PENDING_LOGINS.remove(handler);
            if (gate != null) gate.complete(null);
        });

        PayloadTypeRegistry.clientboundPlay().register(OpenShopPacket.TYPE, OpenShopPacket.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncWalletPacket.TYPE, SyncWalletPacket.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TradeSuccessPacket.TYPE, TradeSuccessPacket.STREAM_CODEC);
        register(TradePacket.TYPE, TradePacket.STREAM_CODEC, TradePacket::handle);
        register(LinkedMarketViewClosedPacket.TYPE, LinkedMarketViewClosedPacket.STREAM_CODEC, LinkedMarketViewClosedPacket::handle);
        register(EditShopPacket.TYPE, EditShopPacket.STREAM_CODEC, EditShopPacket::handle);
        register(AddEntryPacket.TYPE, AddEntryPacket.STREAM_CODEC, AddEntryPacket::handle);
        register(RemoveEntryPacket.TYPE, RemoveEntryPacket.STREAM_CODEC, RemoveEntryPacket::handle);
        register(ReorderEntryPacket.TYPE, ReorderEntryPacket.STREAM_CODEC, ReorderEntryPacket::handle);
        register(CopyEntryPacket.TYPE, CopyEntryPacket.STREAM_CODEC, CopyEntryPacket::handle);
        register(SwapEntryPacket.TYPE, SwapEntryPacket.STREAM_CODEC, SwapEntryPacket::handle);
        register(AddTabPacket.TYPE, AddTabPacket.STREAM_CODEC, AddTabPacket::handle);
        register(EditTabPacket.TYPE, EditTabPacket.STREAM_CODEC, EditTabPacket::handle);
        register(RemoveTabPacket.TYPE, RemoveTabPacket.STREAM_CODEC, RemoveTabPacket::handle);
        register(MoveTabPacket.TYPE, MoveTabPacket.STREAM_CODEC, MoveTabPacket::handle);
        register(EditShopInfoPacket.TYPE, EditShopInfoPacket.STREAM_CODEC, EditShopInfoPacket::handle);
        register(ResetDynamicVolumePacket.TYPE, ResetDynamicVolumePacket.STREAM_CODEC, ResetDynamicVolumePacket::handle);
        JeiCatalogNetwork.register();

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (current(handler) && WALLET_READY.joined(handler,
                    ServerPlayNetworking.canSend(handler.player, SyncWalletPacket.TYPE))) {
                CurrencyService.INSTANCE.onPlayerJoin(handler.player);
            }
        });
        ClientboundPlayChannelEvents.REGISTER.register((handler, sender, server, channels) -> {
            if (channels.contains(SyncWalletPacket.TYPE.id())) server.execute(() -> {
                if (current(handler) && WALLET_READY.advertised(handler)) {
                    CurrencyService.INSTANCE.onPlayerJoin(handler.player);
                }
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WALLET_READY.disconnected(handler));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> WALLET_READY.stopped());
    }

    private static <T extends CustomPacketPayload> void register(
            CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler) {
        PayloadTypeRegistry.serverboundPlay().register(type, codec);
        ServerPlayNetworking.registerGlobalReceiver(type, (packet, context) -> {
            ServerPlayer player = context.player();
            if (current(player.connection)) handler.accept(packet, player);
        });
    }

    private static boolean current(ServerGamePacketListenerImpl handler) {
        return handler != null && handler.player.connection == handler && handler.isAcceptingMessages();
    }

    public static FriendlyByteBuf protocolPayload() {
        var buf = new FriendlyByteBuf(Unpooled.buffer(Integer.BYTES));
        buf.writeInt(PROTOCOL_VERSION);
        return buf;
    }

    public static boolean isCompatibleProtocol(FriendlyByteBuf buf) {
        return buf != null && buf.readableBytes() == Integer.BYTES
                && buf.getInt(buf.readerIndex()) == PROTOCOL_VERSION;
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (player != null && current(player.connection) && ServerPlayNetworking.canSend(player, payload.type())) {
            ServerPlayNetworking.send(player, payload);
        }
    }
}

package com.qshop.net;

import com.qshop.QShopMod;
import com.qshop.api.CurrencyService;
import com.qshop.net.jei.JeiCatalogNetwork;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.S2CPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Fabric 1.20.1 login and play transport. Client-only calls live in QShopClient. */
public final class QShopNetwork {
    static final int PROTOCOL_VERSION = 7;
    public static final ResourceLocation LOGIN_CHANNEL = new ResourceLocation(QShopMod.MODID, "fabric_protocol");

    public static final Payload<OpenShopPacket> OPEN_SHOP =
            payload(0, OpenShopPacket.class, OpenShopPacket::encode, OpenShopPacket::decode);
    public static final Payload<SyncWalletPacket> SYNC_WALLET =
            payload(3, SyncWalletPacket.class, SyncWalletPacket::encode, SyncWalletPacket::decode);
    public static final Payload<TradeSuccessPacket> TRADE_SUCCESS =
            payload(4, TradeSuccessPacket.class, TradeSuccessPacket::encode, TradeSuccessPacket::decode);

    private static final List<Payload<?>> CLIENTBOUND = List.of(OPEN_SHOP, SYNC_WALLET, TRADE_SUCCESS);
    private static final List<ServerPayload<?>> SERVERBOUND = List.of(
            serverPayload(1, TradePacket.class, TradePacket::encode, TradePacket::decode, TradePacket::handle),
            serverPayload(2, EditShopPacket.class, EditShopPacket::encode, EditShopPacket::decode, EditShopPacket::handle),
            serverPayload(5, AddEntryPacket.class, AddEntryPacket::encode, AddEntryPacket::decode, AddEntryPacket::handle),
            serverPayload(6, RemoveEntryPacket.class, RemoveEntryPacket::encode, RemoveEntryPacket::decode, RemoveEntryPacket::handle),
            serverPayload(7, ReorderEntryPacket.class, ReorderEntryPacket::encode, ReorderEntryPacket::decode, ReorderEntryPacket::handle),
            serverPayload(8, CopyEntryPacket.class, CopyEntryPacket::encode, CopyEntryPacket::decode, CopyEntryPacket::handle),
            serverPayload(9, SwapEntryPacket.class, SwapEntryPacket::encode, SwapEntryPacket::decode, SwapEntryPacket::handle),
            serverPayload(10, AddTabPacket.class, AddTabPacket::encode, AddTabPacket::decode, AddTabPacket::handle),
            serverPayload(11, EditTabPacket.class, EditTabPacket::encode, EditTabPacket::decode, EditTabPacket::handle),
            serverPayload(12, RemoveTabPacket.class, RemoveTabPacket::encode, RemoveTabPacket::decode, RemoveTabPacket::handle),
            serverPayload(13, MoveTabPacket.class, MoveTabPacket::encode, MoveTabPacket::decode, MoveTabPacket::handle),
            serverPayload(14, EditShopInfoPacket.class, EditShopInfoPacket::encode, EditShopInfoPacket::decode, EditShopInfoPacket::handle),
            serverPayload(15, ResetDynamicVolumePacket.class, ResetDynamicVolumePacket::encode, ResetDynamicVolumePacket::decode, ResetDynamicVolumePacket::handle),
            serverPayload(16, LinkedMarketViewClosedPacket.class, LinkedMarketViewClosedPacket::encode, LinkedMarketViewClosedPacket::decode, LinkedMarketViewClosedPacket::handle)
    );

    private static final Map<ServerLoginPacketListenerImpl, CompletableFuture<Void>> PENDING_LOGINS = new ConcurrentHashMap<>();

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
                        handler.disconnect(Component.literal("This server requires Q-Shop for Fabric (protocol " + PROTOCOL_VERSION + ")."));
                    } finally {
                        gate.complete(null);
                    }
                });
            }
        });
        ServerLoginConnectionEvents.QUERY_START.register((handler, server, sender, synchronizer) -> {
            // Install before sending: the networking API can clear its own pending query
            // immediately before dispatching the received answer on a different thread.
            var gate = new CompletableFuture<Void>();
            synchronizer.waitFor(gate);
            PENDING_LOGINS.put(handler, gate);
            sender.sendPacket(LOGIN_CHANNEL, protocolPayload());
        });
        ServerLoginConnectionEvents.DISCONNECT.register((handler, server) -> PENDING_LOGINS.remove(handler));

        SERVERBOUND.forEach(QShopNetwork::registerServerbound);
        JeiCatalogNetwork.register();
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (isCurrent(handler) && WALLET_READY.joined(handler,
                    ServerPlayNetworking.canSend(handler.player, SYNC_WALLET.id()))) {
                CurrencyService.INSTANCE.onPlayerJoin(handler.player);
            }
        });
        // Fabric 1.20.1 can replay pending channel advertisements inside the
        // ServerPlayNetworkAddon constructor, before canSend can access the addon.
        // JOIN already sees those channels. Only a later advertisement on the
        // same, actually joined connection may trigger an initial wallet send.
        S2CPlayChannelEvents.REGISTER.register((handler, sender, server, channels) -> {
            if (channels.contains(SYNC_WALLET.id()) && isCurrent(handler) && WALLET_READY.advertised(handler)) {
                CurrencyService.INSTANCE.onPlayerJoin(handler.player);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WALLET_READY.disconnected(handler));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> WALLET_READY.stopped());
    }

    private static boolean isCurrent(ServerGamePacketListenerImpl handler) {
        return handler.isAcceptingMessages() && handler.player.connection == handler;
    }

    public static FriendlyByteBuf protocolPayload() {
        var buf = PacketByteBufs.create();
        buf.writeInt(PROTOCOL_VERSION);
        return buf;
    }

    public static boolean isCompatibleProtocol(FriendlyByteBuf buf) {
        return buf.readableBytes() == Integer.BYTES && buf.getInt(buf.readerIndex()) == PROTOCOL_VERSION;
    }

    private static <T> Payload<T> payload(int slot, Class<T> type,
                                          BiConsumer<T, FriendlyByteBuf> writer,
                                          Function<FriendlyByteBuf, T> reader) {
        return new Payload<>(new ResourceLocation(QShopMod.MODID, "fabric/v" + PROTOCOL_VERSION + "/" + slot),
                type, writer, reader);
    }

    private static <T> ServerPayload<T> serverPayload(int slot, Class<T> type,
                                                       BiConsumer<T, FriendlyByteBuf> writer,
                                                       Function<FriendlyByteBuf, T> reader,
                                                       BiConsumer<T, ServerPlayer> handler) {
        return new ServerPayload<>(payload(slot, type, writer, reader), handler);
    }

    private static <T> void registerServerbound(ServerPayload<T> serverPayload) {
        var payload = serverPayload.codec();
        ServerPlayNetworking.registerGlobalReceiver(payload.id(), (server, player, handler, buf, sender) -> {
            final T message;
            try {
                message = payload.decode(buf);
            } catch (RuntimeException invalid) {
                QShopMod.LOGGER.debug("Ignoring invalid Q-Shop packet {}", payload.id());
                return;
            }
            server.execute(() -> {
                if (handler.isAcceptingMessages() && handler.player == player && !player.isRemoved()) {
                    serverPayload.handler().accept(message, player);
                }
            });
        });
    }

    public static void sendToPlayer(ServerPlayer player, Object message) {
        var payload = find(CLIENTBOUND, message);
        if (ServerPlayNetworking.canSend(player, payload.id())) {
            ServerPlayNetworking.send(player, payload.id(), payload.encode(message));
        }
    }

    static List<Payload<?>> clientboundPayloads() {
        return CLIENTBOUND;
    }

    static List<Payload<?>> serverboundPayloads() {
        return SERVERBOUND.stream().<Payload<?>>map(ServerPayload::codec).toList();
    }

    public static Payload<?> serverboundPayload(Object message) {
        for (var serverPayload : SERVERBOUND) {
            if (serverPayload.codec().type() == message.getClass()) return serverPayload.codec();
        }
        throw new IllegalArgumentException("Unknown serverbound Q-Shop payload: " + message.getClass().getName());
    }

    private static Payload<?> find(List<Payload<?>> payloads, Object message) {
        for (var payload : payloads) {
            if (payload.type() == message.getClass()) return payload;
        }
        throw new IllegalArgumentException("Unknown clientbound Q-Shop payload: " + message.getClass().getName());
    }

    public record Payload<T>(ResourceLocation id, Class<T> type, BiConsumer<T, FriendlyByteBuf> writer,
                             Function<FriendlyByteBuf, T> reader) {
        public FriendlyByteBuf encode(Object message) {
            FriendlyByteBuf result = PacketByteBufs.create();
            try {
                writer.accept(type.cast(message), result);
                return result;
            } catch (RuntimeException ex) {
                result.release();
                throw ex;
            }
        }

        public T decode(FriendlyByteBuf buf) {
            T message = reader.apply(buf);
            if (buf.isReadable()) throw new IllegalArgumentException("Trailing bytes in Q-Shop payload");
            return message;
        }
    }

    private record ServerPayload<T>(Payload<T> codec, BiConsumer<T, ServerPlayer> handler) {}
}

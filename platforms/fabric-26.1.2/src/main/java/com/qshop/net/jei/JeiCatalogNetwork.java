package com.qshop.net.jei;

import com.qshop.QShopMod;
import com.qshop.net.OpenShopPacket;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.util.WeakHashMap;

/** Optional typed catalog transport. The server never exports views to an unadvertised channel. */
public final class JeiCatalogNetwork {
    static final JeiCatalogProtocol VERSION = JeiCatalogProtocol.V2;
    private static final WeakHashMap<ServerGamePacketListenerImpl, Ingress> INGRESS = new WeakHashMap<>();

    private JeiCatalogNetwork() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String operation) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(QShopMod.MODID, "fabric/jei/v3/" + operation));
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(CatalogRequest.TYPE, CatalogRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(FocusRequest.TYPE, FocusRequest.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SnapshotResult.TYPE, SnapshotResult.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FocusResult.TYPE, FocusResult.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(CatalogRequest.TYPE, (packet, context) -> {
            ServerPlayer player = context.player();
            ServerGamePacketListenerImpl handler = player.connection;
            if (packet.request > 0 && packet.revision >= 0 && current(player, handler, VERSION) && admit(handler, false)) {
                JeiCatalogService.catalog(player, handler, VERSION, packet.request, packet.revision);
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(FocusRequest.TYPE, (packet, context) -> {
            ServerPlayer player = context.player();
            ServerGamePacketListenerImpl handler = player.connection;
            if (packet.request > 0 && packet.revision > 0 && current(player, handler, VERSION) && admit(handler, true)) {
                JeiCatalogService.open(player, handler, VERSION, packet.request, packet.revision, packet.ref);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            JeiCatalogService.disconnected(handler);
            INGRESS.remove(handler);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            JeiCatalogService.stopped();
            INGRESS.clear();
        });
    }

    static boolean current(ServerPlayer player, ServerGamePacketListenerImpl handler, JeiCatalogProtocol protocol) {
        return protocol == VERSION && player != null && !player.isRemoved() && handler != null
                && player.connection == handler && handler.player == player && handler.isAcceptingMessages()
                && ServerPlayNetworking.canSend(player, SnapshotResult.TYPE)
                && ServerPlayNetworking.canSend(player, FocusResult.TYPE);
    }

    static void sendSnapshot(ServerPlayer player, ServerGamePacketListenerImpl handler, JeiCatalogProtocol protocol,
                             long request, JeiCatalogSnapshot snapshot) {
        if (current(player, handler, protocol)) ServerPlayNetworking.send(player, new SnapshotResult(request, snapshot));
    }

    static void sendFocus(ServerPlayer player, ServerGamePacketListenerImpl handler, JeiCatalogProtocol protocol,
                          long request, StableEntryRef ref, OpenShopPacket shop) {
        if (!current(player, handler, protocol)) return;
        // Apply the existing optional-open size ceiling before selecting the packet, not to the base shop.
        try {
            byte[] data = JeiCatalogCodec.encodeOpen(shop, player.registryAccess());
            ServerPlayNetworking.send(player, new FocusResult(request, ref, data));
        } catch (RuntimeException invalid) {
            QShopMod.LOGGER.debug("Could not encode optional shop focus", invalid);
        }
    }

    public record CatalogRequest(long request, long revision) implements CustomPacketPayload {
        public static final Type<CatalogRequest> TYPE = JeiCatalogNetwork.type("catalog_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, CatalogRequest> CODEC = StreamCodec.of(
                (buf, packet) -> { buf.writeLong(packet.request); buf.writeLong(packet.revision); },
                buf -> new CatalogRequest(buf.readLong(), buf.readLong()));
        @Override public Type<CatalogRequest> type() { return TYPE; }
    }

    public record FocusRequest(long request, long revision, StableEntryRef ref) implements CustomPacketPayload {
        public static final Type<FocusRequest> TYPE = JeiCatalogNetwork.type("focus_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, FocusRequest> CODEC = StreamCodec.of(
                (buf, packet) -> { buf.writeLong(packet.request); buf.writeLong(packet.revision); JeiCatalogCodec.writeRef(buf, packet.ref); },
                buf -> new FocusRequest(buf.readLong(), buf.readLong(), JeiCatalogCodec.readRef(buf)));
        @Override public Type<FocusRequest> type() { return TYPE; }
    }

    public record SnapshotResult(long requestId, JeiCatalogSnapshot snapshot) implements CustomPacketPayload {
        public static final Type<SnapshotResult> TYPE = JeiCatalogNetwork.type("catalog_result");
        public static final StreamCodec<RegistryFriendlyByteBuf, SnapshotResult> CODEC = StreamCodec.of(
                (buf, packet) -> { buf.writeLong(packet.requestId); JeiCatalogCodec.writeSnapshot(packet.snapshot, buf, VERSION); },
                buf -> new SnapshotResult(buf.readLong(), JeiCatalogCodec.readSnapshot(buf, VERSION)));
        @Override public Type<SnapshotResult> type() { return TYPE; }
    }

    public record FocusResult(long requestId, StableEntryRef ref, byte[] data) implements CustomPacketPayload {
        public static final Type<FocusResult> TYPE = JeiCatalogNetwork.type("focus_result");
        public static final StreamCodec<RegistryFriendlyByteBuf, FocusResult> CODEC = StreamCodec.of(
                (buf, packet) -> { buf.writeLong(packet.requestId); JeiCatalogCodec.writeRef(buf, packet.ref); buf.writeByteArray(packet.data); },
                buf -> new FocusResult(buf.readLong(), JeiCatalogCodec.readRef(buf), buf.readByteArray(JeiCatalogCodec.MAX_OPEN_BYTES)));
        @Override public Type<FocusResult> type() { return TYPE; }
        public JeiOpenFocus decode(net.minecraft.core.RegistryAccess registries) {
            return new JeiOpenFocus(requestId, ref, JeiCatalogCodec.decodeOpen(data, registries));
        }
    }

    private static boolean admit(ServerGamePacketListenerImpl handler, boolean opening) {
        return INGRESS.computeIfAbsent(handler, ignored -> new Ingress()).permit(opening, System.nanoTime());
    }

    static final class Ingress {
        private static final long CATALOG_GAP = 4_000_000_000L;
        private static final long OPEN_GAP = 750_000_000L;
        private boolean sentCatalog;
        private boolean sentOpen;
        private long lastCatalog;
        private long lastOpen;

        boolean permit(boolean opening, long now) {
            if (opening) {
                if (sentOpen && now - lastOpen < OPEN_GAP) return false;
                sentOpen = true;
                lastOpen = now;
            } else {
                if (sentCatalog && now - lastCatalog < CATALOG_GAP) return false;
                sentCatalog = true;
                lastCatalog = now;
            }
            return true;
        }
    }
}

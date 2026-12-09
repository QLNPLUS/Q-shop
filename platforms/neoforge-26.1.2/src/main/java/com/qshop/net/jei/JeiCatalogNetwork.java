package com.qshop.net.jei;

import com.qshop.QShopMod;
import com.qshop.net.OpenShopPacket;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Optional NeoForge play payloads. Production registration has no JEI or physical-client linkage. */
public final class JeiCatalogNetwork {
    private static final Wire V1 = new Wire(JeiCatalogProtocol.V1);
    private static final Wire V2 = new Wire(JeiCatalogProtocol.V2);
    private static final WeakHashMap<Connection, Ingress> INGRESS = new WeakHashMap<>();

    private static Supplier<Connection> activeConnection = () -> null;
    private static Consumer<CustomPacketPayload> clientSend = packet -> {};
    private static BiConsumer<Connection, JeiCatalogSnapshot> snapshots = (connection, value) -> {};
    private static BiConsumer<Connection, JeiOpenFocus> openings = (connection, value) -> {};
    private static Connection clientConnection;
    private static Wire clientWire;
    private static long clientRevision;
    private static long pendingCatalogRequest;
    private static long nextClientRequest;

    private JeiCatalogNetwork() {}

    private static Wire preferred(Connection connection) {
        if (connection == null || !connection.isConnected()) return null;
        if (V2.available(connection)) return V2;
        return V1.available(connection) ? V1 : null;
    }

    private record Wire(JeiCatalogProtocol protocol, CustomPacketPayload.Type<CatalogRequest> catalogRequest,
                        CustomPacketPayload.Type<CatalogResponse> catalogResponse,
                        CustomPacketPayload.Type<OpenRequest> openRequest,
                        CustomPacketPayload.Type<OpenResponse> openResponse) {
        Wire(JeiCatalogProtocol protocol) {
            this(protocol, type(protocol, "request"), type(protocol, "response"),
                    type(protocol, "open"), type(protocol, "focus"));
        }

        private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(JeiCatalogProtocol protocol, String suffix) {
            return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(QShopMod.MODID, protocol.path + "/" + suffix));
        }

        boolean available(Connection connection) {
            // Partial optional negotiation is not enough. Never send on a missing endpoint.
            return supported(connection, catalogRequest) && supported(connection, catalogResponse)
                    && supported(connection, openRequest) && supported(connection, openResponse);
        }

        private static boolean supported(Connection connection, CustomPacketPayload.Type<?> type) {
            return NetworkRegistry.hasChannel(connection, ConnectionProtocol.PLAY, type.id());
        }

        void register(RegisterPayloadHandlersEvent event) {
            var registrar = event.registrar(protocol.wireVersion).optional().executesOn(HandlerThread.NETWORK);
            registrar.playToServer(catalogRequest, CustomPacketPayload.codec(CatalogRequest::write,
                    b -> new CatalogRequest(this, b.readLong(), b.readLong())), JeiCatalogNetwork::handleCatalog);
            registrar.playToClient(catalogResponse, CustomPacketPayload.codec(CatalogResponse::write,
                    b -> new CatalogResponse(this, b.readLong(), JeiCatalogCodec.readSnapshot(b, protocol))),
                    JeiCatalogNetwork::handleSnapshot);
            registrar.playToServer(openRequest, CustomPacketPayload.codec(OpenRequest::write,
                    b -> new OpenRequest(this, b.readLong(), b.readLong(), JeiCatalogCodec.readRef(b))),
                    JeiCatalogNetwork::handleOpen);
            registrar.playToClient(openResponse, CustomPacketPayload.codec(OpenResponse::write,
                    b -> new OpenResponse(this, b.readLong(), JeiCatalogCodec.readRef(b),
                            b.readByteArray(JeiCatalogCodec.MAX_OPEN_BYTES))), JeiCatalogNetwork::handleFocus);
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        V1.register(event);
        V2.register(event);
    }

    /** Installed only by the optional physical-client plugin, never by a dedicated server. */
    public static void registerClient(Supplier<Connection> connection, Consumer<CustomPacketPayload> send,
                                      BiConsumer<Connection, JeiCatalogSnapshot> onSnapshot,
                                      BiConsumer<Connection, JeiOpenFocus> onOpen) {
        activeConnection = Objects.requireNonNull(connection);
        clientSend = Objects.requireNonNull(send);
        snapshots = Objects.requireNonNull(onSnapshot);
        openings = Objects.requireNonNull(onOpen);
    }

    public static void resetClient(Connection expected) {
        if (expected == null || expected == clientConnection) {
            clientConnection = null;
            clientWire = null;
            clientRevision = 0L;
            pendingCatalogRequest = 0L;
        }
    }

    public static void requestCatalog() {
        Wire wire = checkedActiveClient();
        if (wire == null) return;
        pendingCatalogRequest = newClientRequest();
        clientSend.accept(new CatalogRequest(wire, pendingCatalogRequest, clientRevision));
    }

    /** Returns zero if the current connection has no usable negotiated snapshot. */
    public static long requestOpen(StableEntryRef ref) {
        Wire wire = checkedActiveClient();
        if (ref == null || wire == null || clientRevision == 0L) return 0L;
        long request = newClientRequest();
        clientSend.accept(new OpenRequest(wire, request, clientRevision, ref));
        return request;
    }

    private static Wire checkedActiveClient() {
        Connection connection = activeConnection.get();
        Wire wire = preferred(connection);
        if (connection != clientConnection || wire != clientWire) {
            resetClient(null);
            clientConnection = connection;
            clientWire = wire;
        }
        return wire;
    }

    private static long newClientRequest() {
        if (++nextClientRequest <= 0L) nextClientRequest = 1L;
        return nextClientRequest;
    }

    static boolean current(ServerPlayer player, Connection connection, JeiCatalogProtocol protocol) {
        Wire wire = preferred(connection);
        return wire != null && wire.protocol == protocol && player != null && player.connection != null
                && player.connection.getConnection() == connection;
    }

    static void sendSnapshot(ServerPlayer player, Connection connection, JeiCatalogProtocol protocol,
                             long request, JeiCatalogSnapshot snapshot) {
        Wire wire = preferred(connection);
        if (wire != null && current(player, connection, protocol)) {
            PacketDistributor.sendToPlayer(player, new CatalogResponse(wire, request, snapshot));
        }
    }

    static void sendFocus(ServerPlayer player, Connection connection, JeiCatalogProtocol protocol,
                          long request, StableEntryRef ref, OpenShopPacket shop) {
        Wire wire = preferred(connection);
        if (wire == null || !current(player, connection, protocol)) return;
        byte[] normalView;
        try {
            normalView = JeiCatalogCodec.encodeOpen(shop, player.registryAccess());
        } catch (RuntimeException unrepresentable) {
            // Optional navigation must not send an oversized or unrepresentable native view.
            return;
        }
        PacketDistributor.sendToPlayer(player, new OpenResponse(wire, request, ref, normalView));
    }

    static synchronized void release(Connection connection) {
        if (connection != null) INGRESS.remove(connection);
    }

    static synchronized void releaseAll() {
        INGRESS.clear();
    }

    private static synchronized boolean admit(Connection connection, Wire wire, boolean opening) {
        return preferred(connection) == wire
                && INGRESS.computeIfAbsent(connection, ignored -> new Ingress()).permit(opening, System.nanoTime());
    }

    /** Rate-limit before queuing server work; both optional versions share the same buckets. */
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

    private static void handleCatalog(CatalogRequest p, IPayloadContext context) {
        Connection connection = context.connection();
        if (context.flow() != PacketFlow.SERVERBOUND || !p.valid() || !admit(connection, p.wire, false)) return;
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                JeiCatalogService.catalog(player, connection, p.wire.protocol, p.requestId, p.knownRevision);
            }
        });
    }

    private static void handleOpen(OpenRequest p, IPayloadContext context) {
        Connection connection = context.connection();
        if (context.flow() != PacketFlow.SERVERBOUND || !p.valid() || !admit(connection, p.wire, true)) return;
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                JeiCatalogService.open(player, connection, p.wire.protocol, p.requestId, p.revision, p.ref);
            }
        });
    }

    private static boolean activeOn(Connection connection, Wire wire) {
        return activeConnection.get() == connection && clientConnection == connection
                && clientWire == wire && preferred(connection) == wire;
    }

    private static void handleSnapshot(CatalogResponse p, IPayloadContext context) {
        if (context.flow() != PacketFlow.CLIENTBOUND) return;
        Connection connection = context.connection();
        context.enqueueWork(() -> {
            if (!activeOn(connection, p.wire) || p.requestId != pendingCatalogRequest) return;
            pendingCatalogRequest = 0L;
            clientRevision = p.snapshot.revision();
            snapshots.accept(connection, p.snapshot);
        });
    }

    private static void handleFocus(OpenResponse p, IPayloadContext context) {
        if (context.flow() != PacketFlow.CLIENTBOUND) return;
        Connection connection = context.connection();
        context.enqueueWork(() -> {
            if (!activeOn(connection, p.wire) || p.requestId <= 0) return;
            JeiOpenFocus response;
            try {
                response = new JeiOpenFocus(p.requestId, p.ref,
                        JeiCatalogCodec.decodeOpen(p.payload, context.player().registryAccess()));
            } catch (RuntimeException invalid) {
                return;
            }
            openings.accept(connection, response);
        });
    }

    private record CatalogRequest(Wire wire, long requestId, long knownRevision) implements CustomPacketPayload {
        @Override public Type<CatalogRequest> type() { return wire.catalogRequest; }
        boolean valid() { return requestId > 0 && knownRevision >= 0; }
        void write(FriendlyByteBuf b) { b.writeLong(requestId); b.writeLong(knownRevision); }
    }

    private record CatalogResponse(Wire wire, long requestId, JeiCatalogSnapshot snapshot) implements CustomPacketPayload {
        @Override public Type<CatalogResponse> type() { return wire.catalogResponse; }
        void write(FriendlyByteBuf b) {
            b.writeLong(requestId);
            JeiCatalogCodec.writeSnapshot(snapshot, b, wire.protocol);
        }
    }

    private record OpenRequest(Wire wire, long requestId, long revision, StableEntryRef ref) implements CustomPacketPayload {
        @Override public Type<OpenRequest> type() { return wire.openRequest; }
        boolean valid() { return requestId > 0 && revision > 0; }
        void write(FriendlyByteBuf b) {
            b.writeLong(requestId);
            b.writeLong(revision);
            JeiCatalogCodec.writeRef(b, ref);
        }
    }

    private record OpenResponse(Wire wire, long requestId, StableEntryRef ref, byte[] payload) implements CustomPacketPayload {
        @Override public Type<OpenResponse> type() { return wire.openResponse; }
        void write(FriendlyByteBuf b) {
            b.writeLong(requestId);
            JeiCatalogCodec.writeRef(b, ref);
            b.writeByteArray(payload);
        }
    }
}

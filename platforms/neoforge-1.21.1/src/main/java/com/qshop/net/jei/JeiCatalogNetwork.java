package com.qshop.net.jei;

import com.qshop.QShopMod;
import com.qshop.net.OpenShopPacket;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;

import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;

/** Separately negotiated optional NeoForge play payloads. No JEI class appears in common code. */
public final class JeiCatalogNetwork {
    private static final Endpoint V1 = new Endpoint(JeiCatalogProtocol.V1);
    private static final Endpoint V2 = new Endpoint(JeiCatalogProtocol.V2);
    private static final WeakHashMap<Connection, Ingress> INGRESS = new WeakHashMap<>();

    private static BiConsumer<Connection, JeiCatalogSnapshot> snapshots = (connection, value) -> {};
    private static BiConsumer<Connection, JeiOpenFocus> openings = (connection, value) -> {};
    private static Connection clientConnection;
    private static JeiCatalogProtocol clientProtocol;
    private static long clientRevision;
    private static long pendingCatalogRequest;
    private static long nextClientRequest;

    private JeiCatalogNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        register(event, V1);
        register(event, V2);
    }

    private static void register(RegisterPayloadHandlersEvent event, Endpoint endpoint) {
        JeiCatalogProtocol protocol = endpoint.protocol;
        var registrar = event.registrar(protocol.wireVersion).optional().executesOn(HandlerThread.NETWORK);
        registrar.playToServer(endpoint.catalogRequest, StreamCodec.ofMember(CatalogRequest::write,
                b -> new CatalogRequest(protocol, b.readLong(), b.readLong())), JeiCatalogNetwork::handleCatalog);
        registrar.playToClient(endpoint.catalogResponse, StreamCodec.ofMember(CatalogResponse::write,
                b -> new CatalogResponse(protocol, b.readLong(), JeiCatalogCodec.readSnapshot(b, protocol))),
                JeiCatalogNetwork::handleSnapshot);
        registrar.playToServer(endpoint.openRequest, StreamCodec.ofMember(OpenRequest::write,
                b -> new OpenRequest(protocol, b.readLong(), b.readLong(), JeiCatalogCodec.readRef(b))),
                JeiCatalogNetwork::handleOpen);
        registrar.playToClient(endpoint.openResponse, StreamCodec.ofMember(OpenResponse::write,
                (RegistryFriendlyByteBuf b) -> new OpenResponse(protocol, b.readLong(), JeiCatalogCodec.readRef(b),
                        b.readByteArray(JeiCatalogCodec.MAX_OPEN_BYTES), b.registryAccess())), JeiCatalogNetwork::handleFocus);
    }

    private static final class Endpoint {
        final JeiCatalogProtocol protocol;
        final CustomPacketPayload.Type<CatalogRequest> catalogRequest;
        final CustomPacketPayload.Type<CatalogResponse> catalogResponse;
        final CustomPacketPayload.Type<OpenRequest> openRequest;
        final CustomPacketPayload.Type<OpenResponse> openResponse;

        Endpoint(JeiCatalogProtocol protocol) {
            this.protocol = protocol;
            catalogRequest = type(protocol, "catalog_request");
            catalogResponse = type(protocol, "catalog_response");
            openRequest = type(protocol, "open_request");
            openResponse = type(protocol, "open_response");
        }

        private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(JeiCatalogProtocol protocol, String field) {
            return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(QShopMod.MODID, protocol.path + "/" + field));
        }

        boolean negotiated(NetworkPayloadSetup setup) {
            if (setup == null) return false;
            return available(setup, catalogRequest) && available(setup, catalogResponse)
                    && available(setup, openRequest) && available(setup, openResponse);
        }

        private boolean available(NetworkPayloadSetup setup, CustomPacketPayload.Type<?> type) {
            var channel = setup.getChannel(ConnectionProtocol.PLAY, type.id());
            return channel != null && protocol.wireVersion.equals(channel.chosenVersion());
        }
    }

    private static Endpoint endpoint(JeiCatalogProtocol protocol) {
        return protocol == JeiCatalogProtocol.V2 ? V2 : V1;
    }

    // Use only actual modded PLAY negotiation, not additional c:register/ad-hoc channels.
    static JeiCatalogProtocol preferred(NetworkPayloadSetup setup) {
        return JeiCatalogProtocol.select(V1.negotiated(setup), V2.negotiated(setup));
    }

    private static JeiCatalogProtocol preferred(Connection connection) {
        return connection != null && connection.isConnected() ? preferred(ChannelAttributes.getPayloadSetup(connection)) : null;
    }

    public static void registerClient(BiConsumer<Connection, JeiCatalogSnapshot> onSnapshot,
                                      BiConsumer<Connection, JeiOpenFocus> onOpen) {
        snapshots = Objects.requireNonNull(onSnapshot);
        openings = Objects.requireNonNull(onOpen);
    }

    public static void resetClient(Connection expected) {
        if (expected == null || expected == clientConnection) {
            clientConnection = null;
            clientProtocol = null;
            clientRevision = 0L;
            pendingCatalogRequest = 0L;
        }
    }

    public static void requestCatalog() {
        if (checkedActiveClient() == null) return;
        pendingCatalogRequest = newClientRequest();
        PacketDistributor.sendToServer(new CatalogRequest(clientProtocol, pendingCatalogRequest, clientRevision));
    }

    /** Returns zero unless the active connection has a negotiated catalog and a current revision. */
    public static long requestOpen(StableEntryRef ref) {
        if (ref == null || checkedActiveClient() == null || clientRevision == 0L) return 0L;
        long request = newClientRequest();
        PacketDistributor.sendToServer(new OpenRequest(clientProtocol, request, clientRevision, ref));
        return request;
    }

    private static Connection checkedActiveClient() {
        Connection c = activeClient();
        JeiCatalogProtocol protocol = preferred(c);
        if (c != clientConnection || protocol != clientProtocol) {
            resetClient(null);
            clientConnection = c;
            clientProtocol = protocol;
        }
        return protocol == null ? null : c;
    }

    private static Connection activeClient() {
        return FMLEnvironment.dist == Dist.CLIENT ? PhysicalClient.connection() : null;
    }

    private static final class PhysicalClient {
        private static Connection connection() {
            var listener = net.minecraft.client.Minecraft.getInstance().getConnection();
            return listener == null ? null : listener.getConnection();
        }
    }

    private static long newClientRequest() {
        if (++nextClientRequest <= 0L) nextClientRequest = 1L;
        return nextClientRequest;
    }

    static boolean current(ServerPlayer player, Connection connection, JeiCatalogProtocol protocol) {
        return protocol != null && player != null && player.connection != null
                && player.connection.getConnection() == connection && preferred(connection) == protocol;
    }

    static void sendSnapshot(ServerPlayer player, Connection connection, JeiCatalogProtocol protocol,
                             long request, JeiCatalogSnapshot snapshot) {
        if (current(player, connection, protocol)) {
            PacketDistributor.sendToPlayer(player, new CatalogResponse(protocol, request, snapshot));
        }
    }

    static void sendFocus(ServerPlayer player, Connection connection, JeiCatalogProtocol protocol,
                          long request, StableEntryRef ref, OpenShopPacket shop) {
        if (!current(player, connection, protocol)) return;
        byte[] normalView;
        try {
            normalView = JeiCatalogCodec.encodeOpen(shop, player.registryAccess());
        } catch (RuntimeException unrepresentable) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new OpenResponse(protocol, request, ref, normalView, null));
    }

    static synchronized void release(Connection connection) {
        if (connection != null) INGRESS.remove(connection);
    }

    static synchronized void releaseAll() {
        INGRESS.clear();
    }

    private static synchronized boolean admit(Connection connection, JeiCatalogProtocol protocol, boolean opening) {
        return preferred(connection) == protocol
                && INGRESS.computeIfAbsent(connection, ignored -> new Ingress()).permit(opening, System.nanoTime());
    }

    /** Checked on ingress before even a rejected operation; both protocol versions share these buckets. */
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

    private static void handleCatalog(CatalogRequest p, IPayloadContext c) {
        var connection = c.connection();
        if (p.valid() && admit(connection, p.protocol, false)) {
            c.enqueueWork(() -> {
                if (c.player() instanceof ServerPlayer player) {
                    JeiCatalogService.catalog(player, connection, p.protocol, p.requestId, p.knownRevision);
                }
            });
        }
    }

    private static void handleOpen(OpenRequest p, IPayloadContext c) {
        var connection = c.connection();
        if (p.valid() && admit(connection, p.protocol, true)) {
            c.enqueueWork(() -> {
                if (c.player() instanceof ServerPlayer player) {
                    JeiCatalogService.open(player, connection, p.protocol, p.requestId, p.revision, p.ref);
                }
            });
        }
    }

    private static boolean activeOn(Connection connection, JeiCatalogProtocol protocol) {
        return activeClient() == connection && clientConnection == connection
                && clientProtocol == protocol && preferred(connection) == protocol;
    }

    private static void handleSnapshot(CatalogResponse p, IPayloadContext c) {
        var connection = c.connection();
        c.enqueueWork(() -> {
            if (!activeOn(connection, p.protocol) || p.requestId != pendingCatalogRequest) return;
            pendingCatalogRequest = 0L;
            clientRevision = p.snapshot.revision();
            snapshots.accept(connection, p.snapshot);
        });
    }

    private static void handleFocus(OpenResponse p, IPayloadContext c) {
        var connection = c.connection();
        c.enqueueWork(() -> {
            if (!activeOn(connection, p.protocol) || p.requestId <= 0) return;
            JeiOpenFocus response;
            try {
                response = new JeiOpenFocus(p.requestId, p.ref, JeiCatalogCodec.decodeOpen(p.payload, p.registries));
            } catch (RuntimeException invalid) {
                return;
            }
            openings.accept(connection, response);
        });
    }

    private record CatalogRequest(JeiCatalogProtocol protocol, long requestId, long knownRevision) implements CustomPacketPayload {
        boolean valid() { return requestId > 0 && knownRevision >= 0; }
        @Override public Type<CatalogRequest> type() { return endpoint(protocol).catalogRequest; }
        void write(FriendlyByteBuf b) { b.writeLong(requestId); b.writeLong(knownRevision); }
    }

    private record CatalogResponse(JeiCatalogProtocol protocol, long requestId, JeiCatalogSnapshot snapshot) implements CustomPacketPayload {
        @Override public Type<CatalogResponse> type() { return endpoint(protocol).catalogResponse; }
        void write(FriendlyByteBuf b) {
            b.writeLong(requestId);
            JeiCatalogCodec.writeSnapshot(snapshot, b, protocol);
        }
    }

    private record OpenRequest(JeiCatalogProtocol protocol, long requestId, long revision, StableEntryRef ref) implements CustomPacketPayload {
        boolean valid() { return requestId > 0 && revision > 0; }
        @Override public Type<OpenRequest> type() { return endpoint(protocol).openRequest; }
        void write(FriendlyByteBuf b) {
            b.writeLong(requestId);
            b.writeLong(revision);
            JeiCatalogCodec.writeRef(b, ref);
        }
    }

    private record OpenResponse(JeiCatalogProtocol protocol, long requestId, StableEntryRef ref,
                                byte[] payload, RegistryAccess registries) implements CustomPacketPayload {
        @Override public Type<OpenResponse> type() { return endpoint(protocol).openResponse; }
        void write(FriendlyByteBuf b) {
            b.writeLong(requestId);
            JeiCatalogCodec.writeRef(b, ref);
            b.writeByteArray(payload);
        }
    }
}

package com.qshop.net.jei;

import com.qshop.QShopMod;
import com.qshop.net.OpenShopPacket;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** Optional Forge play channels. Neither registration nor server handling references JEI classes. */
public final class JeiCatalogNetwork {
    private static final SimpleChannel LEGACY = create(JeiCatalogProtocol.V1);
    private static final SimpleChannel DESCRIPTIONS = create(JeiCatalogProtocol.V2);
    private static final WeakHashMap<Connection, Ingress> INGRESS = new WeakHashMap<>();

    private static BiConsumer<Connection, JeiCatalogSnapshot> snapshots = (connection, value) -> {};
    private static BiConsumer<Connection, JeiOpenFocus> openings = (connection, value) -> {};
    private static Connection clientConnection;
    private static JeiCatalogProtocol clientProtocol;
    private static long clientRevision;
    private static long pendingCatalogRequest;
    private static long nextClientRequest;

    private JeiCatalogNetwork() {}

    private static SimpleChannel create(JeiCatalogProtocol protocol) {
        return NetworkRegistry.newSimpleChannel(new ResourceLocation(QShopMod.MODID, protocol.path),
                () -> protocol.wireVersion, protocol.accepts, protocol.accepts);
    }

    private static SimpleChannel channel(JeiCatalogProtocol protocol) {
        return protocol == JeiCatalogProtocol.V2 ? DESCRIPTIONS : LEGACY;
    }

    private static JeiCatalogProtocol preferred(Connection connection) {
        if (connection == null || !connection.isConnected()) return null;
        return JeiCatalogProtocol.select(LEGACY.isRemotePresent(connection), DESCRIPTIONS.isRemotePresent(connection));
    }

    public static void register() {
        register(JeiCatalogProtocol.V1);
        register(JeiCatalogProtocol.V2);
    }

    private static void register(JeiCatalogProtocol protocol) {
        SimpleChannel channel = channel(protocol);
        channel.registerMessage(0, CatalogRequest.class, CatalogRequest::write, CatalogRequest::read,
                (p, c) -> handleCatalog(protocol, p, c), Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(1, CatalogResponse.class,
                (p, b) -> CatalogResponse.write(p, b, protocol), b -> CatalogResponse.read(b, protocol),
                (p, c) -> handleSnapshot(protocol, p, c), Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(2, OpenRequest.class, OpenRequest::write, OpenRequest::read,
                (p, c) -> handleOpen(protocol, p, c), Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(3, OpenResponse.class, OpenResponse::write, OpenResponse::read,
                (p, c) -> handleFocus(protocol, p, c), Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    /** Invoked by the optional physical-client binding; deliberately no client work happens on registration. */
    public static void registerClient(BiConsumer<Connection, JeiCatalogSnapshot> onSnapshot,
                                      BiConsumer<Connection, JeiOpenFocus> onOpen) {
        snapshots = java.util.Objects.requireNonNull(onSnapshot);
        openings = java.util.Objects.requireNonNull(onOpen);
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
        JeiCatalogProtocol protocol = checkedActiveClient();
        if (protocol == null) return;
        pendingCatalogRequest = newClientRequest();
        channel(protocol).sendToServer(new CatalogRequest(pendingCatalogRequest, clientRevision));
    }

    /** Returns zero if the current connection has no usable negotiated snapshot. */
    public static long requestOpen(StableEntryRef ref) {
        JeiCatalogProtocol protocol = checkedActiveClient();
        if (ref == null || protocol == null || clientRevision == 0L) return 0L;
        long request = newClientRequest();
        channel(protocol).sendToServer(new OpenRequest(request, clientRevision, ref));
        return request;
    }

    private static JeiCatalogProtocol checkedActiveClient() {
        Connection connection = activeClient();
        JeiCatalogProtocol protocol = preferred(connection);
        if (connection != clientConnection || protocol != clientProtocol) {
            resetClient(null);
            clientConnection = connection;
            clientProtocol = protocol;
        }
        return protocol;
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
                && player.connection.connection == connection && preferred(connection) == protocol;
    }

    static void sendSnapshot(ServerPlayer player, Connection connection, JeiCatalogProtocol protocol,
                             long request, JeiCatalogSnapshot snapshot) {
        if (current(player, connection, protocol)) channel(protocol).send(PacketDistributor.PLAYER.with(() -> player),
                new CatalogResponse(request, snapshot));
    }

    static void sendFocus(ServerPlayer player, Connection connection, JeiCatalogProtocol protocol,
                          long request, StableEntryRef ref, OpenShopPacket shop) {
        if (!current(player, connection, protocol)) return;
        byte[] normalView;
        try {
            normalView = JeiCatalogCodec.encodeOpen(shop);
        } catch (RuntimeException unrepresentable) {
            // This optional shortcut must not send an oversize or unrepresentable normal view.
            return;
        }
        channel(protocol).send(PacketDistributor.PLAYER.with(() -> player), new OpenResponse(request, ref, normalView));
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

    /** Checked on ingress before even a rejected operation; both channels share these buckets. */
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

    private static void handleCatalog(JeiCatalogProtocol protocol, CatalogRequest p, Supplier<NetworkEvent.Context> cSupplier) {
        NetworkEvent.Context c = cSupplier.get();
        Connection connection = c.getNetworkManager();
        if (c.getDirection() == NetworkDirection.PLAY_TO_SERVER && p.valid() && admit(connection, protocol, false)) {
            c.enqueueWork(() -> JeiCatalogService.catalog(c.getSender(), connection, protocol, p.requestId, p.knownRevision));
        }
        c.setPacketHandled(true);
    }

    private static void handleOpen(JeiCatalogProtocol protocol, OpenRequest p, Supplier<NetworkEvent.Context> cSupplier) {
        NetworkEvent.Context c = cSupplier.get();
        Connection connection = c.getNetworkManager();
        if (c.getDirection() == NetworkDirection.PLAY_TO_SERVER && p.valid() && admit(connection, protocol, true)) {
            c.enqueueWork(() -> JeiCatalogService.open(c.getSender(), connection, protocol, p.requestId, p.revision, p.ref));
        }
        c.setPacketHandled(true);
    }

    private static boolean activeOn(Connection connection, JeiCatalogProtocol protocol) {
        return activeClient() == connection && clientConnection == connection
                && clientProtocol == protocol && preferred(connection) == protocol;
    }

    private static void handleSnapshot(JeiCatalogProtocol protocol, CatalogResponse p, Supplier<NetworkEvent.Context> cSupplier) {
        NetworkEvent.Context c = cSupplier.get();
        Connection connection = c.getNetworkManager();
        if (c.getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            c.enqueueWork(() -> {
                if (!activeOn(connection, protocol) || p.requestId != pendingCatalogRequest) return;
                pendingCatalogRequest = 0L;
                clientRevision = p.snapshot.revision();
                snapshots.accept(connection, p.snapshot);
            });
        }
        c.setPacketHandled(true);
    }

    private static void handleFocus(JeiCatalogProtocol protocol, OpenResponse p, Supplier<NetworkEvent.Context> cSupplier) {
        NetworkEvent.Context c = cSupplier.get();
        Connection connection = c.getNetworkManager();
        if (c.getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            c.enqueueWork(() -> {
                if (!activeOn(connection, protocol) || p.requestId <= 0) return;
                JeiOpenFocus response;
                try {
                    response = new JeiOpenFocus(p.requestId, p.ref, JeiCatalogCodec.decodeOpen(p.payload));
                } catch (RuntimeException invalid) {
                    return;
                }
                openings.accept(connection, response);
            });
        }
        c.setPacketHandled(true);
    }

    private record CatalogRequest(long requestId, long knownRevision) {
        boolean valid() { return requestId > 0 && knownRevision >= 0; }
        static void write(CatalogRequest p, FriendlyByteBuf b) { b.writeLong(p.requestId); b.writeLong(p.knownRevision); }
        static CatalogRequest read(FriendlyByteBuf b) { return new CatalogRequest(b.readLong(), b.readLong()); }
    }

    private record CatalogResponse(long requestId, JeiCatalogSnapshot snapshot) {
        static void write(CatalogResponse p, FriendlyByteBuf b, JeiCatalogProtocol protocol) {
            b.writeLong(p.requestId); JeiCatalogCodec.writeSnapshot(p.snapshot, b, protocol);
        }
        static CatalogResponse read(FriendlyByteBuf b, JeiCatalogProtocol protocol) {
            return new CatalogResponse(b.readLong(), JeiCatalogCodec.readSnapshot(b, protocol));
        }
    }

    private record OpenRequest(long requestId, long revision, StableEntryRef ref) {
        boolean valid() { return requestId > 0 && revision > 0; }
        static void write(OpenRequest p, FriendlyByteBuf b) {
            b.writeLong(p.requestId); b.writeLong(p.revision); JeiCatalogCodec.writeRef(b, p.ref);
        }
        static OpenRequest read(FriendlyByteBuf b) {
            return new OpenRequest(b.readLong(), b.readLong(), JeiCatalogCodec.readRef(b));
        }
    }

    private record OpenResponse(long requestId, StableEntryRef ref, byte[] payload) {
        static void write(OpenResponse p, FriendlyByteBuf b) {
            b.writeLong(p.requestId); JeiCatalogCodec.writeRef(b, p.ref); b.writeByteArray(p.payload);
        }
        static OpenResponse read(FriendlyByteBuf b) {
            return new OpenResponse(b.readLong(), JeiCatalogCodec.readRef(b), b.readByteArray(JeiCatalogCodec.MAX_OPEN_BYTES));
        }
    }
}

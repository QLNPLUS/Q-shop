package com.qshop.client;

import com.qshop.QShopMod;
import com.qshop.net.jei.JeiCatalogNetwork;
import com.qshop.net.jei.JeiCatalogSnapshot;
import com.qshop.net.jei.JeiOpenFocus;
import com.qshop.net.jei.StableEntryRef;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;

import java.util.function.BiConsumer;

/** Physical Fabric client wiring; no class in this transport needs JEI at load time. */
public final class JeiCatalogClientTransport {
    private static final String MINIMUM = ">=15.20.0.129";
    private static BiConsumer<Connection, JeiCatalogSnapshot> snapshots = (conn, value) -> {};
    private static BiConsumer<Connection, JeiOpenFocus> openings = (conn, value) -> {};
    private static Connection active;
    private static long revision;
    private static long pendingCatalog;
    private static long pendingOpen;
    private static long nextRequest;
    private static boolean installed;

    private JeiCatalogClientTransport() {}

    public static boolean supported() {
        var jei = FabricLoader.getInstance().getModContainer("jei");
        if (jei.isEmpty()) return false;
        try {
            return VersionPredicate.parse(MINIMUM).test(jei.get().getMetadata().getVersion());
        } catch (VersionParsingException invalid) {
            return false;
        }
    }

    /** Register before JOIN: Fabric advertises response channels when the play connection opens. */
    static void init() {
        if (!supported()) return;
        installed = true;
        ClientPlayNetworking.registerGlobalReceiver(JeiCatalogNetwork.CATALOG_RESULT, (client, listener, buf, sender) -> {
            final JeiCatalogNetwork.SnapshotResult message;
            try {
                message = JeiCatalogNetwork.readSnapshot(buf);
            } catch (RuntimeException invalid) {
                QShopMod.LOGGER.debug("Ignoring an invalid QShop catalog response");
                return;
            }
            client.execute(() -> {
                Connection conn = listener.getConnection();
                if (!matches(client, conn) || message.requestId() != pendingCatalog) return;
                pendingCatalog = 0;
                revision = message.snapshot().revision();
                snapshots.accept(conn, message.snapshot());
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(JeiCatalogNetwork.FOCUS_RESULT, (client, listener, buf, sender) -> {
            final JeiOpenFocus message;
            try {
                message = JeiCatalogNetwork.readFocus(buf);
            } catch (RuntimeException invalid) {
                QShopMod.LOGGER.debug("Ignoring an invalid QShop focus response");
                return;
            }
            client.execute(() -> {
                Connection conn = listener.getConnection();
                if (!matches(client, conn) || message.requestId() != pendingOpen) return;
                pendingOpen = 0;
                openings.accept(conn, message);
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) ->
                client.execute(() -> reset(listener.getConnection())));
    }

    public static void registerClient(BiConsumer<Connection, JeiCatalogSnapshot> onSnapshot,
                                      BiConsumer<Connection, JeiOpenFocus> onOpen) {
        snapshots = java.util.Objects.requireNonNull(onSnapshot);
        openings = java.util.Objects.requireNonNull(onOpen);
    }

    public static void reset(Connection expected) {
        if (expected != null && expected != active) return;
        active = null;
        revision = pendingCatalog = pendingOpen = 0;
    }

    public static void requestCatalog() {
        if (!canRequest()) return;
        pendingCatalog = newRequest();
        ClientPlayNetworking.send(JeiCatalogNetwork.CATALOG_REQUEST,
                JeiCatalogNetwork.catalogRequest(pendingCatalog, revision));
    }

    public static long requestOpen(StableEntryRef ref) {
        if (ref == null || !canRequest() || revision <= 0) return 0;
        pendingOpen = newRequest();
        ClientPlayNetworking.send(JeiCatalogNetwork.FOCUS_REQUEST,
                JeiCatalogNetwork.focusRequest(pendingOpen, revision, ref));
        return pendingOpen;
    }

    private static long newRequest() {
        if (++nextRequest <= 0) nextRequest = 1;
        return nextRequest;
    }

    private static boolean matches(Minecraft client, Connection conn) {
        return conn != null && active == conn && client.getConnection() != null
                && client.getConnection().isAcceptingMessages() && conn == client.getConnection().getConnection();
    }

    private static boolean canRequest() {
        Minecraft client = Minecraft.getInstance();
        var listener = client.getConnection();
        Connection conn = listener == null ? null : listener.getConnection();
        if (active != conn) {
            reset(null);
            active = conn;
        }
        return installed && matches(client, conn)
                && ClientPlayNetworking.canSend(JeiCatalogNetwork.CATALOG_REQUEST)
                && ClientPlayNetworking.canSend(JeiCatalogNetwork.FOCUS_REQUEST);
    }
}

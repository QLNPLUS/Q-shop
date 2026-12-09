package com.qshop.net.jei;

import com.qshop.QShopMod;
import com.qshop.net.OpenShopPacket;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.util.WeakHashMap;

/** Fabric play channel advertisement negotiates this optional extension, separately from base v6. */
public final class JeiCatalogNetwork {
    static final JeiCatalogProtocol VERSION = JeiCatalogProtocol.V2;
    public static final ResourceLocation CATALOG_REQUEST = channel("catalog_request");
    public static final ResourceLocation CATALOG_RESULT = channel("catalog_result");
    public static final ResourceLocation FOCUS_REQUEST = channel("focus_request");
    public static final ResourceLocation FOCUS_RESULT = channel("focus_result");
    private static final WeakHashMap<ServerGamePacketListenerImpl, Ingress> INGRESS = new WeakHashMap<>();

    private JeiCatalogNetwork() {}

    private static ResourceLocation channel(String operation) {
        return new ResourceLocation(QShopMod.MODID, "fabric/jei/v2/" + operation);
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(CATALOG_REQUEST, (server, player, handler, buf, sender) -> {
            if (buf.readableBytes() != 2 * Long.BYTES || !admit(handler, false)) return;
            long request = buf.readLong();
            long known = buf.readLong();
            if (request <= 0 || known < 0) return;
            server.execute(() -> JeiCatalogService.catalog(player, handler, VERSION, request, known));
        });
        ServerPlayNetworking.registerGlobalReceiver(FOCUS_REQUEST, (server, player, handler, buf, sender) -> {
            if (buf.readableBytes() > 16 + 5 + StableEntryRef.MAX_SHOP_ID * 3 + 32 || !admit(handler, true)) return;
            long request;
            long revision;
            StableEntryRef ref;
            try {
                request = buf.readLong();
                revision = buf.readLong();
                ref = JeiCatalogCodec.readRef(buf);
                if (buf.isReadable() || request <= 0 || revision <= 0) return;
            } catch (RuntimeException malformed) {
                return;
            }
            server.execute(() -> JeiCatalogService.open(player, handler, VERSION, request, revision, ref));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            JeiCatalogService.disconnected(handler);
            release(handler);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            JeiCatalogService.stopped();
            releaseAll();
        });
    }

    static boolean current(ServerPlayer player, ServerGamePacketListenerImpl handler, JeiCatalogProtocol protocol) {
        return protocol == VERSION && player != null && !player.isRemoved() && handler != null
                && player.connection == handler && handler.player == player && handler.isAcceptingMessages()
                && ServerPlayNetworking.canSend(player, CATALOG_RESULT)
                && ServerPlayNetworking.canSend(player, FOCUS_RESULT);
    }

    static void sendSnapshot(ServerPlayer player, ServerGamePacketListenerImpl handler, JeiCatalogProtocol protocol,
                             long request, JeiCatalogSnapshot snapshot) {
        if (!current(player, handler, protocol)) return;
        FriendlyByteBuf buf = PacketByteBufs.create();
        try {
            buf.writeLong(request);
            JeiCatalogCodec.writeSnapshot(snapshot, buf, protocol);
        } catch (RuntimeException invalid) {
            buf.release();
            return;
        }
        ServerPlayNetworking.send(player, CATALOG_RESULT, buf);
    }

    static void sendFocus(ServerPlayer player, ServerGamePacketListenerImpl handler, JeiCatalogProtocol protocol,
                          long request, StableEntryRef ref, OpenShopPacket shop) {
        if (!current(player, handler, protocol)) return;
        FriendlyByteBuf buf = PacketByteBufs.create();
        try {
            byte[] ordinary = JeiCatalogCodec.encodeOpen(shop);
            buf.writeLong(request);
            JeiCatalogCodec.writeRef(buf, ref);
            buf.writeByteArray(ordinary);
        } catch (RuntimeException invalid) {
            buf.release();
            return;
        }
        ServerPlayNetworking.send(player, FOCUS_RESULT, buf);
    }

    public static FriendlyByteBuf catalogRequest(long request, long knownRevision) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeLong(request);
        buf.writeLong(knownRevision);
        return buf;
    }

    public static FriendlyByteBuf focusRequest(long request, long revision, StableEntryRef ref) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeLong(request);
        buf.writeLong(revision);
        JeiCatalogCodec.writeRef(buf, ref);
        return buf;
    }

    public record SnapshotResult(long requestId, JeiCatalogSnapshot snapshot) {}

    public static SnapshotResult readSnapshot(FriendlyByteBuf buf) {
        long request = buf.readLong();
        if (request <= 0) throw new IllegalArgumentException("Invalid optional catalog request");
        return new SnapshotResult(request, JeiCatalogCodec.readSnapshot(buf, VERSION));
    }

    public static JeiOpenFocus readFocus(FriendlyByteBuf buf) {
        long request = buf.readLong();
        StableEntryRef ref = JeiCatalogCodec.readRef(buf);
        byte[] ordinary = buf.readByteArray(JeiCatalogCodec.MAX_OPEN_BYTES);
        if (buf.isReadable()) throw new IllegalArgumentException("Trailing optional focus data");
        return new JeiOpenFocus(request, ref, JeiCatalogCodec.decodeOpen(ordinary));
    }

    private static synchronized void release(ServerGamePacketListenerImpl handler) {
        INGRESS.remove(handler);
    }

    private static synchronized void releaseAll() {
        INGRESS.clear();
    }

    private static synchronized boolean admit(ServerGamePacketListenerImpl handler, boolean opening) {
        return INGRESS.computeIfAbsent(handler, ignored -> new Ingress()).permit(opening, System.nanoTime());
    }

    /** Limit optional work before it enters the server thread, independently for poll and jump. */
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

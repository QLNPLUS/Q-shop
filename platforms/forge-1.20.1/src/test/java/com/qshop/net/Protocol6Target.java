package com.qshop.net;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

final class Protocol6Target {
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        try {
            Bootstrap.bootStrap();
        } catch (ExceptionInInitializerError e) {
            // Forge installs its handshake after vanilla item registry bootstrap. Plain JVM tests
            // do not have the ModLauncher event-bus transformation; accept only that late failure.
            Throwable cause = e;
            while (cause.getCause() != null) cause = cause.getCause();
            if (!(cause instanceof NoSuchMethodException)
                    || !"net.minecraftforge.network.NetworkEvent.<init>()".equals(cause.getMessage())) throw e;
        }
    }

    private static FriendlyByteBuf buffer(ByteBuf bytes) {
        return new FriendlyByteBuf(bytes);
    }

    static byte[] encodeOpen(OpenShopPacket packet) {
        var buf = buffer(Unpooled.buffer());
        try { OpenShopPacket.encode(packet, buf); return Protocol6Fixtures.bytes(buf); } finally { buf.release(); }
    }

    static OpenShopPacket decodeOpen(byte[] raw) {
        var buf = buffer(Unpooled.wrappedBuffer(raw));
        try { var packet = OpenShopPacket.decode(buf); Protocol6Fixtures.consumed(buf); return packet; } finally { buf.release(); }
    }

    static byte[] encodeEdit(EditShopPacket packet) {
        var buf = buffer(Unpooled.buffer());
        try { EditShopPacket.encode(packet, buf); return Protocol6Fixtures.bytes(buf); } finally { buf.release(); }
    }

    static EditShopPacket decodeEdit(byte[] raw) {
        var buf = buffer(Unpooled.wrappedBuffer(raw));
        try { var packet = EditShopPacket.decode(buf); Protocol6Fixtures.consumed(buf); return packet; } finally { buf.release(); }
    }
}

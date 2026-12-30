package com.qshop.net;

import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;

/** Fabric uses the real vanilla Mojmap-1.20.1 item registry and packet buffer. */
final class Protocol6Target {
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    static byte[] encodeOpen(OpenShopPacket packet) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try { OpenShopPacket.encode(packet, buf); return Protocol6Fixtures.bytes(buf); } finally { buf.release(); }
    }

    static OpenShopPacket decodeOpen(byte[] raw) {
        var buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(raw));
        try { var packet = OpenShopPacket.decode(buf); Protocol6Fixtures.consumed(buf); return packet; } finally { buf.release(); }
    }

    static byte[] encodeEdit(EditShopPacket packet) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try { EditShopPacket.encode(packet, buf); return Protocol6Fixtures.bytes(buf); } finally { buf.release(); }
    }

    static EditShopPacket decodeEdit(byte[] raw) {
        var buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(raw));
        try { var packet = EditShopPacket.decode(buf); Protocol6Fixtures.consumed(buf); return packet; } finally { buf.release(); }
    }
}

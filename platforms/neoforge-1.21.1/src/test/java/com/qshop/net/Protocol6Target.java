package com.qshop.net;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.network.connection.ConnectionType;

final class Protocol6Target {
    static void bootstrap() {
        // No mod discovery for the JavaExec fixture; provide the loader's empty discovery result.
        LoadingModList.of(java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Reproduce NeoForgeRegistriesSetup's two ItemStack sync flags without booting a world
        // or changing registry IDs. The test JVM does not dispatch the full mod lifecycle.
        try {
            var sync = net.neoforged.neoforge.registries.BaseMappedRegistry.class.getDeclaredMethod("setSync", boolean.class);
            sync.setAccessible(true);
            sync.invoke(BuiltInRegistries.ITEM, true);
            sync.invoke(BuiltInRegistries.DATA_COMPONENT_TYPE, true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not mark the native item fixture registries synced", e);
        }
    }

    private static RegistryFriendlyByteBuf buffer(ByteBuf bytes) {
        return new RegistryFriendlyByteBuf(bytes, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), ConnectionType.NEOFORGE);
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

package com.qshop.net;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.network.connection.ConnectionType;

/** Standalone fixture bootstrap shared with the Requester projection codec checks. */
public final class Protocol6Target {
    public static void bootstrap() {
        // This runs codec classes directly in a plain JavaExec, not in the game classloader.
        // Supply FancyModLoader's environment capsule and an empty mod list for vanilla bootstrap;
        // full discovery/module-layer creation and client subscription are runtime smoke territory.
        try {
            var ctor = FMLLoader.class.getDeclaredConstructor(ClassLoader.class, String[].class, Dist.class,
                    boolean.class, java.nio.file.Path.class);
            ctor.setAccessible(true);
            FMLLoader loader = ctor.newInstance(Thread.currentThread().getContextClassLoader(), new String[0],
                    Dist.DEDICATED_SERVER, false, java.nio.file.Path.of("").toAbsolutePath());
            var modList = FMLLoader.class.getDeclaredField("loadingModList");
            modList.setAccessible(true);
            modList.set(loader, LoadingModList.of(java.util.List.of(), java.util.List.of(), java.util.List.of(),
                    java.util.List.of(), java.util.List.of(), java.util.Map.of()));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not initialize the local NeoForge codec fixture context", e);
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // The fixture serializes three stock vanilla item IDs/counts with an empty component
        // patch. Bind the common vanilla prototype for just those test items; avoid loading
        // dynamic game tags/datapacks or replacing the ItemStack stream codec.
        for (var item : java.util.List.of(net.minecraft.world.item.Items.OAK_LOG,
                net.minecraft.world.item.Items.APPLE, net.minecraft.world.item.Items.EMERALD)) {
            item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponents.COMMON_ITEM_COMPONENTS);
        }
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

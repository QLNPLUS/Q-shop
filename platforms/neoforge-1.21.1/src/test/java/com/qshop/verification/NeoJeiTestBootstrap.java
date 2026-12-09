package com.qshop.verification;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.registries.BaseMappedRegistry;

/** Standalone JavaExec fixture: bootstrap real NeoForge-patched Minecraft registries with no mod files. */
public final class NeoJeiTestBootstrap {
    private NeoJeiTestBootstrap() {}

    public static void run() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        ModList.of(List.of(), List.of());
        Bootstrap.bootStrap();
        // Normal NeoForge startup marks these two built-in registries syncable in
        // NeoForgeRegistriesSetup.modifyRegistries. Standalone JavaExec has no mod bus.
        try {
            var markSync = BaseMappedRegistry.class.getDeclaredMethod("setSync", boolean.class);
            markSync.setAccessible(true);
            markSync.invoke(BuiltInRegistries.ITEM, true);
            markSync.invoke(BuiltInRegistries.DATA_COMPONENT_TYPE, true);
        } catch (ReflectiveOperationException unavailable) {
            throw new AssertionError("standalone fixture cannot mirror native registry sync", unavailable);
        }
    }
}

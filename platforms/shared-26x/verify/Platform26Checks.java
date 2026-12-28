package com.qshop.verification;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipFile;

/** Loader-neutral tests plus a check of the actual archive delivered to the two addons. */
public final class Platform26Checks {
    private Platform26Checks() {}

    public static void main(String[] args) throws Exception {
        String[] none = {};
        com.qshop.api.RequesterVisibilityChecks.main(none);
        com.qshop.api.RandomMarketEngineTest.main(none);
        com.qshop.trade.core.TradePlannerTest.main(none);
        com.qshop.trade.core.TradeCurrencyMathTest.main(none);
        com.qshop.market.EntryMarketRuntimeChecks.main(none);
        com.qshop.client.layout.ShopPresentationChecks.main(none);
        com.qshop.client.layout.EntryGridLayoutChecks.main(none);

        String loader = args[1], game = args[2], version = args[3];
        boolean fabric = loader.equals("fabric");
        String jarName = "qshop-" + loader + "-" + game + "-" + version + ".jar";
        Path input = Path.of(args[0]);
        check(jarName.equals(input.getFileName().toString()), "Wrong archive " + input);
        try (ZipFile jar = new ZipFile(input.toFile())) {
            Set<String> files = new HashSet<>();
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                check(files.add(name), "Duplicate entry " + name);
                check(!name.startsWith("com/qshop/qa/") && !name.startsWith("com/qshop/verification/")
                        && !name.startsWith("com/qshop/ftb/") && !name.startsWith("dev/ftb/")
                        && !name.startsWith("dev/latvian/") && !name.endsWith(".jar")
                        && !name.equals("kubejs.plugins.txt") && !name.contains("QShopKubeJSPlugin")
                        && !name.endsWith(".qa-before"), "Unexpected payload " + name);
            }
            String metadata = fabric ? "fabric.mod.json" : "META-INF/neoforge.mods.toml";
            String descriptor = text(jar, metadata).replaceAll("\\s+", "");
            check(descriptor.contains(fabric ? "\"minecraft\":\"" + game + "\"" : "versionRange=\"[" + game + "]\""),
                    "Incorrect Minecraft range " + game);
            check(descriptor.contains(fabric ? "\"version\":\"" + version + "\"" : "version=\"" + version + "\""),
                    "Incorrect mod version");
            check(!descriptor.contains("kubejs") && !descriptor.contains("ftbquests")
                    && !descriptor.contains("ServerProbe"), "Unexpected dependency or probe");
            check(files.contains("com/qshop/QShopMod.class") && files.contains("com/qshop/client/ShopScreen.class")
                    && files.contains("com/qshop/kubejs/QShopTradeEvents.class")
                    && files.contains("com/qshop/compat/jei/QShopJeiPlugin.class")
                    && files.contains("config/qshop/shops/starter.json")
                    && files.contains("config/qshop/currencies.json")
                    && files.contains("assets/qshop/lang/en_us.json")
                    && files.contains(fabric ? "qshop.classtweaker" : "META-INF/accesstransformer.cfg"),
                    "Missing module, adapter or resource");
            String api = text(jar, "com/qshop/api/QShopAddonApi.class");
            check(api.charAt(6) == 0 && api.charAt(7) == (game.startsWith("1.21.") ? 65 : 69), "Wrong Java bytecode level");
            boolean oldInventory = Set.of("1.21.4","1.21.5","1.21.8").contains(game) && !fabric;
            check(api.contains(fabric ? "net/fabricmc/fabric/api/transfer/v1/storage/Storage"
                            : oldInventory ? "net/neoforged/neoforge/items/IItemHandler" : "net/neoforged/neoforge/transfer/ResourceHandler")
                    && api.contains("neoforge/items/IItemHandler") == oldInventory, "Wrong inventory ABI");
            System.out.println("QSHOP_PLATFORM_OK " + jarName + ": 7 shared suites + archive, "
                    + files.size() + " entries");
        }
    }

    private static String text(ZipFile jar, String name) throws IOException {
        var entry = jar.getEntry(name);
        check(entry != null, "Missing " + name);
        try (var stream = jar.getInputStream(entry)) {
            return new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

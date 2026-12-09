package com.qshop.net.jei;

import net.minecraftforge.network.NetworkRegistry;

import java.util.function.Predicate;

/** Two optional endpoints; each version independently allows its absence. Main v6 is unchanged. */
enum JeiCatalogProtocol {
    V1("jei_catalog", "1", false),
    V2("jei_catalog_v2", "2", true);

    final String path;
    final String wireVersion;
    final boolean descriptions;
    final Predicate<String> accepts;

    JeiCatalogProtocol(String path, String wireVersion, boolean descriptions) {
        this.path = path;
        this.wireVersion = wireVersion;
        this.descriptions = descriptions;
        this.accepts = NetworkRegistry.acceptMissingOr(wireVersion::equals);
    }

    static JeiCatalogProtocol select(boolean hasV1, boolean hasV2) {
        return hasV2 ? V2 : hasV1 ? V1 : null;
    }
}

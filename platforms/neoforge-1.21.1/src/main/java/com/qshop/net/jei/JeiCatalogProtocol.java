package com.qshop.net.jei;

/** Independent optional families; NeoForge selects the compatible PLAY payloads. */
enum JeiCatalogProtocol {
    V1("jei_catalog", "1", false),
    V2("jei_catalog_v2", "2", true);

    final String path;
    final String wireVersion;
    final boolean descriptions;

    JeiCatalogProtocol(String path, String wireVersion, boolean descriptions) {
        this.path = path;
        this.wireVersion = wireVersion;
        this.descriptions = descriptions;
    }

    static JeiCatalogProtocol select(boolean hasV1, boolean hasV2) {
        return hasV2 ? V2 : hasV1 ? V1 : null;
    }
}

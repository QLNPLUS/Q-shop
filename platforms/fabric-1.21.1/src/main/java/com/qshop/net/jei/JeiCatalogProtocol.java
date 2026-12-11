package com.qshop.net.jei;

/** Preserve the upstream projection schemas; Fabric exposes only the description-aware v2 channels. */
enum JeiCatalogProtocol {
    V1(false),
    V2(true);

    final boolean descriptions;

    JeiCatalogProtocol(boolean descriptions) {
        this.descriptions = descriptions;
    }
}

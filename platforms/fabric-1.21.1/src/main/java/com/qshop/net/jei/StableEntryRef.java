package com.qshop.net.jei;

import java.util.Objects;
import java.util.UUID;

/** The ordinary shop key plus two durable ids. A slot/index is never a JEI authority. */
public record StableEntryRef(String shopId, UUID tabUuid, UUID entryUuid) {
    public static final int MAX_SHOP_ID = 96;

    public StableEntryRef {
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(tabUuid, "tabUuid");
        Objects.requireNonNull(entryUuid, "entryUuid");
        if (shopId.isBlank() || shopId.length() > MAX_SHOP_ID || shopId.indexOf('|') >= 0
                || shopId.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid catalog shop identity");
        }
    }
}

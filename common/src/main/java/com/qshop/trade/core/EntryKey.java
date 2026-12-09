package com.qshop.trade.core;

/** Identifies one configured entry. This is not the on-disk key format. */
public record EntryKey(String shopId, String entryUuid) {
    public EntryKey {
        if (shopId == null || shopId.isBlank() || entryUuid == null || entryUuid.isBlank()) {
            throw new IllegalArgumentException("trade requires a stable shop and entry identity");
        }
    }
}

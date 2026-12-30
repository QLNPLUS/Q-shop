package com.qshop.network;

/**
 * Untrusted player intent, not a quote or an authorized trade plan. Preserve the original
 * protocol values so the server can reject stale identities and normalize GUI units as before.
 */
public record TradeRequest(String shopId, int tabIndex, int entryIndex, int units, String entryUuid) {
    public TradeRequest {
        if (entryUuid == null) entryUuid = "";
    }

    public boolean hasTab(int tabCount) {
        return !entryUuid.isBlank() && tabIndex >= 0 && tabIndex < tabCount;
    }

    public boolean hasEntryIndex(int entryCount) {
        return entryIndex >= 0 && entryIndex < entryCount;
    }

    public boolean matchesEntry(String currentUuid) {
        return entryUuid.equals(currentUuid);
    }
}

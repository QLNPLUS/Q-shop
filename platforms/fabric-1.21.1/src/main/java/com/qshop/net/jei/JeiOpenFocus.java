package com.qshop.net.jei;

import com.qshop.net.OpenShopPacket;

/** Apply only when this id/ref still matches the current local JEI request and screen. */
public record JeiOpenFocus(long requestId, StableEntryRef ref, OpenShopPacket shop) {
    public JeiOpenFocus {
        if (requestId <= 0 || ref == null || shop == null || !ref.shopId().equals(shop.shopId)
                || shop.editing || shop.refresh || shop.tabs.size() != 1) {
            throw new IllegalArgumentException("Invalid catalog open result");
        }
        var tab = shop.tabs.get(0);
        if (!tab.requirementsMet || !ref.tabUuid().toString().equalsIgnoreCase(tab.uuid)
                || tab.entries.size() != 1) {
            throw new IllegalArgumentException("Open-shop result does not match catalog tab");
        }
        var entry = tab.entries.get(0);
        if (!entry.requirementsMet || !ref.entryUuid().toString().equalsIgnoreCase(entry.uuid)) {
            throw new IllegalArgumentException("Open-shop result does not match catalog entry");
        }
    }
}

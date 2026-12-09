package com.qshop.client;

import java.util.List;

/** Fabric vertical slice does not link an FTB client adapter. Keep requirement IDs readable. */
public final class FtbQuestClient {
    private FtbQuestClient() {}

    public static List<String> questNames(List<String> questIds) {
        return questIds == null ? List.of() : questIds.stream().filter(id -> id != null && !id.isBlank()).toList();
    }
}

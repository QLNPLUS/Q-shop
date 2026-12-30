package com.qshop.notice;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/** Optional Bubble envelope. Both nodes are neutral; only the invisible marker has insertion metadata. */
public final class QShopNotices {
    private static final String PREFIX = "bubbleanyway.notice.v1/qshop/";
    private QShopNotices() {}

    public static Component mark(Component original) {
        return Component.empty().append(Component.empty().withStyle(Style.EMPTY.withInsertion(PREFIX + UUID.randomUUID())))
                .append(original);
    }
}

package com.qshop.notice;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/** Run in separate JVMs with and without the fake optional receiver. No vanilla player/world needed. */
public final class BusinessNoticeChecks {
    private static final String PREFIX = "bubbleanyway.notice.v1/qshop/";
    private static void require(boolean value, String name) {
        if (!value) throw new AssertionError(name);
    }
    public static void main(String[] args) throws Exception {
        Component original = Component.literal("price: ").append(Component.literal("10")
                .withStyle(Style.EMPTY.withInsertion("original-style")));
        Component first = QShopNotices.mark(original), second = QShopNotices.mark(original);
        require(first.getString().equals(original.getString()), "vanilla text");
        for (Component packet : List.of(first, second)) {
            require(packet.getStyle().isEmpty() && packet.getSiblings().size() == 2, "neutral envelope");
            Component marker = packet.getSiblings().get(0);
            require(marker.getString().isEmpty() && marker.getSiblings().isEmpty(), "zero-length marker");
            require(marker.getStyle().getInsertion().startsWith(PREFIX), "registered source");
            UUID.fromString(marker.getStyle().getInsertion().substring(PREFIX.length()));
            require(packet.getSiblings().get(1) == original, "same original component");
        }
        require(!first.getSiblings().get(0).equals(second.getSiblings().get(0)), "unique events");
        var fallback = new ArrayList<Component>();
        if ("absent".equals(args[0])) {
            try { Class.forName("com.bubbleanyway.api.client.BusinessNotices"); throw new AssertionError("fixture leaked"); }
            catch (ClassNotFoundException expected) { }
            QShopLocalNotices.show(original, fallback::add);
            require(fallback.size() == 1 && fallback.get(0) == original, "absent: native text unchanged");
        } else {
            Class<?> fixture = Class.forName("com.bubbleanyway.api.client.BusinessNotices");
            for (String mode : List.of("decline","throw","accept")) {
                fixture.getField("mode").set(null, mode);
                fallback.clear();
                QShopLocalNotices.show(original, fallback::add);
                Component received = (Component)fixture.getField("last").get(null);
                require(received.getSiblings().get(1) == original, "preserve body");
                require("accept".equals(mode) ? fallback.isEmpty() :
                        fallback.size() == 1 && fallback.get(0) == original, "native exactly-once: " + mode);
            }
        }
        System.out.println("QShop notice contract OK: " + args[0]);
    }
}

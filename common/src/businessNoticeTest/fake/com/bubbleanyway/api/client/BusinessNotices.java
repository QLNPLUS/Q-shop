package com.bubbleanyway.api.client;

/** Test-only optional plugin; never compiled into a production source set or JAR. */
public final class BusinessNotices {
    public static String mode;
    public static Object last;
    public static boolean tryAccept(Object message) {
        last = message;
        if ("throw".equals(mode)) throw new IllegalStateException("synthetic receiver failure");
        return "accept".equals(mode);
    }
}

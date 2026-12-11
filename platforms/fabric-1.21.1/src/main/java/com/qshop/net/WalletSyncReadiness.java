package com.qshop.net;

import java.util.IdentityHashMap;
import java.util.Map;

/** Claims a single initial wallet sync per ready native play connection. */
final class WalletSyncReadiness<K> {
    // A client can reconnect under exactly the same player/profile ID. Only this
    // native connection can claim its wallet initialization.
    private final Map<K, Boolean> playConnections = new IdentityHashMap<>();

    synchronized boolean joined(K connection, boolean advertised) {
        playConnections.putIfAbsent(connection, false);
        return advertised && advertised(connection);
    }

    synchronized boolean advertised(K connection) {
        if (!Boolean.FALSE.equals(playConnections.get(connection))) return false;
        playConnections.put(connection, true);
        return true;
    }

    synchronized void disconnected(K connection) {
        playConnections.remove(connection);
    }

    synchronized void stopped() {
        playConnections.clear();
    }
}

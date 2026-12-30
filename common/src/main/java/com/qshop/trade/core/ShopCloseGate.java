package com.qshop.trade.core;

import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Server-selected purchase continuation. No deductions take place in this gate. */
public final class ShopCloseGate<K> {
    public record Intent(String shop, int tab, int entry, int units, long marketToken, String entrySnapshot) {}
    private record Pending(long token, long created, Intent intent) {}
    private final WeakHashMap<K,Pending> pending = new WeakHashMap<>();
    private final long ttl;
    private final LongSupplier now;
    public ShopCloseGate() { this(TimeUnit.SECONDS.toNanos(15), System::nanoTime); }
    ShopCloseGate(long ttl, LongSupplier now) { this.ttl=ttl; this.now=now; }
    private Pending live(K session) {
        var p=pending.get(session);
        if (p!=null && now.getAsLong()-p.created()>=ttl) { pending.remove(session); return null; }
        return p;
    }
    public synchronized boolean waiting(K session) { return live(session)!=null; }
    public synchronized long issue(K session, Intent intent) {
        if (live(session)!=null) return 0L;
        long token=UUID.randomUUID().getLeastSignificantBits();
        pending.put(session,new Pending(token,now.getAsLong(),intent));
        return token;
    }
    public synchronized Intent take(K session, long token) {
        var p=live(session);
        if (p==null || token==0L || p.token()!=token) return null;
        pending.remove(session);
        return p.intent();
    }
}

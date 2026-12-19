package com.qshop.trade.core;

/** Standalone regression: java -ea com.qshop.trade.core.ShopCloseGateTest. */
public final class ShopCloseGateTest {
    public static void main(String[] args) {
        long[] clock={1L};
        var gate=new ShopCloseGate<Object>(15,()->clock[0]);
        var alice=new Object(); var bob=new Object();
        var intent=new ShopCloseGate.Intent("shop",0,1,3,42L,"server-owned-snapshot");
        long token=gate.issue(alice,intent);
        assert token!=0 && gate.waiting(alice);
        assert gate.issue(alice,intent)==0;                 // double click
        assert gate.take(bob,token)==null;                  // wrong session
        assert gate.take(alice,token+1)==null;              // wrong reply does not consume original
        assert gate.take(alice,token)==intent;
        assert !gate.waiting(alice) && gate.take(alice,token)==null;  // duplicate reply
        long abandoned=gate.issue(alice,intent); clock[0]+=15;
        assert gate.take(alice,abandoned)==null && !gate.waiting(alice);
        long next=gate.issue(alice,intent); assert next!=0;
        assert gate.take(alice,next)==intent;               // cancellation also consumes exactly once
        System.out.println("PASS: session, duplicate, wrong token, replay, expiry, cancellation");
    }
}

package com.qshop.client.presentation;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;

/** Native mapped Minecraft Slot smoke; not a mock of coordinate final fields. */
public final class ShopNativeSlotsAcceptance {
    public static void main(String[] args) throws InterruptedException {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        var store=new SimpleContainer(3);
        var a=new Slot(store,0,8,8);var b=new Slot(store,1,26,8);var c=new Slot(store,2,8,26);
        var list=new ArrayList<Slot>(List.of(a,b,c));
        Object token=ShopNativeSlots.capture(list); check(token!=null);
        check(ShopNativeSlots.matches(token,list));
        check(!ShopNativeSlots.apply(token,list,new int[]{2,2,3,3,4,4}));
        check(a.x==8 && b.x==26 && c.y==26);
        check(!ShopNativeSlots.apply(token,list,new int[]{18,26}));
        check(ShopNativeSlots.apply(token,list,new int[]{46,8,64,8,46,26}));
        check(a.x==46 && b.x==64 && c.x==46 && c.y==26);
        check(ShopNativeSlots.matches(token,list));
        boolean[] rejected={false};
        Thread other=new Thread(()->rejected[0]=!ShopNativeSlots.apply(token,list,new int[]{8,8,26,8,8,26}));
        other.start();other.join();check(rejected[0]);
        list.set(0,b);check(!ShopNativeSlots.matches(token,list));
        check(!ShopNativeSlots.restore(token,list));check(a.x==8 && b.x==26 && c.y==26);
        list.set(0,a);check(ShopNativeSlots.matches(token,list));
        check(ShopNativeSlots.apply(token,list,new int[]{2,2,20,2,38,2}));check(ShopNativeSlots.restore(token,list));
        check(a.x==8 && a.y==8 && b.x==26 && b.y==8 && c.x==8 && c.y==26);
        System.out.println("ShopNativeSlots mapped native acceptance passed");
    }
    private static void check(boolean ok){if(!ok)throw new AssertionError("Native Slot coordinate binding");}
}

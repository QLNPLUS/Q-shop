package com.qshop.verification;

import com.qshop.api.DynamicPricingMath;
import com.qshop.api.RandomMarketEngine;
import com.qshop.data.EntryMarkets;
import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.EntryPricingRule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/** No external test libraries. Run with the Gradle qshopPricingAcceptance verification task. */
public final class EntryPricingAcceptance {
    private static int checks;
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
        checks++;
    }
    private static void close(double x, double y, String why) {
        check(Math.abs(x-y) <= 1e-11, why + ": " + x + " vs " + y);
    }
    public static void main(String[] args) throws IOException {
        List<CurrencyAmount> gold = List.of(new CurrencyAmount("gold", 100));
        List<CurrencyAmount> twocur = List.of(new CurrencyAmount("silver", 10), new CurrencyAmount("gold", 20));
        for (DynamicPricing.CurveMode mode: DynamicPricing.CurveMode.values()) {
            DynamicPricing dp = new DynamicPricing();
            dp.enabled = true; dp.mode = mode;
            var buy = EntryPricingRule.resolve(dp, 0, gold, 1, List.of(), false);
            var sell = EntryPricingRule.resolve(dp, 1, List.of(), 0, gold, false);
            check(buy.sign(dp) == 1 && buy.matches(true,"gold"), mode+" player buys");
            check(sell.sign(dp) == -1 && sell.matches(false,"gold"), mode+" player sells");
            check(!EntryPricingRule.resolve(dp,0,gold,0,twocur,false).valid(),mode+" ambiguous FX not inferred");
            check(!EntryPricingRule.resolve(dp,1,gold,1,twocur,false).valid(),mode+" ambiguous mixed not inferred");
            dp.quoteSide="REWARD"; dp.quoteCurrency="gold";
            var rule = EntryPricingRule.resolve(dp,1,gold,1,twocur,false);
            check(rule.valid() && rule.sign(dp)==-1,mode+" explicit mixed side");
            check(rule.matches(false,"gold") && !rule.matches(true,"gold") && !rule.matches(false,"silver"),mode+" only selected amount floats");
            var fx = EntryPricingRule.resolve(dp,0,gold,0,twocur,false);
            check(fx.valid() && fx.sign(dp)==-1,mode+" explicit exchange");
            dp.quoteSide="PAY";
            check(EntryPricingRule.resolve(dp,0,gold,0,twocur,false).sign(dp)==1,mode+" opposite explicit exchange");
            var duplicate = EntryPricingRule.resolve(dp,0,List.of(new CurrencyAmount("gold",1),new CurrencyAmount("gold",2)),0,twocur,false);
            check(!duplicate.valid(),mode+" duplicate rows on configured side rejected");
            dp.quoteCurrency="missing";
            check(!EntryPricingRule.resolve(dp,0,gold,0,twocur,false).valid(),mode+" missing selected leg");
            check(3*DynamicPricingMath.volumePerUnit(dp,64)==3,mode+" 3 bundles of 64 count as 3");
        }
        // The same price identifier on both sides is never sufficient to identify a market.
        String keyA = EntryMarkets.key("shop","buy-iron");
        String keyB = EntryMarkets.key("shop","sell-iron");
        check(!keyA.equals(keyB) && !EntryMarkets.key("ab","c").equals(EntryMarkets.key("a","bc")), "keys isolated");
        EntryMarkets db = new EntryMarkets();
        var a = new EntryMarkets.Entry("BUY:gold",10,1);
        var b = new EntryMarkets.Entry("SELL:gold",10,1);
        db.put(keyA,a); db.put(keyB,b);
        var cfg = RandomMarketEngine.Params.defaults();
        RandomMarketEngine.trade(a.state,100,1,0,100,.1,5);
        RandomMarketEngine.advanceOne(a.state,11,1,1,cfg,.1,5);
        a.point(RandomMarketEngine.quote(a.state,.1,5));
        RandomMarketEngine.trade(a.state,3,1,.1,100,.1,5);
        check(a.state.periodUnits==3 && b.state.periodUnits==0 && b.state.logOffset==0 && b.state.bucket==10, "no cross-entry effect");
        EntryMarkets reload = new EntryMarkets();
        // Exercise the target version’s compressed storage, not just an in-memory tag copy.
        CompoundTag saved = db.serialize();
        CompoundTag bad = new CompoundTag();
        bad.putDouble("bucket", 1D);
        bad.putDouble("base", 1D);
        saved.put("invalid", bad);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(saved, bytes);
        reload.deserialize(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()), NbtAccounter.unlimitedHeap()));
        check(reload.get("invalid") == null, "malformed V2 market bucket rejected");
        var restored = reload.get(keyA);
        check(restored!=null && restored.signature.equals(a.signature) && restored.state.periodUnits==3, "units and signature persist");
        check(restored.state.bucket==a.state.bucket && restored.history.equals(a.history), "watermark and chart persist");
        check(Arrays.equals(a.state.pending,restored.state.pending), "future queue persists");
        check(!RandomMarketEngine.advanceOne(restored.state,11,1,1,cfg,.1,5), "no replay");
        for(long i=12;i<=22;i++) {
            RandomMarketEngine.advanceOne(a.state,i,1,1,cfg,.1,5);
            RandomMarketEngine.advanceOne(restored.state,i,1,1,cfg,.1,5);
            close(RandomMarketEngine.quote(a.state,.1,5),RandomMarketEngine.quote(restored.state,.1,5),"restart equivalence at "+i);
        }
        check(reload.remove(keyA) && reload.get(keyB)!=null,"reset one preserves sibling");
        var tiny = new DynamicPricing(); tiny.enabled = true; tiny.mode = DynamicPricing.CurveMode.RANDOM;
        tiny.stepVolume=1_000_000_000_000L; tiny.randomVolumeImpactPercent=1; int n=1_000_000;
        double sum=DynamicPricingMath.totalMultiplierSum(tiny,1,0,n,1,1);
        check(Math.abs(sum-(n+1e-14*n*(n-1.0)/2))<1e-8 && sum>n,"tiny per-unit batch slope survives");
        tiny.stepVolume=1000;
        double split=1;
        for (int i=0;i<100;i++) split=DynamicPricingMath.randomPostTradeMultiplier(tiny,-1,split,1);
        close(split,.999,"100 single-unit trades retain sub-display precision");
        com.qshop.shop.EntryIdentityChecks.run();

        System.out.println("QShop entry pricing acceptance: "+checks+" checks passed.");
    }
}

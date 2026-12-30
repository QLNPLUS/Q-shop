package com.qshop.market;

import com.google.gson.JsonParser;
import com.qshop.api.DynamicPricingMath;
import com.qshop.api.RandomMarketEngine;
import com.qshop.shop.DynamicPricing;

public final class LinkedMarketChecks {
    private static int count;
    private static void expect(boolean test,String detail) {
        if (!test) throw new AssertionError(detail);
        count++;
    }
    private static void eq(double actual,double value,String detail) {
        expect(Math.abs(actual-value)<1e-8,detail+" expected "+value+" got "+actual);
    }
    public static void main(String[] ignored) {
        var valid = LinkedMarketPolicies.parse(JsonParser.parseString("""
            {"schemaVersion":1,"markets":{
              "example:iron":{"stepVolume":64,"stepPercent":0,"randomVolumeImpactPercent":1,"referenceUnits":100,
                              "minMultiplier":0.9,"maxMultiplier":1.2},
              "example:broken":{"minMultiplier":1.2}
            }}""").getAsJsonObject());
        expect(valid.markets().size()==1 && valid.problems().size()==1,"one bad group does not poison peers");
        var base = valid.markets().get("example:iron");
        DynamicPricing sale = new DynamicPricing();
        sale.marketId="example:iron"; sale.marketUnitsPerTrade=64;
        sale.direction=DynamicPricing.Direction.INCREASE;
        sale.quoteCurrency="coins"; sale.quoteSide="PAY";
        expect(sale.validMarketLink(),"valid explicit direction and selection");
        sale.quoteSide="AUTO"; expect(!sale.validMarketLink(),"no automatic side in a linked row"); sale.quoteSide="PAY";
        sale.direction=DynamicPricing.Direction.AUTO; expect(!sale.validMarketLink(),"no automatic impact direction");
        sale.direction=DynamicPricing.Direction.INCREASE;
        expect(DynamicPricingMath.volumePerUnit(new DynamicPricing(),64)==1,"standalone still counts one");
        var policy = sale.forMarketQuote(base.pricing());
        expect(policy.enabled && policy.mode==DynamicPricing.CurveMode.RANDOM && policy.stepVolume==64,"group policy is not replaced by member default");
        expect(DynamicPricingMath.volumePerUnit(policy,1)==64,"weighted linked recipe");
        var m=new LinkedMarketState(base.key(),1L,1D);
        m.addPoint(1);
        var pay=DynamicPricingMath.totalAmount(640,0,policy,1,0,3,64,m.multiplier(policy));
        eq(pay,1940,"batch factors 1 + 1.01 + 1.02, aggregate now rounded");
        eq(com.qshop.network.ShopViewModel.amount(640,0,3,true,policy,1,0,1),pay,"GUI and server use the same weighted slope");
        expect(com.qshop.network.ShopViewModel.affordableUnits(1300,640,0,3,true,policy,1,193,1.03015625)==1,
                "GUI affordability agrees with weighted server cost");
        var flat = policy.copy();
        flat.randomVolumeImpactPercent=0;
        var neutral = new LinkedMarketState("flat",1,1);
        long beforeFlat=neutral.revision();
        expect(neutral.record(1,5,1,flat) && neutral.revision()!=beforeFlat
                && neutral.engine().periodUnits==5,"zero-impact market publishes updated volume");
        eq(neutral.multiplier(flat),1,"zero-impact volume does not move the quote");
        long afterFlat=neutral.revision();
        expect(neutral.advance(2,1,flat) && neutral.revision()!=afterFlat
                && neutral.engine().periodUnits==0,"zero-impact market publishes bucket reset");

        expect(m.record(3,64,1,policy),"three bundles committed");
        expect(m.increaseUnits()==192 && m.decreaseUnits()==0,"three 64-unit bundles record 192");
        eq(m.multiplier(policy),1.03,"next quote follows committed slippage");
        expect(!m.record(0,64,1,policy),"failed transaction does not enter the group");
        expect(!m.record(3,0,1,policy),"invalid weights are not coerced");
        expect(m.record(3,64,-1,policy),"opposing pressures can coexist");
        eq(m.multiplier(policy),1,"matching immediate pressure in a wide price band");
        expect(m.advance(2,1,policy),"advance net-zero bucket");
        expect(m.engine().idlePeriods==0 && m.engine().pending[0]==0,"net-zero is active with no scheduled net impulse");
        expect(m.engine().periodUnits==0,"advancing resets group weighted period count");
        expect(m.record(2,64,-1,policy),"weighted sell registered");
        expect(m.advance(3,1,policy),"advance signed sell period");
        expect(m.engine().pending[0]<0 && m.multiplier(policy)<1,"sale creates negative scheduled pressure");
        long persistedRevision=m.revision();
        LinkedMarketLedger ledger = new LinkedMarketLedger();
        expect(ledger.put("example:iron",m),"persist singleton");
        expect(ledger.rememberEntry("3:fooentry"),"standalone state can be parked");
        expect(ledger.setAbsent("example:iron",true),"inactive groups can pause");
        var copy = new LinkedMarketLedger();
        copy.deserialize(ledger.serialize());
        var read=copy.get("example:iron");
        expect(read!=null && read.revision()==persistedRevision,"same persisted revision");
        expect(read.engine().bucket==m.engine().bucket && read.engine().pending[0]==m.engine().pending[0],"bucket queue round-trip");
        eq(read.multiplier(policy),m.multiplier(policy),"quote persists");
        expect(copy.takeEntry("3:fooentry") && !copy.takeEntry("3:fooentry"),"detachment flag consumed once");
        expect(copy.takeAbsent("example:iron"),"inactive marker restored");
        expect(MarketLinkRules.addSaturated(Long.MAX_VALUE-10,100)==Long.MAX_VALUE,"weight saturates rather than wrapping");
        expect(MarketLinkRules.weightedUnits(Integer.MAX_VALUE,1_000_000)==2_147_483_647_000_000L,"checked 64-bit weight");
        var old=new RandomMarketEngine.State(1,1d);
        RandomMarketEngine.trade(old,1,1,1,64,0.9,1.2);
        expect(old.periodUnits==1,"legacy engine accepts unchanged recipe-unit delta");
        eq(RandomMarketEngine.quote(old,0.9,1.2),1+1.0/6400,"legacy impulse preserved");
        System.out.println("LINKED_MARKET_CHECKS_PASS "+count);
    }
}

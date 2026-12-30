package com.qshop.client.presentation;

import dev.sightplane.ui.UiExpandableSearch;
import dev.sightplane.ui.UiInputMetrics;

/** Actual frozen shared geometry, not simulated Minecraft UI pixels or events. */
public final class ShopInputFieldPolicyCheck {
    private static int checks,upgraded,reversed,refused;
    private static void require(boolean yes,String message){checks++;if(!yes)throw new AssertionError(message);}
    public static void main(String[] args){
        for(int mask=0;mask<16;mask++)
            require(ShopInputFieldPolicy.openingKeyboardAllowed((mask&1)!=0,(mask&2)!=0,(mask&4)!=0,(mask&8)!=0)==(mask==15),"only explicit active focused editable native draft");
        String repeated="abab";
        require(ShopInputFieldPolicy.selectionAnchor(repeated,2,"ab",4)==4,"exact native repeated forward selection");
        require(ShopInputFieldPolicy.selectionAnchor(repeated,2,"ab",0)==0,"exact native repeated reverse selection");
        require(ShopInputFieldPolicy.selectionAnchor(repeated,2,"",4)==2,"no ghost selection on native empty highlight");
        require(ShopInputFieldPolicy.selectionAnchor("abcd",2,"cd",0)==4,"actual highlight wins if recorded anchor stale");
        require(ShopInputFieldPolicy.selectionAnchor("abcd",2,"ab",4)==0,"fallback exact live native reverse relation");
        require(ShopInputFieldPolicy.selectionAnchor("abcd",2,"zz",4)==2,"impossible native relation does not manufacture selection");
        for(int n=0;n<=50;n++){
            String value="a".repeat(n);
            for(int cursor=0;cursor<=n;cursor++)for(int anchor=0;anchor<=n;anchor++)
                require(ShopInputFieldPolicy.selectionAnchor(value,cursor,value.substring(Math.min(cursor,anchor),Math.max(cursor,anchor)),anchor)==anchor,"native exact direction for repeated characters");
        }
        for(int w=0;w<=14;w++)for(int h=0;h<=14;h++)for(int cap:new int[]{0,1,2,6,9,15}){
            boolean realNative=w>=10&&h>=10&&cap>=1;
            require(ShopInputFieldPolicy.canConstruct(w,h,cap)==realNative,"native 10×10 contract");
            if(realNative)require(UiInputMetrics.forControl(cap,h).capGui()>0,"actual native font/caret metrics");
        }
        for(int available:new int[]{16,24,30,34,50,84,120,186,260})
            for(int control:new int[]{10,12,16,20})for(int peer:new int[]{1,2,4})
                for(int cap:new int[]{2,6,9,15})for(double dt:new double[]{.004,.016,.033,.05}){
                    if(control>available)continue;
                    final int min=Math.max(12,control);boolean skinned=false,open=true;int currentCap=cap;double progress=0;int count=0;
                    int[] target=UiExpandableSearch.fit(10,20,available,control,control,168,min,peer,1);
                    boolean canOpen=ShopInputFieldPolicy.revealReady(target,cap);
                    for(int frame=0;frame<512;frame++){
                        int[] receipt=UiExpandableSearch.fit(10,20,available,control,control,168,min,peer,progress);
                        boolean ready=receipt[12]==1&&receipt[6]>=10&&receipt[7]>=10;
                        require(ShopInputFieldPolicy.revealReady(receipt,cap)==ready,"real shared animation fit flag and native dimensions");
                        if(ShopInputFieldPolicy.needsReplacement(open,skinned,currentCap,cap,receipt)){require(receipt[6]>=10&&ready,"never instantiate shared field while narrow");skinned=true;count++;}
                        if(progress==1)break;progress=UiExpandableSearch.advance(progress,true,dt);
                    }
                    require(count==(canOpen?1:0),"exactly one genuine upgrade for full animation when measurable");
                    if(count==1)upgraded++;else refused++;
                    open=false;
                    // While actually closing, changing font cap or repeatedly crossing the native
                    // minimum must never downgrade, recreate or produce another native event.
                    for(int frame=0;frame<512;frame++){
                        int[] receipt=UiExpandableSearch.fit(10,20,available,control,control,168,min,peer,progress);
                        require(!ShopInputFieldPolicy.needsReplacement(false,skinned,currentCap,cap+1,receipt),"no recreation while closing");
                        if(frame==2&&skinned){
                            var reopened=UiExpandableSearch.fit(10,20,available,control,control,168,min,peer,progress);
                            require(!ShopInputFieldPolicy.needsReplacement(true,true,currentCap,cap,reopened),"reverse same live themed field");
                            if(ShopInputFieldPolicy.revealReady(reopened,cap+1))require(ShopInputFieldPolicy.needsReplacement(true,true,currentCap,cap+1,reopened),"real font change only at measurable width");
                            reversed++;
                        }
                        if(progress==0)break;progress=UiExpandableSearch.advance(progress,false,dt);
                    }
                    if(skinned)require(!ShopInputFieldPolicy.needsReplacement(false,true,currentCap,cap,new int[13]),"closed only owner may remove, never downgrade");
                }
        require(upgraded>0&&refused>0&&reversed>0,"all animation classes exercised");
        System.out.println("ShopInputFieldPolicy: "+checks+" assertions; real shared animation "+upgraded+" upgrades, "+refused+" safe unfit cases, "+reversed+" reversals PASS");
    }
}

package com.qshop.client;

public final class ShopSurfaceLayoutTest {
    private static int rounded(int physical,int scale){return Math.max(1,Math.round((float)physical/scale));}
    public static void main(String[] args){
        final int[][] sizes={{1600,1000},{1280,720},{1920,1080}};
        for(int[] size:sizes)for(int scale=1;scale<=4;scale++){
            int vw=(size[0]+scale-1)/scale,vh=(size[1]+scale-1)/scale;
            int gap=rounded(28,scale),peer=rounded(6,scale),pad=ShopSurfaceLayout.headerInset(rounded(12,scale));
            int pw=280,tw=46,ph=200,top=(vh-ph)/2;
            int px=ShopSurfaceLayout.panelX(vw,tw,pw,gap),tx=ShopSurfaceLayout.tabX(px,tw,gap);
            int right=ShopSurfaceLayout.headerX(px,pw,pad,peer,0),hy=ShopSurfaceLayout.headerY(top,pad);
            check(px-(tx+tw)==gap,"gutter");
            check(px+pw-right-16==pad && hy-top==pad,"equal top/right insets");
            for(int i=1;i<=3;i++){
                int x=ShopSurfaceLayout.headerX(px,pw,pad,peer,i),next=ShopSurfaceLayout.headerX(px,pw,pad,peer,i-1);
                check(next-(x+16)==peer,"peer gap and distinct hits");
            }
            int gy=ShopSurfaceLayout.gridTop(top,pad,peer),rows=ShopSurfaceLayout.rows(top,ph,pad,peer,41,40);
            check(gy>=hy+16+peer,"no grid overlap");
            check(gy+(rows-1)*41+40<=top+ph-pad,"visible rows within layout");
            int chartX=tx+4,tradeX=ShopSurfaceLayout.tradeX(chartX,124,gap);
            check(tradeX-(chartX+124)==gap,"chart/confirm gutter");
            if(size[0]==1600&&size[1]==1000&&scale==3){
                check(vw==534&&vh==334,"fixture GUI3 viewport");
                check(px==154&&tx==99&&gap==9&&peer==2&&hy==71,"GUI3 recorded geometry");
                check(right==414&&ShopSurfaceLayout.headerX(px,pw,pad,peer,1)==396,"search/close");
                System.out.printf("GUI3 fixture: panel %d, sidebar %d, search %d, close %d, y=%d, width=16, gap=%d, inset=%d, gutter=%d%n",px,tx,396,right,hy,peer,pad,gap);
            }
        }
        System.out.println("12 layout cases passed");
        workspaceProperties();
        requesterPickerProperties();
        actionListProperties();
        System.out.println("Formal administrative frame/row geometry now checked by UI Lib checkFormWorkspace");
        System.out.println("Projection/occlusion exhaustive geometry contract now lives in UI Lib checkViewportProjection");

    }
    private static ShopSurfaceLayout.Clip clip(int x,int y,int w,int h){return ShopSurfaceLayout.Clip.box(x,y,w,h);}
    private static void workspaceProperties(){
        // The actual workspace algorithm and full density matrix are checked
        // by UiInspectorWorkspaceCheck in the library. This host only tests
        // primitive ABI pass-through and native quota conversions.
        int[] receipt=new int[32+35*4];receipt[0]=1;receipt[2]=24;receipt[3]=8;receipt[7]=6;
        int frame=32+8*4,content=32+9*4,grid=32+12*4,rail=32+13*4,action=32+25*4;
        System.arraycopy(new int[]{10,20,200,170},0,receipt,frame,4);
        System.arraycopy(new int[]{18,28,184,154},0,receipt,content,4);
        System.arraycopy(new int[]{18,54,184,120},0,receipt,grid,4);
        System.arraycopy(new int[]{202,54,6,120},0,receipt,rail,4);
        System.arraycopy(new int[]{250,164,120,18},0,receipt,action,4);
        var w=ShopSurfaceLayout.Store.fromReceipt(receipt);
        check(w!=null&&w.pad()==8&&w.verticalPad()==8&&w.densityPx()==24,"primitive density ABI");
        check(w.grid().equals(clip(18,54,184,120))&&w.list().equals(clip(18,28,184,154)),"host does not shave scrollbar from real row width");
        check(w.gridScrollLane().equals(clip(202,54,6,120))&&w.confirm().equals(clip(250,164,120,18)),"library receipt remains exact native hit shape");
        check(w.equals(ShopSurfaceLayout.Store.fromReceipt(receipt)),"stable receipt comparison");
        receipt[0]=2;receipt[12]=21;receipt[13]=26;receipt[14]=16;
        var v2=ShopSurfaceLayout.Store.fromReceipt(receipt);
        check(v2!=null&&v2.titleHeight()==21&&v2.headingBandH()==26,"V2 exact title-row versus rule band");
        int[] topControls={8,13,16,16,26,13,16,16,44,13,16,16,62,13,16,16},history={66,13,35,16};
        var exact=v2.withHeaderButtons(topControls,history,false);
        check(exact!=null&&exact.headerButton(0).equals(clip(62,13,16,16))&&exact.headerButton(3).equals(clip(8,13,16,16))&&exact.historyButton().equals(clip(66,13,35,16)),"native top/history widgets consume exact shared x,y,w,h");
        check(v2.withHeaderButtons(new int[0],history,false)==null,"missing actual native bound refuses V2");
        receipt[0]=0;check(ShopSurfaceLayout.Store.fromReceipt(receipt)==null,"unknown receipt version rejected");
        for(int cap:new int[]{0,1,2,3,99,10000,Integer.MAX_VALUE}){
            for(long quantity:new long[]{Long.MIN_VALUE,-1,0,1,2,20,10000,Integer.MAX_VALUE,Long.MAX_VALUE}){
                int bounded=ShopSurfaceLayout.boundedUnits(quantity,cap);
                check(ShopSurfaceLayout.sliderUnits(ShopSurfaceLayout.sliderFraction(bounded,cap),cap)==bounded,"exact integer slider round-trip");
            }
        }
        System.out.println("QShop primitive shared workspace adapter, unchanged native quota endpoints, exact committed fullscreen row and rail: PASS");
    }
    private static void requesterPickerProperties(){
        var model=new RequesterPickerSelectionModel();
        var a=RequesterPickerSelectionModel.candidate("shop","tab-a","offer-a",1,2,true,true);
        check(a!=null&&!model.matches(a),"no action before actual visible row selection");
        check(model.select(a)&&model.matches(a),"pure local selection matches its actual identity");
        check(!model.matches(RequesterPickerSelectionModel.candidate("shop","tab-a","offer-b",1,2,true,true)),"stale index cannot bind replacement UUID");
        check(!model.matches(RequesterPickerSelectionModel.candidate("shop","tab-b","offer-a",1,2,true,true)),"foreign category cannot bind");
        check(!model.matches(RequesterPickerSelectionModel.candidate("other","tab-a","offer-a",1,2,true,true)),"foreign shop cannot bind");
        check(!model.matches(RequesterPickerSelectionModel.candidate("shop","tab-a","offer-a",1,3,true,true)),"stale advisory row index rejected");
        check(!model.matches(RequesterPickerSelectionModel.candidate("shop","tab-a","offer-a",1,2,false,true)),"server-hidden tab cannot bind");
        check(!model.matches(RequesterPickerSelectionModel.candidate("shop","tab-a","offer-a",1,2,true,false)),"server-hidden offer cannot bind");
        check(!model.matches(RequesterPickerSelectionModel.candidate("shop","","offer-a",1,2,true,true)),"missing identity cannot bind");
        model.clear();check(!model.matches(a),"category/search/reopen cancellation clears selection");
        for(int i=0;i<10000;i++){
            var id=RequesterPickerSelectionModel.candidate("shop","t-"+(i%7),"e-"+i,i%7,i,true,true);
            model.select(id);
            check(model.matches(id)&&!model.matches(RequesterPickerSelectionModel.candidate("shop","t-"+(i%7),"other-"+i,i%7,i,true,true)),"actual selected identifier only");
            model.clear();check(!model.matches(id),"selection clear is not a binding");
        }
        int[] receipt=new int[32+35*4];receipt[0]=1;
        int[] assets={260,80,180,80},pay={260,100,80,60},get={360,100,80,60},action={260,220,180,18};
        System.arraycopy(assets,0,receipt,32+26*4,4);System.arraycopy(pay,0,receipt,32+27*4,4);
        System.arraycopy(get,0,receipt,32+28*4,4);System.arraycopy(action,0,receipt,32+25*4,4);
        var original=ShopSurfaceLayout.Store.fromReceipt(receipt);
        int[] plan=new int[20];System.arraycopy(new int[]{260,80,180,132},0,plan,8,4);
        var readonly=original.withReadonlyAssets(plan);
        check(readonly.assets().equals(clip(260,80,180,132))&&readonly.assetSide(true).equals(clip(260,100,80,112))&&readonly.assetSide(false).equals(clip(360,100,80,112)),"same real asset column widths, body extends only via shared panel plan");
        check(original.assets().equals(clip(260,80,180,80))&&readonly.confirm().equals(original.confirm()),"original trade and actual CTA geometry unchanged");
        plan[8]=259;check(original.withReadonlyAssets(plan).equals(original),"reject misaligned shared body receipt");
        System.out.println("Requester readonly identity and actual UI Lib asset receipt adapter: 20,013 checks PASS (pure host contract; no game transaction asserted).");
    }
    private static void actionListProperties(){
        int assertions=0;
        // Typed host receipt adapter: do not recompute shared positions. Even
        // a last-half logical native pixel must activate the actual row, not
        // its peer lane. Validate every click boundary, offsets and malformed ABI.
        for(int visible=1;visible<=4;visible++)for(int offset=0;offset<=4-visible;offset++){
            int[] a=new int[20+4*visible];a[0]=2;a[1]=24;a[2]=18;a[3]=visible;
            int[] base={20,30,160,70+18*visible,28,38,144,30,28,82,144,18*visible,172,82,6,18*visible};
            System.arraycopy(base,0,a,4,base.length);
            for(int j=0;j<visible;j++)System.arraycopy(new int[]{28,82+18*j,144,18},0,a,20+4*j,4);
            var menu=ShopSurfaceLayout.ActionList.parse(a);
            check(menu!=null&&menu.visible()==visible&&menu.inset()==24,"valid formal action list ABI");
            for(int j=0;j<visible;j++){
                var r=menu.row(j);
                check(menu.indexAt(r.x0(),r.y0(),offset)==offset+j,"inclusive row start");
                check(menu.indexAt(r.x1()-.1,r.y1()-.1,offset)==offset+j,"exact physical near edge selects row");
                check(menu.indexAt(r.x1(),r.y0()+1,offset)==-1,"rail outside row");
                check(menu.indexAt(r.x0(),r.y1(),offset)==(j==visible-1?-1:offset+j+1),"half-open row edges");
                assertions+=4;
            }
            a[0]=1;check(ShopSurfaceLayout.ActionList.parse(a)==null,"reject old/nonmatching popup ABI");
            a[0]=2;check(ShopSurfaceLayout.ActionList.parse(java.util.Arrays.copyOf(a,a.length-1))==null,"reject incomplete popup hit geometry");
            assertions+=3;
        }
        System.out.println("Formal V2 genuine modal-list receipt boundaries and unknown/partial refusal: "+assertions+" assertions PASS");
    }
    private static void check(boolean pass,String label){if(!pass)throw new AssertionError(label);}
}

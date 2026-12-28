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
    }
    private static void check(boolean pass,String label){if(!pass)throw new AssertionError(label);}
}

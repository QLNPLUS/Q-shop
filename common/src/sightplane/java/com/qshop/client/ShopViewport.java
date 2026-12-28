package com.qshop.client;

import com.qshop.client.presentation.ShopUi;
import java.util.ArrayList;
import java.util.List;
import static com.qshop.client.ShopSurfaceLayout.Clip;

/** Optional-library primitive adapter; no host projection/partition algorithm. */
final class ShopViewport{
    private ShopViewport(){}
    static int[] pack(Clip clip){return new int[]{clip.x0(),clip.y0(),Math.max(0,clip.x1()-clip.x0()),Math.max(0,clip.y1()-clip.y0())};}
    static Clip rect(int[] a,int at){return Clip.box(a[at],a[at+1],a[at+2],a[at+3]);}
    static final class Occlusion{
        private final int width,height,fw,fh;
        private final double local,gui;
        private final int[] covers;
        private final boolean valid;
        Occlusion(int width,int height,int fw,int fh,double local,double gui,Clip... logicalCovers){
            this.width=width;this.height=height;this.fw=fw;this.fh=fh;this.local=local;this.gui=gui;
            covers=new int[logicalCovers.length*4];
            boolean complete=true;
            for(int i=0;i<logicalCovers.length;i++){
                int[] actual=project(logicalCovers[i]);
                if(actual!=null&&actual.length==4)System.arraycopy(actual,0,covers,4*i,4);
                else complete=false;
            }
            valid=complete;
        }
        private int[] project(Clip logical){return ShopUi.projectRect(width,height,local,gui,fw,fh,pack(logical));}
        List<Clip> exposed(Clip logical){
            if(!valid)return List.of();
            var source=project(logical);if(source==null||source.length!=4)return List.of();
            var a=ShopUi.subtractRects(source,covers);if(a==null||a.length%4!=0)return List.of();
            var out=new ArrayList<Clip>();
            for(int i=0;i<a.length;i+=4)out.add(rect(a,i));
            return List.copyOf(out);
        }
    }
}

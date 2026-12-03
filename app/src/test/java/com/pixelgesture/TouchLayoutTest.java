package com.pixelgesture;

import org.junit.Test;

import static com.pixelgesture.TouchGesture.*;
import static org.junit.Assert.*;

public class TouchLayoutTest {
    @Test public void landscapeNotchAndSideNavigationRemainUntouched() {
        TouchLayout.Box[] p=TouchLayout.plan(900,480,44,0,26,20,1,32,31);
        for (TouchLayout.Box b:p) if(b!=null) {
            assertTrue(b.x >= 44 && b.x+b.w <= 874 && b.y >= 0 && b.y+b.h <= 460);
        }
        assertEquals(44,p[LEFT].x); assertEquals(874,p[RIGHT].x+p[RIGHT].w);
    }
    @Test public void wideEdgesDoNotOverlapEitherCornerOrBottom() {
        TouchLayout.Box[] p=TouchLayout.plan(400,720,0,24,0,36,1,40,31);
        assertTrue(p[LEFT].y >= p[TOP_LEFT].y + p[TOP_LEFT].h);
        assertTrue(p[RIGHT].y >= p[TOP_RIGHT].y + p[TOP_RIGHT].h);
        assertTrue(p[LEFT].y+p[LEFT].h <= p[BOTTOM].y);
    }
    @Test public void tinyScreensNeverOverflowOrOverbookTouchZones() {
        for (int w:new int[]{1,10,60,130,320,1080}) for(int h:new int[]{1,10,80,180,400,2400})
            for (int flags=0;flags<32;flags++) for (int edge:new int[]{12,40}) {
                TouchLayout.Box[] p=TouchLayout.plan(w,h,0,0,0,0,1,edge,flags);
                for (int i=0;i<p.length;i++) {
                    TouchLayout.Box a=p[i]; if(a==null) continue;
                    assertTrue(a.w>0 && a.h>0 && a.x>=0 && a.y>=0 && a.x+a.w<=w && a.y+a.h<=h);
                    for (int j=i+1;j<p.length;j++) {
                        TouchLayout.Box b=p[j]; if(b!=null) assertTrue(a.x+a.w<=b.x || b.x+b.w<=a.x
                                || a.y+a.h<=b.y || b.y+b.h<=a.y);
                    }
                }
            }
    }
    @Test public void disabledZonesReturnTheirAreaForOtherActions() {
        TouchLayout.Box[] both=TouchLayout.plan(420,840,0,40,0,32,1,40,31);
        TouchLayout.Box[] side=TouchLayout.plan(420,840,0,40,0,32,1,40,1);
        assertTrue(side[LEFT].h > both[LEFT].h); assertNull(side[BOTTOM]); assertNull(side[TOP_LEFT]);
    }
    @Test public void noSpaceMeansNoWindowAndNoFullscreenSentinel() {
        for(TouchLayout.Box b:TouchLayout.plan(40,400,30,10,30,10,3,18,31)) assertNull(b);
    }
}

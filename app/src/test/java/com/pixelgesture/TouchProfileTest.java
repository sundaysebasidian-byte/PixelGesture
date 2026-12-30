package com.pixelgesture;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public final class TouchProfileTest implements TouchGesture.Output {
    private final List<String> fired = new ArrayList<>();
    private final TouchGesture g = new TouchGesture(TouchGesture.LEFT, this);
    private long holdAt;
    @Override public void fire(String key) { fired.add(key); }
    @Override public void scheduleHold(long at) { holdAt=at; }
    @Override public void cancelHold() {}
    @Override public void scheduleDouble(long at) {}
    @Override public void cancelDouble() {}
    private void configure(String sensitivity,String timing,int mask) {
        g.configure(8,100,TouchProfile.swipeDp(sensitivity),1200,TouchProfile.betweenTaps(timing,300),mask);
    }
    private void swipe(int dx,long at) {g.down(0,0,at);g.up(dx,0,at+40);}
    private void tap(long at) {g.down(0,0,at);g.up(0,0,at+30);}

    @Test public void shorterAndLongerAreRealSwipesNotLabels() {
        configure(TouchProfile.STANDARD,TouchProfile.SYSTEM,1);swipe(48,100);assertTrue(fired.isEmpty());
        configure(TouchProfile.SHORTER,TouchProfile.SYSTEM,1);swipe(48,200);assertEquals(1,fired.size());
        configure(TouchProfile.STANDARD,TouchProfile.SYSTEM,1);swipe(65,300);assertEquals(2,fired.size());
        configure(TouchProfile.LONGER,TouchProfile.SYSTEM,1);swipe(65,400);assertEquals(2,fired.size());
        swipe(72,500);assertEquals(3,fired.size());
    }

    @Test public void relaxedTimingAdds150msAndPreservesSystemLongPress() {
        configure(TouchProfile.STANDARD,TouchProfile.SYSTEM,1<<3);tap(100);tap(500);assertTrue(fired.isEmpty());g.cancel();
        configure(TouchProfile.STANDARD,TouchProfile.RELAXED,(1<<3)|(1<<5));tap(1000);tap(1400);assertEquals(AppConfig.LEFT_DOUBLE,fired.get(0));
        g.down(0,0,2000);assertEquals(3200,holdAt);g.up(0,0,3000);assertEquals(1,fired.size());
        assertEquals(300,TouchProfile.betweenTaps(TouchProfile.SYSTEM,300));
        assertEquals(450,TouchProfile.betweenTaps(TouchProfile.RELAXED,300));
        assertEquals(56,TouchProfile.swipeDp(TouchProfile.STANDARD));
    }

    @Test public void invalidProfileDefaultsAndRebindingCancelsExactPendingInput() {
        assertFalse(TouchProfile.validSensitivity("fastest"));assertFalse(TouchProfile.validTiming(null));
        assertEquals(56,TouchProfile.swipeDp("fastest"));assertEquals(350,TouchProfile.betweenTaps("?",350));
        configure(TouchProfile.STANDARD,TouchProfile.SYSTEM,1<<5);g.down(0,0,1000);
        configure(TouchProfile.SHORTER,TouchProfile.SYSTEM,1<<5);g.onHold();g.up(0,0,2400);assertTrue(fired.isEmpty());
    }
}

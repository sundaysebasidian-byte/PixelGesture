package com.pixelgesture;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.pixelgesture.AppConfig.*;
import static com.pixelgesture.TouchGesture.*;
import static org.junit.Assert.*;

public class TouchGestureTest implements TouchGesture.Output {
    final List<String> fired = new ArrayList<>();
    TouchGesture g;
    int holdPosts, holdCancels, doublePosts;
    long holdAt = -1, doubleAt = -1;
    public void fire(String key) { fired.add(key); }
    public void scheduleHold(long at) { holdPosts++; holdAt = at; }
    public void cancelHold() { holdCancels++; holdAt = -1; }
    public void scheduleDouble(long at) { doublePosts++; doubleAt = at; }
    public void cancelDouble() { doubleAt = -1; }

    void setup(int side, int holdMs, String... keys) {
        g = new TouchGesture(side, this);
        int mask = 0;
        for (String k : keys) {
            int i = Arrays.asList(KEYS[side]).indexOf(k);
            assertTrue(i >= 0);
            mask |= 1 << i;
        }
        g.configure(8, 100, 56, holdMs, 300, mask);
    }
    void tap(int x, int y, long t) { g.down(x,y,t); g.up(x,y,t+30); }
    void swipe(int dx, int dy) { g.down(400,500,1000); g.up(400+dx,500+dy,1130); }
    void expect(String... keys) { assertEquals(Arrays.asList(keys), fired); }

    @Test public void distantTouchesAreNotDoubleOnFullHeightSide() {
        setup(LEFT,500,LEFT_DOUBLE); tap(3,30,100); tap(2,900,200); expect();
    }
    @Test public void tripleCannotDriftThroughPairwiseCloseTaps() {
        setup(LEFT,500,LEFT_TRIPLE); tap(0,0,100); tap(0,75,180); tap(0,150,260); expect();
    }
    @Test public void dragThenReturnIsNeverASecondTap() {
        setup(LEFT,500,LEFT_DOUBLE); tap(2,2,100); g.down(2,2,180); g.sample(100,2); g.up(2,2,210); expect();
    }
    @Test public void diagonalJitterBeyondTouchSlopIsNotStationary() {
        setup(LEFT,500,LEFT_LONG); g.down(1,1,100); g.sample(8,8); g.onHold(); g.up(8,8,720); expect();
    }
    @Test public void samplesCancelOnlyOneQueuedHold() {
        setup(LEFT,500,LEFT_LONG); g.down(1,1,100);
        for (int i = 10; i < 1000; i++) g.sample(i,1);
        assertEquals(1,holdPosts); assertEquals(1,holdCancels);
    }
    @Test public void swipeOnlyProfileNeverTouchesTimerQueue() {
        setup(LEFT,500,LEFT_IN); for (int i = 0; i < 1000; i++) swipe(100,0);
        assertEquals(1000,fired.size()); assertEquals(0,holdPosts+holdCancels+doublePosts);
    }
    @Test public void staleUpOrUpAfterSecondPointerCannotAct() {
        setup(LEFT,500,LEFT_IN,LEFT_LONG); g.up(200,0,200); g.down(0,0,300);
        g.cancel(); g.onHold(); g.up(200,0,900); expect();
    }
    @Test public void thirdDownHoldsDoublePendingUntilUp() {
        setup(LEFT,500,LEFT_DOUBLE,LEFT_TRIPLE); tap(0,0,100); tap(0,0,200);
        assertEquals(530,doubleAt); g.down(0,0,500); g.onDoubleTimeout(); expect();
        g.up(0,0,575); expect(LEFT_TRIPLE);
    }
    @Test public void anIntentionalHoldDoesNotAlsoTriggerDelayedDouble() {
        setup(LEFT,500,LEFT_DOUBLE,LEFT_TRIPLE,LEFT_LONG); tap(0,0,100); tap(0,0,200);
        g.down(0,0,440); g.onDoubleTimeout(); g.onHold(); g.up(0,0,1010); expect(LEFT_LONG);
    }
    @Test public void completeDoubleFiresIfNextDownIsFarAndRecentlyDelivered() {
        setup(LEFT,500,LEFT_DOUBLE,LEFT_TRIPLE); tap(0,0,100); tap(0,0,200); tap(0,205,270);
        g.onDoubleTimeout(); expect(LEFT_DOUBLE);
    }
    @Test public void delayedUpRecoversLongByEventTimeWithoutTimerDispatch() {
        setup(LEFT,600,LEFT_LONG); g.down(0,0,2000); assertEquals(2600,holdAt);
        g.up(0,0,2601); g.onHold(); expect(LEFT_LONG);
    }
    @Test public void systemLongPressDelayHonored() {
        setup(LEFT,1200,LEFT_LONG); g.down(0,0,400); assertEquals(1600,holdAt); g.up(0,0,1060); expect();
    }
    @Test public void nonTapDurationDoesNotGrowWithLongAccessibilityDelay() {
        setup(LEFT,1500,LEFT_DOUBLE); g.down(0,0,100); g.up(0,0,1100); tap(0,0,1150); expect();
    }
    @Test public void noTimerForUnboundDoubleInTripleOnlyMode() {
        setup(BOTTOM,500,BOTTOM_TRIPLE); tap(0,0,90); tap(0,0,170); assertEquals(0,doublePosts);
        tap(0,0,250); expect(BOTTOM_TRIPLE);
    }
    @Test public void adjacentTravelDirectionBeatsAMostlyStraightDiagonal() {
        setup(LEFT,500,LEFT_IN,LEFT_IN_DOWN,LEFT_DOWN); swipe(300,60); swipe(60,300); expect(LEFT_IN,LEFT_DOWN);
    }
    @Test public void configuredDiagonalStillWinsInsideAngleCone() {
        setup(RIGHT,500,RIGHT_IN,RIGHT_UP,RIGHT_IN_UP); swipe(-72,-68); expect(RIGHT_IN_UP);
    }
    @Test public void exactDiagonalFallsBackToPrimaryEnabledAxis() {
        setup(LEFT,500,LEFT_IN); swipe(62,62); expect(LEFT_IN);
        fired.clear(); setup(RIGHT,500,RIGHT_DOWN); swipe(-62,62); expect(RIGHT_DOWN);
    }
    @Test public void bottomAndCornerTieRemainReachable() {
        setup(BOTTOM,500,BOTTOM_UP); swipe(-56,-56); expect(BOTTOM_UP);
        fired.clear(); setup(TOP_RIGHT,500,TOP_RIGHT_DOWN); swipe(56,56); expect(TOP_RIGHT_DOWN);
    }
    @Test public void preferenceChangeAndInterruptClearAllPendingActions() {
        setup(RIGHT,500,RIGHT_DOUBLE,RIGHT_TRIPLE,RIGHT_LONG); tap(0,0,100); tap(0,0,180);
        g.configure(8,100,56,500,300,255); g.onDoubleTimeout(); g.down(0,0,400); g.cancel(); g.onHold(); expect();
    }
    @Test public void allThirtyTouchBindingsAreIndividuallyReachable() {
        for (int side = 0; side < KEYS.length; side++) {
            for (String key : KEYS[side]) {
                fired.clear(); setup(side,500,key);
                if (key.endsWith("_long")) { g.down(0,0,100); g.onHold(); g.up(0,0,640); }
                else if (key.endsWith("_double") || key.endsWith("_triple")) {
                    tap(0,0,100); tap(0,0,170); if (key.endsWith("_triple")) tap(0,0,240);
                } else if (key.startsWith("top_")) swipe(0,80);
                else if (key.startsWith("bottom_")) {
                    int x = key.contains("left") ? -80 : key.contains("right") ? 80 : 0;
                    swipe(x, key.contains("up") ? -80 : 0);
                } else {
                    int x = key.contains("_in") ? (side == LEFT ? 80 : -80) : 0;
                    swipe(x, key.contains("up") ? -80 : key.contains("down") ? 80 : 0);
                }
                expect(key);
            }
        }
    }
}

package com.pixelgesture;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static com.pixelgesture.AppConfig.*;
import static com.pixelgesture.TouchGesture.*;
import static org.junit.Assert.*;

public final class PracticeGestureTest {
    static final class Display implements TouchGesture.Output {
        final List<String> recognized = new ArrayList<>();
        long hold = -1, multi = -1;
        @Override public void fire(String key) { recognized.add(key); }
        @Override public void scheduleHold(long at) { hold = at; }
        @Override public void cancelHold() { hold = -1; }
        @Override public void scheduleDouble(long at) { multi = at; }
        @Override public void cancelDouble() { multi = -1; }
    }
    static PracticeGesture zone(int side, int mask, int distance, Display display) {
        PracticeGesture p = new PracticeGesture(side, display);
        p.input().configure(8, 100, distance, 500, 300, mask);
        return p;
    }
    static void stroke(PracticeGesture p, float dx, float dy) {
        p.input().down(100, 100, 1000);
        p.input().sample(100+dx/2, 100+dy/2);
        p.input().up(100+dx, 100+dy, 1100);
    }
    static void tap(PracticeGesture p, long at) {
        p.input().down(100,100,at);
        p.input().up(100,100,at+30);
    }
    @Test public void configuredLeftAndRightUseSameRealClassifier() {
        Display l = new Display(), r = new Display();
        stroke(zone(LEFT,1,56,l),60,0);
        stroke(zone(RIGHT,1,56,r),-60,0);
        assertEquals(java.util.Arrays.asList(LEFT_IN),l.recognized);
        assertEquals(java.util.Arrays.asList(RIGHT_IN),r.recognized);
    }
    @Test public void unconfiguredAndWrongDirectionCannotReportAResult() {
        Display none = new Display(), wrong = new Display();
        stroke(zone(LEFT,0,42,none),100,0);
        stroke(zone(LEFT,1,42,wrong),-100,0);
        assertTrue(none.recognized.isEmpty());
        assertTrue(wrong.recognized.isEmpty());
    }
    @Test public void currentSensitivityChangesActualRehearsalThreshold() {
        Display shortOne=new Display(),longOne=new Display();
        stroke(zone(LEFT,1,TouchProfile.swipeDp(TouchProfile.SHORTER),shortOne),50,0);
        stroke(zone(LEFT,1,TouchProfile.swipeDp(TouchProfile.LONGER),longOne),50,0);
        assertEquals(1,shortOne.recognized.size());assertTrue(longOne.recognized.isEmpty());
    }
    @Test public void bottomAndBothCornersUseActualZoneRules() {
        Display b=new Display(),l=new Display(),r=new Display();
        stroke(zone(BOTTOM,1,56,b),0,-70);
        stroke(zone(TOP_LEFT,1,56,l),0,70);
        stroke(zone(TOP_RIGHT,1,56,r),0,70);
        assertEquals(BOTTOM_UP,b.recognized.get(0));
        assertEquals(TOP_LEFT_DOWN,l.recognized.get(0));
        assertEquals(TOP_RIGHT_DOWN,r.recognized.get(0));
    }
    @Test public void retirementCancelsHoldAndRejectsLateTimeoutsAndSamples() {
        Display old=new Display(), latest=new Display();
        PracticeGesture first=zone(LEFT,1<<5,56,old);
        first.input().down(100,100,100);
        assertEquals(600,old.hold);
        first.retire();assertEquals(-1,old.hold);
        first.holdTimeout();first.input().up(100,100,999);
        first.input().down(100,100,2000);first.holdTimeout();
        assertTrue(old.recognized.isEmpty());assertEquals(-1,old.hold);
        PracticeGesture next=zone(RIGHT,1,56,latest);stroke(next,-70,0);
        assertEquals(RIGHT_IN,latest.recognized.get(0));
    }
    @Test public void retirementCancelsPendingDoubleAndGenuineCurrentDoubleWorks() {
        Display old=new Display(), active=new Display();
        PracticeGesture previous=zone(LEFT,(1<<3)|(1<<4),56,old);
        tap(previous,100);tap(previous,200);assertEquals(530,old.multi);
        previous.retire();previous.multiTimeout();assertEquals(-1,old.multi);
        assertTrue(old.recognized.isEmpty());
        PracticeGesture current=zone(LEFT,(1<<3)|(1<<4),56,active);
        tap(current,100);tap(current,200);current.multiTimeout();
        assertEquals(java.util.Arrays.asList(LEFT_DOUBLE),active.recognized);
    }
    @Test public void malformedSampleAndCancelAreNeverRecognized() {
        Display d=new Display();PracticeGesture p=zone(LEFT,1|(1<<5),56,d);
        p.input().down(100,100,100);p.input().sample(Float.NaN,100);p.input().up(180,100,200);
        p.input().down(100,100,300);p.input().cancel();p.holdTimeout();
        assertTrue(d.recognized.isEmpty());assertEquals(-1,d.hold);
    }
}

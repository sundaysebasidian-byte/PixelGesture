package com.pixelgesture;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static com.pixelgesture.AppConfig.*;
import static com.pixelgesture.TouchGesture.*;
import static org.junit.Assert.*;

/** Same exact tests compile against old and new recognizer. */
public final class TouchGestureDefectTest implements TouchGesture.Output {
    private final List<String> fired = new ArrayList<>();
    private final TouchGesture g = new TouchGesture(LEFT, this);
    @Override public void fire(String gesture) { fired.add(gesture); }
    @Override public void scheduleHold(long at) {}
    @Override public void cancelHold() {}
    @Override public void scheduleDouble(long at) {}
    @Override public void cancelDouble() {}
    private void tap(long at) { g.down(0,0,at);g.up(0,0,at+30); }

    @Test public void backwardDownCannotFirePreviouslyPendingDouble() {
        g.configure(8,100,56,500,300,(1<<3)|(1<<4));
        tap(100);tap(200);g.down(0,0,160);g.onDoubleTimeout();g.up(0,0,190);
        assertTrue(fired.toString(), fired.isEmpty());
    }

    @Test public void nanUpCannotBecomeACompletedHold() {
        g.configure(8,100,56,500,300,1<<5);
        g.down(0,0,100);g.up(Float.NaN,0,800);g.onHold();
        assertTrue(fired.toString(), fired.isEmpty());
    }

    @Test public void malformedIntermediateSampleCannotCompleteSwipeEvenAfterMoving() {
        g.configure(8,100,56,500,300,1);
        g.down(0,0,100);g.sample(20,0);g.sample(Float.POSITIVE_INFINITY,0);g.up(100,0,250);
        assertTrue(fired.toString(), fired.isEmpty());
    }
    @Test public void backwardsReplacementDownCannotOwnASwipe() {
        g.configure(8,100,56,500,300,1);
        g.down(0,0,500);g.down(0,0,100);g.up(100,0,200);
        assertTrue(fired.toString(), fired.isEmpty());
    }
}

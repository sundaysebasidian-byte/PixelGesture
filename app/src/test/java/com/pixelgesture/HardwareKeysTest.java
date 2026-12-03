package com.pixelgesture;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class HardwareKeysTest implements HardwareKeys.Output {
    final List<Integer> actions = new ArrayList<>();
    final HardwareKeys keys = new HardwareKeys(this);
    // Distinguish normal audio steps from gesture IDs.
    public void volume(boolean up) { actions.add(up ? 100 : -100); }
    public void gesture(int id) { actions.add(id); }
    private void enabled(int mask) { keys.configure(mask,0); }
    private boolean down(boolean up,long t) { return event(1,up,true,false,0,t,t); }
    private boolean up(boolean up,long d,long t) { return event(1,up,false,false,0,d,t); }
    private boolean event(int dev,boolean up,boolean press,boolean cancel,int rep,long d,long t) {
        return keys.key(dev,up,press,cancel,rep,d,t);
    }
    private void tap(boolean raise,long t) { assertTrue(down(raise,t)); assertTrue(up(raise,t,t+30)); }
    private void out(Integer... expected) { assertEquals(Arrays.asList(expected),actions); }
    @Test public void disabledAndOtherDirectionPassThrough() {
        enabled(0); assertFalse(down(true,1)); enabled(HardwareKeys.UP_LONG);
        assertFalse(down(false,5)); assertFalse(up(false,5,100)); out();
    }
    @Test public void loneLongBindingPreservesShortNativeStep() {
        enabled(HardwareKeys.UP_LONG | HardwareKeys.DOWN_LONG);
        tap(true,100); tap(false,200); keys.tick(900); out(100,-100);
    }
    @Test public void loneTapGetsOneStepAfterDoubleWindow() {
        enabled(HardwareKeys.UP_DOUBLE); tap(true,0); out(); keys.tick(390); out();
        keys.tick(391); keys.tick(1000); out(100); assertEquals(HardwareKeys.NEVER,keys.deadline());
    }
    @Test public void secondDownAtBoundaryCompletesDoubleWithoutVolume() {
        enabled(HardwareKeys.UP_DOUBLE); tap(true,1000); down(true,1390); keys.tick(1391);
        up(true,1390,1460); keys.tick(5000); out(HardwareKeys.UP_DOUBLE);
    }
    @Test public void lateSecondTapProducesTwoVolumeSteps() {
        enabled(HardwareKeys.DOWN_DOUBLE); tap(false,100); tap(false,491); keys.tick(1500); out(-100,-100);
    }
    @Test public void oppositesDoNotEatOrReorderOrdinaryTaps() {
        enabled(HardwareKeys.UP_DOUBLE|HardwareKeys.DOWN_DOUBLE); tap(true,1000);
        tap(false,1100); tap(true,1220); keys.tick(2000); out(100,-100,100);
    }
    @Test public void orphanUpCannotTriggerOrPoisonDouble() {
        enabled(HardwareKeys.UP_DOUBLE); assertFalse(up(true,0,200)); tap(true,210); keys.tick(900); out(100);
    }
    @Test public void canceledHoldFiresNeitherGestureNorVolumeEvenWhenUpArrivesLate() {
        enabled(HardwareKeys.UP_LONG); down(true,200); assertTrue(event(1,true,false,true,0,200,1200));
        keys.tick(2000); out();
    }
    @Test public void canceledSecondTapPreservesOnlyFirstCompletedTap() {
        enabled(HardwareKeys.DOWN_DOUBLE); tap(false,100); down(false,300);
        event(1,false,false,true,0,300,332); keys.tick(1100); out(-100);
    }
    @Test public void elapsedEventTimesFireLongIfMainThreadTimerWasLate() {
        enabled(HardwareKeys.DOWN_LONG); down(false,100); up(false,100,900);
        keys.tick(1200); out(HardwareKeys.DOWN_LONG);
    }
    @Test public void lateMainThreadIdenticalDeliveryDoesNotTurnSlowTapsIntoADouble() {
        enabled(HardwareKeys.UP_DOUBLE); tap(true,100); tap(true,5000); keys.tick(5500); out(100,100);
    }
    @Test public void timerAndKeyRepeatDoNotRefireLong() {
        enabled(HardwareKeys.DOWN_LONG); down(false,100); keys.tick(749); out(); keys.tick(750);
        event(1,false,true,false,1,100,801); keys.tick(950); up(false,100,1000);
        out(HardwareKeys.DOWN_LONG);
    }
    @Test public void shortPressFollowedByHoldDoesNotLoseTheCompletedTap() {
        enabled(HardwareKeys.UP_DOUBLE|HardwareKeys.UP_LONG); tap(true,1000); down(true,1250);
        keys.tick(1900); up(true,1250,2000); out(100,HardwareKeys.UP_LONG);
    }
    @Test public void unboundLongRestoresSystemRepeatWithoutDoubleCountingUp() {
        enabled(HardwareKeys.UP_DOUBLE); down(true,0); event(1,true,true,false,1,0,400);
        event(1,true,true,false,1,0,400); event(1,true,true,false,2,0,480);
        up(true,0,520); out(100,100,100);
    }
    @Test public void repeatedDownWithoutAutoRepeatCountDoesNotDuplicateHold() {
        enabled(HardwareKeys.UP_LONG); down(true,100); event(1,true,true,false,0,100,300);
        assertEquals(750,keys.deadline()); keys.tick(750); out(HardwareKeys.UP_LONG);
    }
    @Test public void chordSuppressesNativeStepsAndIndividualActions() {
        enabled(31); down(true,100); down(false,350); keys.tick(1000);
        event(1,true,true,false,2,100,1100); up(true,100,1200); up(false,350,1250);
        keys.tick(2000); out(HardwareKeys.CHORD);
    }
    @Test public void chordOnlyStillAllowsOrdinaryVolumeAndSingleHold() {
        enabled(HardwareKeys.CHORD); tap(true,100); down(false,1000);
        event(1,false,true,false,1,1000,1400); event(1,false,true,false,2,1000,1570);
        up(false,1000,1590); out(100,-100,-100,-100); // One initial and both delivered autorepeats.
    }
    @Test public void staleHeldKeyCannotFormChordAfterConfiguredLongHasFired() {
        enabled(HardwareKeys.CHORD|HardwareKeys.UP_LONG); down(true,0); keys.tick(650);
        down(false,1000); up(false,1000,1100); up(true,0,2000); out(HardwareKeys.UP_LONG,-100);
    }
    @Test public void heldLongKeyDoesNotCountAsAShortTapForDoubleOnly() {
        enabled(HardwareKeys.DOWN_DOUBLE); down(false,10); up(false,10,720);
        tap(false,760); keys.tick(2000); out(-100,-100);
    }
    @Test public void separateInputDevicesCannotCompleteEachOthersChordOrDouble() {
        enabled(31); event(3,true,true,false,0,100,100); event(4,false,true,false,0,120,120);
        event(4,false,false,false,0,120,200); event(3,true,false,false,0,100,220);
        event(4,true,true,false,0,300,300); event(4,true,false,false,0,300,320);
        keys.tick(1000); assertEquals(3,actions.size()); assertEquals(2,Collections.frequency(actions,100));
        assertEquals(1,Collections.frequency(actions,-100));
    }
    @Test public void pauseDrainsOriginalUpAndSuppressesPendingAction() {
        enabled(31); down(true,200); keys.configure(0,320); assertTrue(keys.hasHeld());
        assertFalse(down(false,350)); keys.tick(900); assertTrue(up(true,200,1000));
        assertFalse(keys.hasHeld()); out();
    }
    @Test public void droppedUpOnDetachedDeviceCannotKeepFilterAfterPauseForever() {
        enabled(31); down(false,100); keys.configure(0,200); keys.tick(10200);
        assertFalse(keys.hasHeld()); assertEquals(HardwareKeys.NEVER,keys.deadline()); out();
    }
    @Test public void rebindCannotRunTheNewActionForAnOldTapOrHeldKey() {
        enabled(31); tap(true,100); down(true,280); keys.configure(31,300);
        keys.tick(1980); up(true,280,2000); out(100);
    }
    @Test public void replacingLostUpRejectsOldReleaseAndRecoversNewPress() {
        enabled(HardwareKeys.UP_LONG); down(true,100); down(true,300); assertTrue(up(true,100,400));
        assertTrue(up(true,300,410)); keys.tick(800); out(100);
    }
    @Test public void fifthDeviceFallsBackToAndroidAndIdleSlotsRecycle() {
        enabled(31); for (int i=0;i<4;i++) assertTrue(event(i,true,true,false,0,100,100));
        assertFalse(event(4,true,true,false,0,101,101)); keys.clear();
        assertTrue(event(4,true,true,false,0,200,200)); assertTrue(event(4,true,false,false,0,200,240));
        keys.tick(1000); out(100);
    }
    @Test public void maxVolumeOppositeUnboundDownFlushesCapturedUpFirst() {
        enabled(HardwareKeys.UP_DOUBLE); tap(true,1000); assertFalse(down(false,1100));
        // Dispatch the uncaptured key exactly as the audio framework would.
        volume(false); keys.tick(2000); out(100,-100);
        int level=10; for (int step: actions) level=Math.max(0, Math.min(10,level+Integer.signum(step)));
        assertEquals(9,level);
    }
    @Test public void minVolumeOppositeUnboundUpFlushesCapturedDownFirst() {
        enabled(HardwareKeys.DOWN_DOUBLE); tap(false,1000); assertFalse(down(true,1100));
        volume(true); keys.tick(2000); out(-100,100);
        int level=0; for (int step: actions) level=Math.max(0, Math.min(10,level+Integer.signum(step)));
        assertEquals(1,level);
    }
    @Test public void unrelatedRemapDeliversAnAlreadyCompletedOrdinaryTap() {
        enabled(HardwareKeys.UP_DOUBLE); tap(true,1000);
        keys.configure(HardwareKeys.UP_DOUBLE|HardwareKeys.DOWN_LONG,1100);
        keys.tick(2000); out(100);
    }
}

package com.pixelgesture;

import org.junit.Test;
import static org.junit.Assert.*;

public class HardwareShakeTest {
    private final HardwareShake shake = new HardwareShake();
    boolean sample(long ms, float x, float y, float z) {
        return shake.sample(ms*1_000_000L,ms*1_000_000L,x,y,z);
    }
    @Test public void noFirstSampleActionEvenIfSensorStartsMidMotion() {
        assertFalse(sample(5_000,45,0,0));
    }
    @Test public void oneBumpAndSettlingCannotTriggerScreenshot() {
        assertFalse(sample(1000,0,0,9.81f)); assertFalse(sample(1060,16,0,9.81f));
        assertFalse(sample(1120,0,0,9.81f)); assertFalse(sample(1180,0,0,9.81f));
    }
    @Test public void singleLargeImpactDoesNotTurnItsOwnGravityDriftIntoASecondPulse() {
        sample(1000,0,0,10); assertFalse(sample(1060,0,90,10));
        for (int i=0;i<10;i++) assertFalse(sample(1120+i*60,0,0,10));
    }
    @Test public void opposingPulsesAcrossAnyAxisFireOnlyOnceDuringCooldown() {
        assertFalse(sample(1000,0,0,10)); assertFalse(sample(1060,0,13,10)); assertTrue(sample(1120,0,-13,10));
        for (int i=0;i<10;i++) assertFalse(sample(1180+i*60,0,i%2==0?25:-25,10));
    }
    @Test public void firstShakeSoonAfterBootDoesNotWaitForSystemUptimeOneSecond() {
        assertFalse(sample(1,0,0,10)); assertFalse(sample(61,16,0,10)); assertTrue(sample(121,-16,0,10));
    }
    @Test public void outOfOrderPacketCannotCompleteReversal() {
        sample(1000,0,0,10); sample(1080,15,0,10);
        assertFalse(sample(1060,-15,0,10)); assertTrue(sample(1150,-15,0,10));
    }
    @Test public void staleBatchedPacketsAfterWakeDoNotLaunchAction() {
        sample(1000,0,0,10); sample(1060,15,0,10);
        assertFalse(shake.sample(1120_000000L,3000_000000L,-15,0,10));
        assertFalse(sample(3010,-15,0,10));
    }
    @Test public void gapRebasesGravityAfterSuspend() {
        sample(1000,0,0,10); sample(1080,16,0,10); assertFalse(sample(2100,-16,0,10));
    }
    @Test public void invalidSensorSampleDoesNotPoisonFollowingSequence() {
        sample(1000,0,0,10); assertFalse(sample(1020,Float.NaN,0,10));
        assertFalse(sample(1080,16,0,10)); assertTrue(sample(1140,-16,0,10));
    }
    @Test public void unregisterOrInterruptCannotJoinTwoHalfGestures() {
        sample(1000,0,0,10); sample(1080,20,0,10); shake.reset(); assertFalse(sample(1140,-20,0,10));
    }
    @Test public void typicalStationaryTraceHasNoFalseTriggers() {
        for(int i=0;i<4000;i++) assertFalse(sample(i*60, (i%5)*.18f,(i%7)*.12f,9.8f+(i%3)*.13f));
    }
    @Test public void rebindingRejectsBufferedSamplesBeforeNewOwnerBoundary() {
        sample(1000,0,0,10); sample(1060,16,0,10);
        shake.resetAt(1120_000000L);
        assertFalse(shake.sample(1080_000000L,1125_000000L,0,0,10));
        assertFalse(shake.sample(1090_000000L,1125_000000L,20,0,10));
        assertFalse(shake.sample(1120_000000L,1125_000000L,-20,0,10));
        assertFalse(sample(1160,-20,0,10));
        shake.resetAt(1200_000000L);
        assertFalse(sample(1200,0,0,10));assertFalse(sample(1260,16,0,10));assertTrue(sample(1320,-16,0,10));
    }
}

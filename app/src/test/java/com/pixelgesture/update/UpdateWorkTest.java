package com.pixelgesture.update;
import org.junit.Test;
import static org.junit.Assert.*;

public final class UpdateWorkTest {
    @Test public void oneActualFlightAcross1000RemountsAndStaleCompletion() {
        UpdateWork work = new UpdateWork();
        int[] old={0},fresh={0};
        Runnable one=()->old[0]++, two=()->fresh[0]++;
        work.addListener(one);long first=work.begin();assertTrue(first!=0&&work.busy());
        work.removeListener(one);work.addListener(two);
        int admitted=1;
        for(int i=0;i<1000;i++)if(work.begin()!=0)admitted++;
        assertEquals(1,admitted);
        assertEquals(1,old[0]);assertEquals(0,fresh[0]);
        assertFalse(work.finish(first+1));assertTrue(work.busy());assertTrue(work.finish(first));assertFalse(work.busy());
        long second=work.begin();assertTrue(second!=0&&second!=first);
        assertFalse(work.finish(first));assertTrue(work.busy());assertTrue(work.finish(second));assertEquals(3,fresh[0]);
        work.removeListener(two);
        System.out.println("ACTUAL_SINGLE_FLIGHT_1001_ATTEMPTS_1_ADMISSION");
    }

    @Test public void autoCheckRespectsDailySuccessAnd15MinuteFailureCooldown() {
        long n=100_000_000L, day=24*60*60*1000L, cooldown=15*60*1000L;
        assertTrue(UpdateWork.autoDue(n,0,0));
        assertFalse(UpdateWork.autoDue(n,n-day+1,0));
        assertTrue(UpdateWork.autoDue(n,n-day,0));
        assertFalse(UpdateWork.autoDue(n,0,n-cooldown+1));
        assertTrue(UpdateWork.autoDue(n,0,n-cooldown));
        assertTrue(UpdateWork.autoDue(n,n+1,n+1));
        assertFalse(UpdateWork.autoDue(n,n+1,n)); // rollback is recovered once, no repeated remount request
    }
}

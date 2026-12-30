package com.pixelgesture.update;

import org.junit.Test;
import java.util.Properties;
import static org.junit.Assert.*;

public final class UpdatePresentationTest {
    private static UpdateRelease release(String v,long c,long size,String digit) {
        Properties p=new Properties();
        p.setProperty("schema","1");p.setProperty("package","com.pixelgesture.next");
        p.setProperty("version",v);p.setProperty("versionCode",Long.toString(c));
        p.setProperty("size",Long.toString(size));
        StringBuilder d=new StringBuilder();for(int i=0;i<64;i++)d.append(digit);
        p.setProperty("sha256",d.toString());
        return UpdateRelease.parse(p,"com.pixelgesture.next");
    }
    @Test public void stageTracksActualOwnerAcrossStaleResults() {
        UpdateWork w=new UpdateWork();assertEquals(UpdateWork.Operation.NONE,w.operation());
        long check=w.begin(UpdateWork.Operation.CHECK);
        assertEquals(UpdateWork.Operation.CHECK,w.operation());
        assertEquals(0,w.begin(UpdateWork.Operation.DOWNLOAD));assertFalse(w.finish(check+1));
        assertEquals(UpdateWork.Operation.CHECK,w.operation());assertTrue(w.finish(check));
        long dl=w.begin(UpdateWork.Operation.DOWNLOAD);
        assertFalse(w.finish(check));assertEquals(UpdateWork.Operation.DOWNLOAD,w.operation());
        assertTrue(w.finish(dl));long verify=w.begin(UpdateWork.Operation.VERIFY);
        assertEquals(UpdateWork.Operation.VERIFY,w.operation());assertTrue(w.finish(verify));
        assertEquals(UpdateWork.Operation.NONE,w.operation());
    }
    @Test public void onlyForegroundOptedInDueChecksCanStart() {
        long now=200000000;
        assertTrue(UpdateWork.autoEligible(true,true,now,0,0));
        assertFalse(UpdateWork.autoEligible(false,true,now,0,0));
        assertFalse(UpdateWork.autoEligible(true,false,now,0,0));
        assertFalse(UpdateWork.autoEligible(true,true,now,now,0));
        assertFalse(UpdateWork.autoEligible(true,true,now,0,now));
    }
    @Test public void permissionReturnWaitsForForegroundAndIsConsumedOnce() {
        UpdatePermissionRequest gate=new UpdatePermissionRequest();
        UpdateRelease r=release("0.7.1",9,100,"a");
        gate.begin(r);gate.result(true);
        assertNull(gate.take(false,r));assertSame(r,gate.take(true,release("0.7.1",9,100,"a")));
        assertNull(gate.take(true,r));
    }
    @Test public void permissionReturnCannotAuthorizeDifferentCandidateOrDuplicate() {
        UpdatePermissionRequest gate=new UpdatePermissionRequest();UpdateRelease r=release("0.7.1",9,100,"a");
        for(UpdateRelease other:new UpdateRelease[]{release("0.7.2",9,100,"a"),release("0.7.1",10,100,"a"),
                release("0.7.1",9,101,"a"),release("0.7.1",9,100,"b"),null}) {
            gate.begin(r);gate.result(true);assertNull(gate.take(true,other));assertNull(gate.take(true,r));
        }
        gate.begin(r);gate.result(false);assertNull(gate.take(true,r));
        gate.begin(r);gate.cancel();gate.result(true);assertNull(gate.take(true,r));
        gate.result(true);assertNull(gate.take(true,r));
        gate.begin(r);gate.result(true);gate.result(true);assertNull(gate.take(true,r));
    }
}

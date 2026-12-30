package com.pixelgesture;
import org.junit.Test;
import java.util.HashMap;
import java.util.Map;
import static com.pixelgesture.AppConfig.*;
import static org.junit.Assert.*;
public final class PracticeBindingTest {
    @Test public void exactActiveMaskAndImmutableActionSnapshot() {
        Map<String,Object> p=new HashMap<>();
        p.put(enabledKey(LEFT_IN),true);p.put(LEFT_IN,BACK);
        p.put(enabledKey(LEFT_UP),true);p.put(LEFT_UP,OPEN_APP);
        p.put(enabledKey(LEFT_DOWN),true);p.put(LEFT_DOWN,"unknown");
        p.put(TOUCH_SENSITIVITY,TouchProfile.SHORTER);p.put(TAP_TIMING,TouchProfile.RELAXED);
        PracticeBinding snapshot=PracticeBinding.capture(p,TouchGesture.LEFT);
        assertEquals(1,snapshot.mask);assertEquals(BACK,snapshot.actionFor(LEFT_IN));
        assertNull(snapshot.actionFor(LEFT_UP));assertNull(snapshot.actionFor(RIGHT_IN));assertNull(snapshot.actionFor(LEFT_DOWN));
        assertEquals(TouchProfile.SHORTER,snapshot.sensitivity);assertEquals(TouchProfile.RELAXED,snapshot.timing);
        p.put(LEFT_IN,HOME);p.put(TOUCH_SENSITIVITY,TouchProfile.LONGER);p.put(appPackageKey(LEFT_UP),"com.example.tool");
        assertEquals(BACK,snapshot.actionFor(LEFT_IN));assertEquals(TouchProfile.SHORTER,snapshot.sensitivity);
        PracticeBinding updated=PracticeBinding.capture(p,TouchGesture.LEFT);
        assertEquals(3,updated.mask);assertEquals(HOME,updated.actionFor(LEFT_IN));assertEquals(OPEN_APP,updated.actionFor(LEFT_UP));
    }
    @Test public void malformedTypeAndDisabledAreNotActivated() {
        Map<String,Object> p=new HashMap<>();
        p.put(enabledKey(LEFT_IN),"true");p.put(LEFT_IN,BACK);
        p.put(enabledKey(LEFT_UP),true);p.put(LEFT_UP,1);
        p.put(TAP_TIMING,1);
        PracticeBinding snapshot=PracticeBinding.capture(p,TouchGesture.LEFT);
        assertEquals(0,snapshot.mask);assertNull(snapshot.actionFor(LEFT_IN));assertEquals(TouchProfile.SYSTEM,snapshot.timing);
        assertEquals(TouchProfile.STANDARD,snapshot.sensitivity);
    }
}

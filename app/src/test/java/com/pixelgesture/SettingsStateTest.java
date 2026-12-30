package com.pixelgesture;

import android.content.SharedPreferences;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public final class SettingsStateTest {
    private static AppCatalog.Entry app(String pkg, String name) { return new AppCatalog.Entry(pkg, name); }

    @Test public void localizedSortTiesBreakByPackageNotQueryOrder() {
        AppCatalog a = new AppCatalog(Arrays.asList(app("z.a", "Maps"), app("a.a", "Maps")), Locale.ENGLISH);
        AppCatalog b = new AppCatalog(Arrays.asList(app("a.a", "Maps"), app("z.a", "Maps")), Locale.ENGLISH);
        assertEquals("a.a", a.rows.get(0).pkg);
        assertEquals(a.rows.get(0).pkg, b.rows.get(0).pkg);
        assertEquals("Maps · z.a", a.find("z.a").toString());
    }

    @Test public void packageDuplicatesCannotOccupyMultiplePickerRows() {
        AppCatalog a = new AppCatalog(Arrays.asList(app("x", "App"), app("x", "App"), app("y", "Tool")), Locale.ENGLISH);
        assertEquals(2, a.rows.size());
        assertEquals("App", a.find("x").display);
    }

    @Test public void filteringSelectsPackageIdentityRatherThanUnfilteredPosition() {
        AppCatalog a = new AppCatalog(Arrays.asList(app("one", "Abc"), app("two", "Abc"), app("three", "Other")), Locale.ENGLISH);
        assertEquals("two", a.matching(" TWO ").get(0).pkg);
        assertEquals(2, a.matching("AbC").size());
        assertTrue(a.matching("nonexistent").isEmpty());
        assertSame(a.rows, a.matching("  "));
    }

    @Test public void blankAndMissingLabelsFallBackToActualPackage() {
        AppCatalog a = new AppCatalog(Arrays.asList(app("untitled", "  "), app("unloaded", null), app("labelled", "  Label  ")), Locale.ENGLISH);
        assertEquals("untitled", a.find("untitled").display);
        assertEquals("unloaded", a.find("unloaded").display);
        assertEquals("Label", a.find("labelled").display);
        assertNull(a.find("removed"));
    }

    @Test public void indexWorksInTurkishEnglishAndChineseLocales() {
        Locale old = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("tr", "TR"));
            AppCatalog a = new AppCatalog(Arrays.asList(app("com.Idea", "IDEA"), app("cn.maps", "地图")), Locale.SIMPLIFIED_CHINESE);
            assertEquals("com.Idea", a.matching("idea").get(0).pkg);
            assertEquals("cn.maps", a.matching("地图").get(0).pkg);
        } finally { Locale.setDefault(old); }
    }

    @Test public void oldEnabledPrefsAndTargetsAreNotOverwrittenAtLaunch() {
        Prefs p = new Prefs();
        AppConfig.ensureDefaults(p.prefs);
        p.data.put("edge_width", 31);
        p.data.put(AppConfig.appPackageKey(AppConfig.LEFT_IN), "example");
        p.data.put(AppConfig.LEFT_IN, AppConfig.OPEN_APP);
        p.data.put(AppConfig.enabledKey(AppConfig.LEFT_IN), false);
        p.data.put("other", "keep");
        Map<String,Object> before = new HashMap<>(p.data);
        int writes = p.writes;
        AppConfig.ensureDefaults(p.prefs);
        assertEquals(before, p.data);
        assertEquals("No new startup write", writes, p.writes);
    }

    @Test public void partialRestoreStillAddsMissingDefaultsWithoutChangingNeighbors() {
        Prefs p = new Prefs();
        AppConfig.ensureDefaults(p.prefs);
        p.data.remove(AppConfig.VOLUME_UP_LONG);
        p.data.put("language", "zh");
        p.data.put(AppConfig.LEFT_IN, AppConfig.HOME);
        AppConfig.ensureDefaults(p.prefs);
        assertEquals(AppConfig.QUICK_SETTINGS, p.data.get(AppConfig.VOLUME_UP_LONG));
        assertEquals("zh", p.data.get("language"));
        assertEquals(AppConfig.HOME, p.data.get(AppConfig.LEFT_IN));
    }

    @Test public void invalidStoredWidthIsClampedWithoutRewritingAValidWidth() {
        Prefs p = new Prefs();
        AppConfig.ensureDefaults(p.prefs);
        p.data.put("edge_width", 0); AppConfig.ensureDefaults(p.prefs); assertEquals(12,p.data.get("edge_width"));
        p.data.put("edge_width", 81); AppConfig.ensureDefaults(p.prefs); assertEquals(40,p.data.get("edge_width"));
        int writes=p.writes; AppConfig.ensureDefaults(p.prefs); assertEquals(writes,p.writes);
    }

    @Test public void preSafeDefaultMigrationStillRunsOnlyOnceAndResetRetainsLanguage() {
        Prefs p = new Prefs();
        p.data.put(AppConfig.enabledKey(AppConfig.SHAKE), true);
        p.data.put(AppConfig.LANGUAGE, "zh");
        AppConfig.ensureDefaults(p.prefs);
        assertEquals(false,p.data.get(AppConfig.enabledKey(AppConfig.SHAKE)));
        p.data.put(AppConfig.enabledKey(AppConfig.SHAKE),true);
        AppConfig.ensureDefaults(p.prefs);
        assertEquals(true,p.data.get(AppConfig.enabledKey(AppConfig.SHAKE)));
        p.data.put(AppConfig.appPackageKey(AppConfig.SHAKE),"pkg");
        AppConfig.resetToSafeDefaults(p.prefs);
        assertEquals("zh",p.data.get(AppConfig.LANGUAGE));
        assertFalse(p.data.containsKey(AppConfig.appPackageKey(AppConfig.SHAKE)));
    }

    @Test public void hotPrefsReturnStableKeysWithoutChangingUnknownDispatch() {
        for (String k : AppConfig.ALL_GESTURES) {
            assertSame(AppConfig.enabledKey(k),AppConfig.enabledKey(k));
            assertSame(AppConfig.appPackageKey(k),AppConfig.appPackageKey(k));
            assertEquals(k,AppConfig.gestureForPreferenceKey(k+"_enabled"));
            assertNull(AppConfig.gestureForPreferenceKey(k+"_app_package"));
        }
        assertNull(AppConfig.gestureForPreferenceKey("left_inn_enabled"));
    }

    @Test public void fullSliderDragProducesOneFinalWriteNoIntermediateServiceRebuilds() {
        WidthSetting edit = new WidthSetting();
        edit.begin();
        for (int value = 12; value <= 40; value++) assertFalse(edit.change(value));
        assertEquals(40, edit.finish(18));
        assertEquals(WidthSetting.NO_CHANGE, edit.finish(40));
    }

    @Test public void droppedOrRepeatedDragDoesNotReplayAStaleWidth() {
        WidthSetting edit = new WidthSetting();
        edit.begin();
        edit.change(26);
        edit.change(18);
        assertEquals(WidthSetting.NO_CHANGE, edit.finish(18));
        assertEquals(WidthSetting.NO_CHANGE, edit.finish(18));
    }

    @Test public void keyboardAndAssistiveSliderEditsPersistWithoutATouchUp() {
        WidthSetting edit = new WidthSetting();
        assertTrue(edit.change(19));
        assertEquals(19, edit.finish(18));
        edit.begin();
        assertFalse(edit.change(25));
        assertEquals(25, edit.finish(19)); // onPause while thumb remains down
        assertTrue(edit.change(24));
        assertEquals(24, edit.finish(25));
    }

    @Test public void competingAppPickerTapsAndFailureNeverStrandTheFirstButton() {
        PickerRequests asks = new PickerRequests();
        asks.choose("left_in");
        assertTrue(asks.isPending("left_in"));
        asks.choose("right_in");
        assertFalse(asks.isPending("left_in"));
        assertTrue(asks.isPending("right_in"));
        asks.fail();
        assertFalse(asks.isPending("left_in"));
        assertFalse(asks.needsRetry("left_in"));
        assertFalse(asks.hasPending());
        assertTrue(asks.needsRetry("right_in"));
        asks.choose("right_in");
        assertEquals("right_in", asks.take());
        assertFalse(asks.needsRetry("right_in"));
    }

    @Test public void interleavedActionChangeOrPauseDropsThePendingDialog() {
        PickerRequests asks = new PickerRequests();
        asks.choose("left_in");
        asks.remove("right_in");
        assertTrue(asks.isPending("left_in"));
        asks.remove("left_in");
        assertNull(asks.take());
        asks.choose("right_in");
        asks.reset();
        assertNull(asks.take());
    }

    @Test public void lifecycleStatusFollowsActualOwnerAndCannotBeClearedByAStaleService() {
        ServiceConnectionState state = new ServiceConnectionState();
        ServiceConnectionState.Owner old = new ServiceConnectionState.Owner(), next = new ServiceConnectionState.Owner();
        int[] notifications={0};
        Runnable listener=() -> notifications[0]++;
        state.addListener(listener);
        assertEquals(ServiceConnectionState.Status.DISABLED,state.status(false,true,true));
        assertEquals(ServiceConnectionState.Status.CONNECTING,state.status(true,true,true));
        state.connecting(old, () -> {});
        assertFalse(state.owns(old));
        state.connected(old);
        assertTrue(state.owns(old));
        assertEquals(ServiceConnectionState.Status.CONNECTED,state.status(true,true,true));
        assertEquals(ServiceConnectionState.Status.PAUSED,state.status(true,false,true));
        assertEquals(ServiceConnectionState.Status.NO_BINDINGS,state.status(true,true,false));
        state.connecting(next, () -> {});
        state.disconnected(old);
        state.connected(old);
        assertFalse(state.owns(old));
        assertEquals(ServiceConnectionState.Status.CONNECTING,state.status(true,true,true));
        state.connected(next);
        state.disconnected(old);
        assertTrue(state.owns(next));
        assertEquals(4,notifications[0]);
        state.removeListener(listener); state.disconnected(next);
        assertFalse(state.owns(next)); assertEquals(4,notifications[0]);
    }

    @Test public void supersessionSynchronouslyRetiresOldRuntimeAndCannotCaptureOldTouches() {
        ServiceConnectionState state=new ServiceConnectionState();
        class Runtime {
            final ServiceConnectionState.Owner token=new ServiceConnectionState.Owner();
            boolean overlay,sensor,keyFilter;
            int resourceRefreshes,retirements;
            void setup(){if(state.connecting(token,this::retire))refresh();}
            void refresh(){
                if (!state.current(token)) return;
                overlay=sensor=keyFilter=true;resourceRefreshes++;
            }
            void preferenceCallback(){refresh();}
            void configurationCallback(){refresh();}
            boolean touch(boolean exactView){return state.canCapture(token,exactView&&overlay,true);}
            void retire(){
                retirements++;
                assertFalse("identity revoked before retirement",state.current(token));
                overlay=sensor=keyFilter=false;
                state.disconnected(token);
            }
        }
        Runtime a=new Runtime(), b=new Runtime();
        a.setup();assertTrue(state.current(a.token));assertTrue(a.overlay);assertFalse(a.touch(true));
        state.connected(a.token);assertTrue(a.touch(true));assertFalse(a.touch(false));
        b.setup();assertEquals(1,a.retirements);assertFalse(a.overlay);assertFalse(a.sensor);assertFalse(a.keyFilter);
        a.preferenceCallback();a.configurationCallback();assertEquals(1,a.resourceRefreshes);
        assertFalse(a.touch(true));assertFalse(state.canCapture(a.token,true,true)); // even a lingering platform view
        assertTrue(state.current(b.token));assertTrue(b.overlay);assertFalse(b.touch(true));
        state.connected(b.token);assertTrue(b.touch(true));assertFalse(state.canCapture(b.token,true,false));
        a.setup(); // delayed onServiceConnected from a permanently superseded instance
        a.preferenceCallback();a.configurationCallback();state.disconnected(a.token);
        assertFalse(a.touch(true));assertTrue(b.touch(true));assertEquals(1,a.resourceRefreshes);
        System.out.println("ACTUAL_OWNER_SUPERSESSION_A_RETIRED_BEFORE_B_SETUP_STALE_CONFIG_PREF_TOUCH_ZERO");
    }

    @Test public void sameServiceCanReconnectButUnknownRetirementFailureCannotStartReplacement() {
        ServiceConnectionState state=new ServiceConnectionState();
        ServiceConnectionState.Owner a=new ServiceConnectionState.Owner(), b=new ServiceConnectionState.Owner();
        assertTrue(state.connecting(a,()->{}));state.connected(a);state.disconnected(a);
        assertTrue(state.connecting(a,()->{throw new IllegalStateException("actual cleanup failure");}));state.connected(a);
        assertThrows(IllegalStateException.class,()->state.connecting(b,()->{}));
        assertFalse(state.current(a));assertFalse(state.current(b));assertFalse(state.canCapture(b,true,true));
        assertFalse(state.connecting(a,()->{})); // old instance permanently retired
        assertFalse(state.connecting(b,()->{})); // only a fresh process can recover unknown retirement failure
        assertFalse(state.canCapture(b,true,true));
    }

    @Test public void missingOrUnknownActionNeverOwnsAGesture() {
        Prefs p=new Prefs();AppConfig.ensureDefaults(p.prefs);
        assertTrue(AppConfig.bindingActive(p.prefs,AppConfig.LEFT_IN));
        p.data.put(AppConfig.LEFT_IN,"unknown");assertFalse(AppConfig.bindingActive(p.prefs,AppConfig.LEFT_IN));
        p.data.put(AppConfig.LEFT_IN,AppConfig.OPEN_APP);assertFalse(AppConfig.bindingActive(p.prefs,AppConfig.LEFT_IN));
        p.data.put(AppConfig.appPackageKey(AppConfig.LEFT_IN),"bad app");assertFalse(AppConfig.bindingActive(p.prefs,AppConfig.LEFT_IN));
        p.data.put(AppConfig.appPackageKey(AppConfig.LEFT_IN),"android");assertTrue(AppConfig.bindingActive(p.prefs,AppConfig.LEFT_IN));
        p.data.put(AppConfig.enabledKey(AppConfig.LEFT_IN),false);assertFalse(AppConfig.bindingActive(p.prefs,AppConfig.LEFT_IN));
        assertFalse(AppConfig.bindingActive(true,AppConfig.NONE,"com.real"));
        assertFalse(AppConfig.bindingActive(true,null,"com.real"));
    }

    @Test public void profilesMigrateWithoutResettingExistingBindings() {
        Prefs p=new Prefs();AppConfig.ensureDefaults(p.prefs);
        p.data.put(AppConfig.LEFT_IN,AppConfig.RECENTS);p.data.put(AppConfig.EDGE_WIDTH,29);
        p.data.remove(AppConfig.TOUCH_SENSITIVITY);p.data.remove(AppConfig.TAP_TIMING);
        int before=p.writes;AppConfig.ensureDefaults(p.prefs);assertEquals(before+1,p.writes);
        assertEquals(TouchProfile.STANDARD,p.data.get(AppConfig.TOUCH_SENSITIVITY));
        assertEquals(TouchProfile.SYSTEM,p.data.get(AppConfig.TAP_TIMING));
        assertEquals(AppConfig.RECENTS,p.data.get(AppConfig.LEFT_IN));assertEquals(29,p.data.get(AppConfig.EDGE_WIDTH));
        p.data.put(AppConfig.TOUCH_SENSITIVITY,"bad");p.data.put(AppConfig.TAP_TIMING,TouchProfile.RELAXED);
        AppConfig.ensureDefaults(p.prefs);assertEquals(TouchProfile.STANDARD,p.data.get(AppConfig.TOUCH_SENSITIVITY));
        assertEquals(TouchProfile.RELAXED,p.data.get(AppConfig.TAP_TIMING));
        AppConfig.resetToSafeDefaults(p.prefs);assertEquals(TouchProfile.SYSTEM,p.data.get(AppConfig.TAP_TIMING));
    }

    @Test public void presetRoundTripAll36AndOneAtomicWritePreservesCriticalState() throws Exception {
        Prefs source=new Prefs();AppConfig.ensureDefaults(source.prefs);
        for (int i=0;i<AppConfig.ALL_GESTURES.length;i++) {
            String g=AppConfig.ALL_GESTURES[i];
            source.data.put(g,AppConfig.OPEN_APP);
            source.data.put(AppConfig.appPackageKey(g),"com.example.target"+i);
            source.data.put(AppConfig.enabledKey(g),i%2==0);
        }
        source.data.put(AppConfig.EDGE_WIDTH,33);source.data.put(AppConfig.HAPTIC,false);
        source.data.put(AppConfig.TOUCH_SENSITIVITY,TouchProfile.LONGER);source.data.put(AppConfig.TAP_TIMING,TouchProfile.RELAXED);
        source.data.put(AppConfig.MASTER_ENABLED,true);source.data.put(AppConfig.LANGUAGE,"en");source.data.put("private_other","do-not-export");
        byte[] bytes=GesturePreset.from(source.prefs).encode();String wire=new String(bytes,java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(wire.contains("private_other"));assertFalse(wire.contains(AppConfig.MASTER_ENABLED));assertFalse(wire.contains("language="));
        GesturePreset preset=GesturePreset.read(new java.io.ByteArrayInputStream(bytes));assertEquals(18,preset.activeBindingCount());
        assertEquals(AppConfig.ALL_GESTURES[0],preset.activeBindings().get(0).gesture);
        assertEquals("com.example.target0",preset.activeBindings().get(0).target);
        assertEquals("com.example.target34",preset.activeBindings().get(17).target);
        assertThrows(UnsupportedOperationException.class,()->preset.activeBindings().clear());
        assertArrayEquals(bytes,preset.encode());assertArrayEquals(bytes,GesturePreset.parse(wire.replace("\n","\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8)).encode());
        Prefs target=new Prefs();AppConfig.ensureDefaults(target.prefs);target.data.put(AppConfig.MASTER_ENABLED,false);target.data.put(AppConfig.LANGUAGE,"zh");
        target.data.put("config_version",2);target.data.put("private_other","keep");
        int before=target.writes;
        int[] suppressed={0}, refreshed={0};
        target.onApplyKey=key -> { if (PresetBatch.GLOBAL.active()) suppressed[0]++; else fail("Unbatched preset callback"); };
        Runnable refresh=() -> { assertFalse(PresetBatch.GLOBAL.active()); refreshed[0]++; };
        PresetBatch.GLOBAL.addListener(refresh);
        try { preset.apply(target.prefs); }
        finally { PresetBatch.GLOBAL.removeListener(refresh);target.onApplyKey=null; }
        assertEquals(before+1,target.writes);assertEquals(112,suppressed[0]);assertEquals(1,refreshed[0]);
        assertEquals(false,target.data.get(AppConfig.MASTER_ENABLED));assertEquals("zh",target.data.get(AppConfig.LANGUAGE));
        assertEquals(2,target.data.get("config_version"));assertEquals("keep",target.data.get("private_other"));
        assertArrayEquals(bytes,GesturePreset.from(target.prefs).encode());
        System.out.println("ACTUAL_PRESET_36_BINDINGS_112_FIELDS_ONE_EDITOR_APPLY_112_CLOSED_CALLBACKS_ONE_REFRESH");
    }

    @Test public void presetCannotSmuggleUnknownFieldsOrMalformedBindings() {
        Prefs p=new Prefs();AppConfig.ensureDefaults(p.prefs);String wire=new String(GesturePreset.from(p.prefs).encode(),java.nio.charset.StandardCharsets.UTF_8);
        String[] bad={wire.replace("edge_width=18","edge_width=99"),
                wire.replace("haptic_enabled=true","haptic_enabled=True"),
                wire.replace("touch_sensitivity=standard","touch_sensitivity=extreme"),
                wire.replace("tap_timing=system","tap_timing=garbage"),
                wire.replace("left_in=back","left_in=open_app"),
                wire.replace("left_in_app_package=","left_in_app_package=com.bad/escape"),
                wire.replace("left_in=back","left_in=unrecognized"),
                wire.replace("left_in=back","master_enabled=true"),
                wire.replace("left_in=back","language=zh"),
                wire.replace("left_in=back","edge_width=18"),
                wire.replace("left_in=back","left_in=back=home"),
                wire.replace("left_in=back","left_in=b\rack"),
                wire.substring(0,wire.length()-1),
                wire.replace(GesturePreset.HEADER,"PixelGesture-preset-v2")};
        int before=p.writes;
        for (String value:bad) assertThrows(IllegalArgumentException.class,()->GesturePreset.parse(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class,()->GesturePreset.parse(new byte[]{(byte)0xc0,(byte)0xaf}));
        assertThrows(IllegalArgumentException.class,()->GesturePreset.parse(new byte[GesturePreset.MAX_BYTES+1]));
        assertThrows(java.io.IOException.class,()->GesturePreset.read(new java.io.ByteArrayInputStream(new byte[GesturePreset.MAX_BYTES+1])));
        assertThrows(java.io.IOException.class,()->GesturePreset.read(new java.io.InputStream(){
            @Override public int read(){return 0;}
            @Override public int read(byte[] a,int b,int c){return 0;}
        }));
        assertEquals(before,p.writes);
    }

    @Test public void presetInvalidStoredTypesCannotExportAndEmptyDormantTargetsStaySafe() {
        Prefs p=new Prefs();AppConfig.ensureDefaults(p.prefs);
        p.data.put(AppConfig.EDGE_WIDTH,"18");
        assertThrows(IllegalArgumentException.class,()->GesturePreset.from(p.prefs));
        p.data.put(AppConfig.EDGE_WIDTH,18);
        p.data.put(AppConfig.LEFT_IN,AppConfig.OPEN_APP);
        assertThrows(IllegalArgumentException.class,()->GesturePreset.from(p.prefs));
        p.data.put(AppConfig.enabledKey(AppConfig.LEFT_IN),false);
        GesturePreset pr=GesturePreset.from(p.prefs);
        assertEquals(1,pr.activeBindingCount());
        p.data.put(AppConfig.appPackageKey(AppConfig.LEFT_IN),"com.old.app");
        pr.apply(p.prefs);assertFalse(p.data.containsKey(AppConfig.appPackageKey(AppConfig.LEFT_IN)));
    }

    @Test public void presetBatchFailureAndNestedBoundaryRefreshActualStateOnce() {
        PresetBatch batch=new PresetBatch();int[] refresh={0};
        Runnable listener=()->{assertFalse(batch.active());refresh[0]++;};
        batch.addListener(listener);
        assertThrows(IllegalStateException.class,()->batch.apply(()->{
            assertTrue(batch.active());batch.apply(()->fail("Nested write"));
        }));
        assertFalse(batch.active());assertEquals(1,refresh[0]);
        batch.apply(()->assertTrue(batch.active()));assertEquals(2,refresh[0]);
        batch.removeListener(listener);batch.apply(()->assertTrue(batch.active()));assertEquals(2,refresh[0]);
    }

    @Test public void canceledDocumentOwnerNeverAppliesAndCannotQueueBehindBlockedProvider() {
        PresetIoGate gate=new PresetIoGate();PresetIoGate.Ticket old=gate.begin();
        assertNotNull(old);assertTrue(gate.busy());assertNull(gate.begin());
        assertTrue(gate.cancel(old));assertTrue(old.cancelled());assertFalse(gate.cancel(old));
        assertTrue(gate.busy());assertNull(gate.begin()); // cancellation requested, provider still blocked
        assertFalse(gate.finish(old));assertFalse(gate.busy()); // terminal, but never apply
        PresetIoGate.Ticket fresh=gate.begin();assertNotNull(fresh);assertFalse(fresh.cancelled());
        assertFalse(gate.cancel(old));assertFalse(gate.finish(old));assertTrue(gate.busy());
        assertTrue(gate.finish(fresh));assertFalse(gate.busy());
    }

    /** In-memory SharedPreferences double records actual apply() calls, including empty writes. */
    private static final class Prefs {
        final Map<String,Object> data = new HashMap<>();
        int writes;
        java.util.function.Consumer<String> onApplyKey;
        final SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
            SharedPreferences.class.getClassLoader(), new Class<?>[] {SharedPreferences.class}, (p,m,a) -> {
                switch (m.getName()) {
                    case "getAll": return new HashMap<>(data);
                    case "contains": return data.containsKey(a[0]);
                    case "getInt": case "getBoolean": case "getString": return data.getOrDefault(a[0], a[1]);
                    case "edit": return editor();
                    default: throw new UnsupportedOperationException(m.getName());
                }
            });

        Object editor() {
            final Map<String,Object> pending = new HashMap<>();
            final Set<String> removals = new HashSet<>();
            return Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(), new Class<?>[] { SharedPreferences.Editor.class }, (p,m,a) -> {
                switch(m.getName()) {
                    case "putBoolean": case "putInt": case "putString": pending.put((String)a[0],a[1]);return p;
                    case "remove": removals.add((String)a[0]);return p;
                    case "apply": writes++; for (String key:removals) data.remove(key); data.putAll(pending);
                        if (onApplyKey!=null) {for(String key:pending.keySet())onApplyKey.accept(key);for(String key:removals)onApplyKey.accept(key);}return null;
                    default: throw new UnsupportedOperationException(m.getName());
                }
            });
        }
    }
}

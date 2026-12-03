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

    /** In-memory SharedPreferences double records actual apply() calls, including empty writes. */
    private static final class Prefs {
        final Map<String,Object> data = new HashMap<>();
        int writes;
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
                    case "apply": writes++; for (String key:removals) data.remove(key); data.putAll(pending);return null;
                    default: throw new UnsupportedOperationException(m.getName());
                }
            });
        }
    }
}

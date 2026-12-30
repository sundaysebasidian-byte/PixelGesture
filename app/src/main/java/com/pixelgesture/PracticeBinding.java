package com.pixelgesture;

import java.util.Map;

/** Immutable preview snapshot: only valid configured actions are admitted for a selected touch zone. */
final class PracticeBinding {
    final int mask;
    final String sensitivity, timing;
    private final String[] keys, actions;

    private PracticeBinding(int mask, String sensitivity, String timing, String[] keys, String[] actions) {
        this.mask=mask; this.sensitivity=sensitivity; this.timing=timing;
        this.keys=keys; this.actions=actions;
    }

    static PracticeBinding capture(Map<String,?> prefs, int side) {
        if (side < 0 || side >= TouchGesture.KEYS.length) throw new IllegalArgumentException("Unknown touch zone");
        String[] keys=TouchGesture.KEYS[side].clone(), actions=new String[keys.length];
        int mask=0;
        for (int i=0;i<keys.length;i++) {
            String key=keys[i],action=string(prefs.get(key),AppConfig.NONE);
            String target=string(prefs.get(AppConfig.appPackageKey(key)),"");
            if (AppConfig.bindingActive(Boolean.TRUE.equals(prefs.get(AppConfig.enabledKey(key))),action,target)) {
                mask|=1<<i;actions[i]=action;
            }
        }
        String sensitivity=string(prefs.get(AppConfig.TOUCH_SENSITIVITY),TouchProfile.STANDARD);
        String timing=string(prefs.get(AppConfig.TAP_TIMING),TouchProfile.SYSTEM);
        return new PracticeBinding(mask,sensitivity,timing,keys,actions);
    }

    private static String string(Object value,String fallback) { return value instanceof String ? (String)value : fallback; }

    String actionFor(String key) {
        for (int i=0;i<keys.length;i++) if (keys[i].equals(key)) return actions[i];
        return null;
    }
}

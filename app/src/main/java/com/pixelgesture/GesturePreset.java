package com.pixelgesture;

import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

/** User-selected portable preset: no permission, master switch, language, update state or arbitrary prefs. */
final class GesturePreset {
    static final int MAX_BYTES = 16 * 1024;
    static final String HEADER = "PixelGesture-preset-v1";
    private final LinkedHashMap<String, String> values;

    private GesturePreset(LinkedHashMap<String, String> values) {
        validate(values);
        this.values = new LinkedHashMap<>(values);
    }

    private static LinkedHashMap<String, String> defaults() {
        LinkedHashMap<String, String> keys = new LinkedHashMap<>();
        keys.put(AppConfig.EDGE_WIDTH, "18");
        keys.put(AppConfig.HAPTIC, "true");
        keys.put(AppConfig.TOUCH_SENSITIVITY, TouchProfile.STANDARD);
        keys.put(AppConfig.TAP_TIMING, TouchProfile.SYSTEM);
        for (String gesture : AppConfig.ALL_GESTURES) {
            keys.put(gesture, AppConfig.defaultAction(gesture));
            keys.put(AppConfig.enabledKey(gesture), Boolean.toString(AppConfig.defaultEnabled(gesture)));
            keys.put(AppConfig.appPackageKey(gesture), "");
        }
        return keys;
    }

    static GesturePreset from(SharedPreferences prefs) {
        Map<String, ?> snapshot = prefs.getAll();
        LinkedHashMap<String, String> result = defaults();
        for (Map.Entry<String, String> e : result.entrySet()) {
            if (!snapshot.containsKey(e.getKey())) continue;
            Object value = snapshot.get(e.getKey());
            if (AppConfig.EDGE_WIDTH.equals(e.getKey())) {
                if (!(value instanceof Integer)) throw new IllegalArgumentException("Invalid width type");
            } else if (AppConfig.HAPTIC.equals(e.getKey()) || e.getKey().endsWith("_enabled")) {
                if (!(value instanceof Boolean)) throw new IllegalArgumentException("Invalid toggle type");
            } else if (!(value instanceof String)) throw new IllegalArgumentException("Invalid text type");
            e.setValue(value.toString());
        }
        return new GesturePreset(result);
    }

    static GesturePreset parse(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IllegalArgumentException("Invalid preset size");
        final String content;
        try {
            content = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException badUtf8) {
            throw new IllegalArgumentException("Invalid UTF-8", badUtf8);
        }
        // Accept a Windows editor's CRLF without accepting isolated control characters or hidden fields.
        String normalized = content.replace("\r\n", "\n");
        if (normalized.indexOf('\r') >= 0) throw new IllegalArgumentException("Invalid newline");
        String[] lines = normalized.split("\n", -1);
        LinkedHashMap<String, String> expected = defaults();
        if (lines.length != expected.size() + 2 || !HEADER.equals(lines[0])
                || !lines[lines.length - 1].isEmpty()) throw new IllegalArgumentException("Invalid preset schema");
        LinkedHashMap<String, String> parsed = new LinkedHashMap<>();
        for (int i = 1; i < lines.length - 1; i++) {
            String line = lines[i];
            int split = line.indexOf('=');
            if (split <= 0 || split != line.lastIndexOf('=')) throw new IllegalArgumentException("Invalid field");
            String key = line.substring(0, split), value = line.substring(split + 1);
            if (!expected.containsKey(key) || parsed.put(key, value) != null)
                throw new IllegalArgumentException("Unknown or duplicate field");
        }
        // Encode canonically independent of the incoming field order.
        for (Map.Entry<String, String> e : expected.entrySet()) e.setValue(parsed.get(e.getKey()));
        return new GesturePreset(expected);
    }

    static GesturePreset read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        for (int count; (count = in.read(buffer)) != -1;) {
            if (Thread.currentThread().isInterrupted() || count <= 0) throw new IOException("Cancelled or stalled preset");
            if (out.size() > MAX_BYTES - count) throw new IOException("Preset too large");
            out.write(buffer, 0, count);
        }
        return parse(out.toByteArray());
    }

    private static void validate(Map<String, String> entries) {
        if (!entries.keySet().equals(defaults().keySet())) throw new IllegalArgumentException("Missing preset field");
        String width = entries.get(AppConfig.EDGE_WIDTH);
        if (width == null || !width.matches("(1[2-9]|[23][0-9]|40)")) throw new IllegalArgumentException("Invalid width");
        if (!booleanValue(entries.get(AppConfig.HAPTIC)) || !TouchProfile.validSensitivity(entries.get(AppConfig.TOUCH_SENSITIVITY))
                || !TouchProfile.validTiming(entries.get(AppConfig.TAP_TIMING))) throw new IllegalArgumentException("Invalid tuning");
        for (String gesture : AppConfig.ALL_GESTURES) {
            String action = entries.get(gesture), enabled = entries.get(AppConfig.enabledKey(gesture));
            String target = entries.get(AppConfig.appPackageKey(gesture));
            if (!AppConfig.contains(AppConfig.ACTION_KEYS, action) || !booleanValue(enabled) || target == null
                    || (!target.isEmpty() && !AppConfig.validPackage(target)))
                throw new IllegalArgumentException("Invalid gesture binding");
            if (AppConfig.OPEN_APP.equals(action) && "true".equals(enabled) && target.isEmpty())
                throw new IllegalArgumentException("Enabled app action requires a target");
        }
    }

    private static boolean booleanValue(String value) { return "true".equals(value) || "false".equals(value); }

    byte[] encode() {
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        for (Map.Entry<String, String> e : values.entrySet())
            out.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        byte[] bytes = out.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Preset too large");
        return bytes;
    }

    static final class Binding {
        final String gesture, action, target;
        Binding(String gesture, String action, String target) {
            this.gesture=gesture;this.action=action;this.target=target;
        }
    }

    List<Binding> activeBindings() {
        List<Binding> active = new ArrayList<>();
        for (String g : AppConfig.ALL_GESTURES) {
            String action=values.get(g), target=values.get(AppConfig.appPackageKey(g));
            if (AppConfig.bindingActive("true".equals(values.get(AppConfig.enabledKey(g))), action, target))
                active.add(new Binding(g,action,target));
        }
        return Collections.unmodifiableList(active);
    }

    int activeBindingCount() { return activeBindings().size(); }

    /** Exactly one in-memory atomic preference transaction; no permission or critical state writes. */
    void apply(SharedPreferences prefs) {
        SharedPreferences.Editor edit = prefs.edit();
        edit.putInt(AppConfig.EDGE_WIDTH, Integer.parseInt(values.get(AppConfig.EDGE_WIDTH)));
        edit.putBoolean(AppConfig.HAPTIC, "true".equals(values.get(AppConfig.HAPTIC)));
        edit.putString(AppConfig.TOUCH_SENSITIVITY, values.get(AppConfig.TOUCH_SENSITIVITY));
        edit.putString(AppConfig.TAP_TIMING, values.get(AppConfig.TAP_TIMING));
        for (String gesture : AppConfig.ALL_GESTURES) {
            edit.putString(gesture, values.get(gesture));
            edit.putBoolean(AppConfig.enabledKey(gesture), "true".equals(values.get(AppConfig.enabledKey(gesture))));
            String target = values.get(AppConfig.appPackageKey(gesture));
            if (target.isEmpty()) edit.remove(AppConfig.appPackageKey(gesture));
            else edit.putString(AppConfig.appPackageKey(gesture), target);
        }
        PresetBatch.GLOBAL.apply(edit::apply);
    }
}

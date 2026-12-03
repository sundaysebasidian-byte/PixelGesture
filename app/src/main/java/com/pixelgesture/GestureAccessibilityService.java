package com.pixelgesture;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.media.AudioManager;
import android.media.AudioAttributes;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

/** Global gesture engine. It uses a narrow accessibility overlay instead of reading app content. */
public class GestureAccessibilityService extends AccessibilityService implements SensorEventListener {

    private android.content.SharedPreferences prefs;
    private WindowManager windowManager;
    private final EdgeGestureView[] overlays = new EdgeGestureView[TouchGesture.KEYS.length];
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private boolean shakeRegistered;
    private final HardwareShake shake = new HardwareShake();
    private AudioManager audio;
    private Vibrator vibrator;
    private boolean vibratorResolved;
    private VibrationEffect clickEffect;
    private AudioAttributes clickAttributes;
    private long lastFailureToast = -1;
    private int volumeMask;
    private boolean filterRequested;
    private final Handler keyHandler = new Handler(Looper.getMainLooper());
    private final HardwareKeys keys = new HardwareKeys(new HardwareKeys.Output() {
        @Override public void gesture(int binding) {
            if (binding == HardwareKeys.CHORD) triggerGesture(AppConfig.VOLUME_CHORD);
            else if (binding == HardwareKeys.UP_LONG) triggerGesture(AppConfig.VOLUME_UP_LONG);
            else if (binding == HardwareKeys.DOWN_LONG) triggerGesture(AppConfig.VOLUME_DOWN_LONG);
            else if (binding == HardwareKeys.UP_DOUBLE) triggerGesture(AppConfig.VOLUME_UP_DOUBLE);
            else if (binding == HardwareKeys.DOWN_DOUBLE) triggerGesture(AppConfig.VOLUME_DOWN_DOUBLE);
        }
        @Override public void volume(boolean up) {
            if (audio == null) audio = getSystemService(AudioManager.class);
            if (audio == null) return;
            try {
                if (audio.getMode() != AudioManager.MODE_NORMAL || audio.isVolumeFixed()) return;
                // Android chooses the active route/stream. Never change DND or request policy access.
                audio.adjustSuggestedStreamVolume(up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                        AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
            } catch (SecurityException ignored) { /* System audio policy has the final say. */ }
        }
    });
    private long nextKeyTick = HardwareKeys.NEVER;
    private final Runnable keyTick = new Runnable() {
        @Override public void run() {
            nextKeyTick = HardwareKeys.NEVER;
            keys.tick(SystemClock.uptimeMillis());
            scheduleKeyTick();
            if (volumeMask == 0) updateKeyFilter();
        }
    };
    private android.content.SharedPreferences.OnSharedPreferenceChangeListener preferenceListener;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LanguageManager.wrap(newBase));
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        // Android can reconnect an existing service instance.
        if (prefs != null && preferenceListener != null) prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener);
        stopShakeSensor();
        keys.clear();
        scheduleKeyTick();
        prefs = getSharedPreferences(AppConfig.PREFS, MODE_PRIVATE);
        AppConfig.ensureDefaults(prefs);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        preferenceListener = (sharedPreferences, key) -> onPreferenceChanged(key);
        prefs.registerOnSharedPreferenceChangeListener(preferenceListener);
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        accelerometer = null;
        AccessibilityServiceInfo info = getServiceInfo();
        filterRequested = info != null && (info.flags & AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS) != 0;
        refreshVolumeBindings();

        refreshOverlays(true);
        updateShakeSensor();
    }

    private void onPreferenceChanged(String key) {
        if (key == null || AppConfig.MASTER_ENABLED.equals(key)) {
            refreshVolumeBindings();
            refreshOverlays(false);
            updateShakeSensor();
            if (!prefs.getBoolean(AppConfig.MASTER_ENABLED, true)) onInterrupt();
            return;
        }
        if (AppConfig.EDGE_WIDTH.equals(key)) {
            refreshOverlays(true);
            return;
        }
        String gesture = AppConfig.gestureForPreferenceKey(key);
        if (gesture == null) {
            if (key != null && key.endsWith("_app_package"))
                cancelTouchBinding(key.substring(0, key.length() - "_app_package".length()));
            for (String name : AppConfig.HARDWARE_GESTURES) {
                if (!AppConfig.SHAKE.equals(name) && AppConfig.appPackageKey(name).equals(key)) {
                    refreshVolumeBindings();
                    break;
                }
            }
            return;
        }
        if (AppConfig.SHAKE.equals(gesture)) updateShakeSensor();
        else if (AppConfig.contains(AppConfig.HARDWARE_GESTURES, gesture)) refreshVolumeBindings();
        if (cancelTouchBinding(gesture)) refreshOverlays(false);
    }

    // Do not execute a gesture begun against an old target after the user rebinds it.
    private boolean cancelTouchBinding(String gesture) {
        for (int side = 0; side < TouchGesture.KEYS.length; side++) {
            if (AppConfig.contains(TouchGesture.KEYS[side], gesture)) {
                if (overlays[side] != null) overlays[side].cancelTouch();
                return true;
            }
        }
        return false;
    }

    private void refreshOverlays(boolean invalidateTouches) {
        if (windowManager == null || prefs == null) return;
        if (!prefs.getBoolean(AppConfig.MASTER_ENABLED, true)) { removeAllOverlays(); return; }
        int[] masks = new int[overlays.length];
        int enabled = 0;
        for (int side = 0; side < masks.length; side++) {
            String[] keys = TouchGesture.KEYS[side];
            for (int i = 0; i < keys.length; i++) if (isEnabled(keys[i])) masks[side] |= 1 << i;
            if (masks[side] != 0) enabled |= 1 << side;
        }
        if (enabled == 0) { removeAllOverlays(); return; }
        android.util.DisplayMetrics display = getResources().getDisplayMetrics();
        int width = display.widthPixels, height = display.heightPixels;
        Insets insets = Insets.NONE;
        try {
            WindowMetrics metrics = windowManager.getCurrentWindowMetrics();
            Rect bounds = metrics.getBounds();
            width = bounds.width();
            height = bounds.height();
            insets = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        } catch (IllegalStateException | WindowManager.InvalidDisplayException ignored) { }
        TouchLayout.Box[] boxes = TouchLayout.plan(width, height, insets.left, insets.top,
                insets.right, insets.bottom, display.density, prefs.getInt(AppConfig.EDGE_WIDTH, 18), enabled);
        for (int side = 0; side < masks.length; side++)
            syncOverlay(side, boxes[side], masks[side], invalidateTouches);
    }

    private void syncOverlay(int side, TouchLayout.Box b, int mask, boolean invalidateTouches) {
        EdgeGestureView view = overlays[side];
        if (b == null) { removeOverlay(side); return; }
        if (view != null) {
            if (invalidateTouches) view.cancelTouch();
            view.configure(mask);
            WindowManager.LayoutParams p = (WindowManager.LayoutParams) view.getLayoutParams();
            if (p.x == b.x && p.y == b.y && p.width == b.w && p.height == b.h) return;
            view.cancelTouch();
            p.x = b.x; p.y = b.y; p.width = b.w; p.height = b.h;
            try {
                windowManager.updateViewLayout(view, p);
                return;
            } catch (IllegalArgumentException | IllegalStateException | WindowManager.InvalidDisplayException ignored) {
                removeOverlay(side);
            }
        }
        view = new EdgeGestureView(this, side);
        view.configure(mask);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams();
        p.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        p.format = PixelFormat.TRANSLUCENT;
        p.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        p.setFitInsetsTypes(0); // TouchLayout applies bars and cutouts exactly once, including landscape.
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.x = b.x; p.y = b.y; p.width = b.w; p.height = b.h;
        try {
            windowManager.addView(view, p);
            overlays[side] = view;
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException | IllegalStateException ignored) {
            // The system can tear down an accessibility window during a user/display switch.
        }
    }

    private void removeOverlay(int side) {
        EdgeGestureView view = overlays[side];
        if (view == null) return;
        view.cancelTouch(); // Removal can be asynchronous; no action after pause.
        overlays[side] = null;
        try { windowManager.removeView(view); } catch (IllegalArgumentException ignored) { }
    }

    private void cancelOverlayTouches() {
        for (EdgeGestureView view : overlays) if (view != null) view.cancelTouch();
    }

    private void removeAllOverlays() {
        for (int i = 0; i < overlays.length; i++) removeOverlay(i);
    }

    private boolean isEnabled(String key) {
        return prefs.getBoolean(AppConfig.enabledKey(key), false)
                && !AppConfig.NONE.equals(prefs.getString(key, AppConfig.NONE));
    }

    private boolean anyEnabled(String... keys) {
        for (String key : keys) {
            if (isEnabled(key)) return true;
        }
        return false;
    }

    private void updateShakeSensor() {
        boolean wanted = prefs.getBoolean(AppConfig.MASTER_ENABLED, true) && isEnabled(AppConfig.SHAKE);
        if (!wanted) { stopShakeSensor(); return; }
        if (sensorManager == null || shakeRegistered) return;
        if (accelerometer == null) accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, false);
        if (accelerometer == null) return;
        shake.reset();
        shakeRegistered = sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
    }

    private void stopShakeSensor() {
        if (sensorManager != null && shakeRegistered) sensorManager.unregisterListener(this);
        shakeRegistered = false;
        shake.reset();
    }

    public void triggerGesture(String key) {
        if (prefs == null || !prefs.getBoolean(AppConfig.MASTER_ENABLED, true)
                || !prefs.getBoolean(AppConfig.enabledKey(key), false)) return;
        String action = prefs.getString(key, AppConfig.NONE);
        if (action != null && !AppConfig.NONE.equals(action)) performAction(key, action);
    }

    private void performAction(String gestureKey, String action) {
        boolean performed = false;
        try {
            switch (action) {
                case AppConfig.BACK:
                    performed = performGlobalAction(GLOBAL_ACTION_BACK); break;
                case AppConfig.HOME:
                    performed = performGlobalAction(GLOBAL_ACTION_HOME); break;
                case AppConfig.RECENTS:
                    performed = performGlobalAction(GLOBAL_ACTION_RECENTS); break;
                case AppConfig.NOTIFICATIONS:
                    performed = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); break;
                case AppConfig.QUICK_SETTINGS:
                    performed = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS); break;
                case AppConfig.SCREENSHOT:
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        performed = performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
                    }
                    break;
                case AppConfig.LOCK:
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        performed = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                    }
                    break;
                case AppConfig.POWER_DIALOG:
                    performed = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG); break;
                case AppConfig.CAMERA:
                    KeyguardManager guard = getSystemService(KeyguardManager.class);
                    Intent camera = new Intent(guard != null && guard.isKeyguardLocked()
                            ? MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
                            : MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
                    camera.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(camera);
                    performed = true;
                    break;
                case AppConfig.OPEN_APP:
                    String packageName = prefs.getString(AppConfig.appPackageKey(gestureKey), "");
                    Intent launchIntent = packageName == null || packageName.isEmpty()
                            ? null : getPackageManager().getLaunchIntentForPackage(packageName);
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(launchIntent);
                        performed = true;
                    } else {
                        actionFailure(packageName == null || packageName.isEmpty()
                                ? R.string.choose_app_first : R.string.pg_selected_app_unavailable);
                        return;
                    }
                    break;
                case AppConfig.SETTINGS:
                    Intent settings = new Intent(Settings.ACTION_SETTINGS);
                    settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(settings);
                    performed = true;
                    break;
                default:
                    break;
            }
        } catch (Exception ignored) {
            performed = false;
        }
        if (!performed) actionFailure(R.string.pg_shortcut_unavailable);
        else if (prefs.getBoolean(AppConfig.HAPTIC, true)) vibrateBriefly();
    }

    private void actionFailure(int message) {
        long now = SystemClock.uptimeMillis();
        if (lastFailureToast >= 0 && now - lastFailureToast < 1500) return;
        lastFailureToast = now;
        Toast.makeText(this, LanguageManager.getString(this, message), Toast.LENGTH_SHORT).show();
    }

    @SuppressWarnings("deprecation")
    private void vibrateBriefly() {
        if (!vibratorResolved) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager manager = getSystemService(VibratorManager.class);
                vibrator = manager == null ? null : manager.getDefaultVibrator();
            } else vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator != null && !vibrator.hasVibrator()) vibrator = null;
            vibratorResolved = true;
            if (vibrator != null) {
                clickEffect = VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE);
                clickAttributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            }
        }
        if (vibrator != null) {
            try { vibrator.vibrate(clickEffect, clickAttributes); }
            catch (SecurityException ignored) { /* Haptic policy must not interrupt a completed action. */ }
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void refreshVolumeBindings() {
        int bits = 0;
        if (prefs.getBoolean(AppConfig.MASTER_ENABLED, true)) {
            if (isEnabled(AppConfig.VOLUME_CHORD)) bits |= HardwareKeys.CHORD;
            if (isEnabled(AppConfig.VOLUME_UP_DOUBLE)) bits |= HardwareKeys.UP_DOUBLE;
            if (isEnabled(AppConfig.VOLUME_DOWN_DOUBLE)) bits |= HardwareKeys.DOWN_DOUBLE;
            if (isEnabled(AppConfig.VOLUME_UP_LONG)) bits |= HardwareKeys.UP_LONG;
            if (isEnabled(AppConfig.VOLUME_DOWN_LONG)) bits |= HardwareKeys.DOWN_LONG;
        }
        volumeMask = bits;
        keys.configure(bits, SystemClock.uptimeMillis());
        scheduleKeyTick();
        updateKeyFilter();
    }

    private void updateKeyFilter() {
        // If paused mid-press, consume the matching UP before giving the stream back.
        boolean wanted = volumeMask != 0 || keys.hasHeld();
        if (filterRequested == wanted) return;
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        if (wanted) info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        else info.flags &= ~AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        setServiceInfo(info);
        filterRequested = wanted;
    }

    private void scheduleKeyTick() {
        long deadline = keys.deadline();
        if (deadline == nextKeyTick) return;
        if (nextKeyTick != HardwareKeys.NEVER) keyHandler.removeCallbacks(keyTick);
        nextKeyTick = deadline;
        if (deadline != HardwareKeys.NEVER) keyHandler.postAtTime(keyTick, deadline);
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        int action = event.getAction();
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;
        if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && volumeMask != 0) {
            // A volume key may silence an incoming call; do not approximate telephony or fixed routes.
            if (audio == null) audio = getSystemService(AudioManager.class);
            if (audio == null || audio.getMode() != AudioManager.MODE_NORMAL || audio.isVolumeFixed()) return false;
        }
        boolean consumed = keys.key(event.getDeviceId(), code == KeyEvent.KEYCODE_VOLUME_UP,
                action == KeyEvent.ACTION_DOWN, event.isCanceled(), event.getRepeatCount(),
                event.getDownTime(), event.getEventTime());
        if (consumed || nextKeyTick != HardwareKeys.NEVER) {
            scheduleKeyTick();
            if (volumeMask == 0) updateKeyFilter();
        }
        return consumed;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        refreshOverlays(true);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (shakeRegistered && event.sensor == accelerometer && shake.sample(event.timestamp,
                SystemClock.elapsedRealtimeNanos(), event.values[0], event.values[1], event.values[2])) {
            triggerGesture(AppConfig.SHAKE);
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() {
        cancelOverlayTouches();
        keys.configure(volumeMask, SystemClock.uptimeMillis());
        scheduleKeyTick();
        shake.reset();
    }

    @Override
    public void onDestroy() {
        if (prefs != null && preferenceListener != null) prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener);
        stopShakeSensor();
        keys.clear();
        scheduleKeyTick();
        removeAllOverlays();
        super.onDestroy();
    }

    static final class EdgeGestureView extends View implements TouchGesture.Output {
        private final GestureAccessibilityService service;
        private final TouchGesture gesture;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Runnable holdTimeout;
        private final Runnable doubleTimeout;

        EdgeGestureView(GestureAccessibilityService service, int side) {
            super(service);
            this.service = service;
            gesture = new TouchGesture(side, this);
            holdTimeout = gesture::onHold;
            doubleTimeout = gesture::onDoubleTimeout;
            // A transparent input strip is not an actionable item for screen readers.
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void configure(int mask) {
            ViewConfiguration system = ViewConfiguration.get(getContext());
            gesture.configure(system.getScaledTouchSlop(), system.getScaledDoubleTapSlop(),
                    Math.round(56 * getResources().getDisplayMetrics().density),
                    ViewConfiguration.getLongPressTimeout(), ViewConfiguration.getDoubleTapTimeout(), mask);
        }

        void cancelTouch() { gesture.cancel(); }
        @Override public void fire(String key) { service.triggerGesture(key); }
        @Override public void scheduleHold(long at) { handler.postAtTime(holdTimeout, at); }
        @Override public void cancelHold() { handler.removeCallbacks(holdTimeout); }
        @Override public void scheduleDouble(long at) { handler.postAtTime(doubleTimeout, at); }
        @Override public void cancelDouble() { handler.removeCallbacks(doubleTimeout); }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (event.getPointerCount() != 1 || action == MotionEvent.ACTION_CANCEL
                    || (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0
                    || (event.getButtonState() & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_TERTIARY)) != 0) {
                gesture.cancel();
                return true;
            }
            if (action == MotionEvent.ACTION_DOWN) {
                gesture.down(event.getX(), event.getY(), event.getEventTime());
            } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                // Android can batch move samples; a trip out and back still cancels a stationary hold/tap.
                for (int i = 0; i < event.getHistorySize(); i++)
                    gesture.sample(event.getHistoricalX(i), event.getHistoricalY(i));
                if (action == MotionEvent.ACTION_MOVE) gesture.sample(event.getX(), event.getY());
                else gesture.up(event.getX(), event.getY(), event.getEventTime());
            }
            return true;
        }

        @Override protected void onDetachedFromWindow() {
            gesture.cancel();
            super.onDetachedFromWindow();
        }
    }
}

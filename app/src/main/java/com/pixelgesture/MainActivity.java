package com.pixelgesture;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** Localized, lazy-loading settings screen for the gesture service. */
public class MainActivity extends Activity {
    // Resolved from values/ (light) or values-night/ (dark) so the screen follows the system theme.
    private int bg, primary, onPrimary, text, secondary, hairline, success, warning, off;
    private Typeface medium;

    private static final class GestureSpec {
        final String key;
        final int title;
        final int description;

        GestureSpec(String key, int title, int description) {
            this.key = key;
            this.title = title;
            this.description = description;
        }
    }

    private static GestureSpec g(String key, int title, int description) {
        return new GestureSpec(key, title, description);
    }

    private static final GestureSpec[] CORE_GESTURES = {
            g(AppConfig.LEFT_IN, R.string.g_left_in, R.string.d_left_in),
            g(AppConfig.LEFT_UP, R.string.g_left_up, R.string.d_left_up),
            g(AppConfig.LEFT_DOWN, R.string.g_left_down, R.string.d_left_down),
            g(AppConfig.LEFT_DOUBLE, R.string.g_left_double, R.string.d_left_double),
            g(AppConfig.RIGHT_IN, R.string.g_right_in, R.string.d_right_in),
            g(AppConfig.RIGHT_UP, R.string.g_right_up, R.string.d_right_up),
            g(AppConfig.RIGHT_DOWN, R.string.g_right_down, R.string.d_right_down),
            g(AppConfig.RIGHT_DOUBLE, R.string.g_right_double, R.string.d_right_double),
            g(AppConfig.BOTTOM_UP, R.string.g_bottom_up, R.string.d_bottom_up),
            g(AppConfig.BOTTOM_LONG, R.string.g_bottom_long, R.string.d_bottom_long),
            g(AppConfig.BOTTOM_DOUBLE, R.string.g_bottom_double, R.string.d_bottom_double)
    };

    private static final GestureSpec[] ADVANCED_GESTURES = {
            g(AppConfig.LEFT_LONG, R.string.g_left_long, R.string.d_left_long),
            g(AppConfig.RIGHT_LONG, R.string.g_right_long, R.string.d_right_long),
            g(AppConfig.LEFT_IN_UP, R.string.g_left_in_up, R.string.d_left_in_up),
            g(AppConfig.LEFT_IN_DOWN, R.string.g_left_in_down, R.string.d_left_in_down),
            g(AppConfig.RIGHT_IN_UP, R.string.g_right_in_up, R.string.d_right_in_up),
            g(AppConfig.RIGHT_IN_DOWN, R.string.g_right_in_down, R.string.d_right_in_down),
            g(AppConfig.BOTTOM_LEFT, R.string.g_bottom_left, R.string.d_bottom_left),
            g(AppConfig.BOTTOM_RIGHT, R.string.g_bottom_right, R.string.d_bottom_right),
            g(AppConfig.BOTTOM_UP_LEFT, R.string.g_bottom_up_left, R.string.d_bottom_up_left),
            g(AppConfig.BOTTOM_UP_RIGHT, R.string.g_bottom_up_right, R.string.d_bottom_up_right),
            g(AppConfig.LEFT_TRIPLE, R.string.g_left_triple, R.string.d_left_triple),
            g(AppConfig.RIGHT_TRIPLE, R.string.g_right_triple, R.string.d_right_triple),
            g(AppConfig.BOTTOM_TRIPLE, R.string.g_bottom_triple, R.string.d_bottom_triple)
    };

    private static final GestureSpec[] TOP_GESTURES = {
            g(AppConfig.TOP_LEFT_DOWN, R.string.g_top_left_down, R.string.d_top_left_down),
            g(AppConfig.TOP_LEFT_DOUBLE, R.string.g_top_left_double, R.string.d_top_left_double),
            g(AppConfig.TOP_LEFT_LONG, R.string.g_top_left_long, R.string.d_top_left_long),
            g(AppConfig.TOP_RIGHT_DOWN, R.string.g_top_right_down, R.string.d_top_right_down),
            g(AppConfig.TOP_RIGHT_DOUBLE, R.string.g_top_right_double, R.string.d_top_right_double),
            g(AppConfig.TOP_RIGHT_LONG, R.string.g_top_right_long, R.string.d_top_right_long)
    };

    private static final GestureSpec[] HARDWARE_GESTURES = {
            g(AppConfig.SHAKE, R.string.g_shake, R.string.d_shake),
            g(AppConfig.VOLUME_CHORD, R.string.g_volume_chord, R.string.d_volume_chord),
            g(AppConfig.VOLUME_UP_DOUBLE, R.string.g_volume_up_double, R.string.d_volume_up_double),
            g(AppConfig.VOLUME_DOWN_DOUBLE, R.string.g_volume_down_double, R.string.d_volume_down_double),
            g(AppConfig.VOLUME_UP_LONG, R.string.g_volume_up_long, R.string.d_volume_up_long),
            g(AppConfig.VOLUME_DOWN_LONG, R.string.g_volume_down_long, R.string.d_volume_down_long)
    };

    private android.content.SharedPreferences prefs;
    private TextView serviceStatus;
    private GradientDrawable statusDot;
    private Button serviceButton;
    private String[] actionLabels;
    private LauncherPicker picker;
    private final android.util.SparseBooleanArray sections = new android.util.SparseBooleanArray();
    private ScrollView settingsScroll;
    private final WidthSetting widthEdit = new WidthSetting();
    private View detailsHelp, restrictedHelp;
    private final android.os.Handler uiHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable runtimeChanged = this::updateServiceState;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener statusPrefsChanged = (p, key) -> {
        if (key == null || AppConfig.MASTER_ENABLED.equals(key) || AppConfig.gestureForPreferenceKey(key) != null
                || key.endsWith("_app_package")) {
            uiHandler.removeCallbacks(runtimeChanged);
            uiHandler.post(runtimeChanged);
        }
    };
    private static final int EXPORT_PRESET = 3918, IMPORT_PRESET = 3919;
    private static final long PRESET_PROVIDER_TIMEOUT_MS = 25_000L;
    private PresetIoGate.Ticket presetTicket;
    private CancellationSignal presetSignal;
    private Thread presetWorker;
    private Runnable presetTimeout;
    private Button exportPreset, importPreset;
    private boolean resumed, presetBusy;
    private GesturePreset pendingImport, reviewingImport;
    private final android.database.ContentObserver servicesChanged =
            new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())) {
                @Override public void onChange(boolean selfChange) { updateServiceState(); }
            };

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LanguageManager.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadPalette();
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        prefs = getSharedPreferences(AppConfig.PREFS, MODE_PRIVATE);
        AppConfig.ensureDefaults(prefs);
        LanguageManager.syncPlatformLocale(this);
        actionLabels = getResources().getStringArray(R.array.action_labels);
        picker = new LauncherPicker(this, prefs);
        if (savedInstanceState != null) {
            int[] keys = savedInstanceState.getIntArray("sections");
            if (keys != null) for (int key : keys) sections.put(Math.abs(key), key > 0);
            byte[] review = savedInstanceState.getByteArray("presetReview");
            if (review != null) {
                try { pendingImport = GesturePreset.parse(review); }
                catch (IllegalArgumentException invalid) { pendingImport = null; }
            }
        }
        setContentView(buildScreen());
        presetBusy(pendingImport != null);
        if (savedInstanceState != null) {
            int y = savedInstanceState.getInt("scroll");
            settingsScroll.post(() -> settingsScroll.scrollTo(0, y));
        }
    }

    private void loadPalette() {
        bg = getColor(R.color.pg_background);
        primary = getColor(R.color.pg_primary);
        onPrimary = getColor(R.color.pg_on_primary);
        text = getColor(R.color.pg_on_surface);
        secondary = getColor(R.color.pg_on_surface_variant);
        hairline = getColor(R.color.pg_hairline);
        success = getColor(R.color.pg_success);
        warning = getColor(R.color.pg_warning);
        off = getColor(R.color.pg_off);
        medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        picker.resume();
        ServiceConnectionState.GLOBAL.addListener(runtimeChanged);
        prefs.registerOnSharedPreferenceChangeListener(statusPrefsChanged);
        getContentResolver().registerContentObserver(Settings.Secure.getUriFor(
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, servicesChanged);
        updateServiceState();
        if (updateUi != null) updateUi.onResume();
        presentPendingImport();
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (updateUi != null) updateUi.onPause();
        ServiceConnectionState.GLOBAL.removeListener(runtimeChanged);
        prefs.unregisterOnSharedPreferenceChangeListener(statusPrefsChanged);
        uiHandler.removeCallbacks(runtimeChanged);
        flushWidth();
        picker.pause();
        getContentResolver().unregisterContentObserver(servicesChanged);
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        int[] keys = new int[sections.size()];
        for (int i = 0; i < keys.length; i++) keys[i] = sections.keyAt(i) * (sections.valueAt(i) ? 1 : -1);
        state.putIntArray("sections", keys);
        state.putInt("scroll", settingsScroll.getScrollY());
        GesturePreset review = pendingImport != null ? pendingImport : reviewingImport;
        if (review != null) state.putByteArray("presetReview", review.encode());
    }

    @Override
    protected void onDestroy() {
        ServiceConnectionState.GLOBAL.removeListener(runtimeChanged);
        uiHandler.removeCallbacks(runtimeChanged);
        cancelPresetIo(false);
        pendingImport = null;
        if (practiceDialog != null) practiceDialog.dismiss();
        picker.destroy();
        super.onDestroy();
    }

    private void flushWidth() {
        int changed = widthEdit.finish(prefs.getInt(AppConfig.EDGE_WIDTH, 18));
        if (changed != WidthSetting.NO_CHANGE) prefs.edit().putInt(AppConfig.EDGE_WIDTH, changed).apply();
    }

    private com.pixelgesture.update.UpdateUi updateUi;

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == EXPORT_PRESET || requestCode == IMPORT_PRESET) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null
                    && "content".equals(data.getData().getScheme())) {
                transferPreset(requestCode, data.getData());
            } else presetBusy(false);
            return;
        }
        if (updateUi != null) updateUi.onActivityResult(requestCode);
    }

    private View buildScreen() {
        ScrollView scrollView = new ScrollView(this);
        settingsScroll = scrollView;
        scrollView.setBackgroundColor(bg);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(32));
        scrollView.addView(page, new ViewGroup.LayoutParams(-1, -2));

        TextView title = text(getString(R.string.app_name), 26, text);
        title.setTypeface(medium);
        title.setAccessibilityHeading(true);
        page.addView(title, marginParams(-1, -2, 0, 0, 0, 2));
        page.addView(text(getString(R.string.subtitle), 14, secondary), marginParams(-1, -2, 0, 0, 0, 20));

        addStatusPanel(page);
        addPracticeEntry(page);
        addLanguageSection(page);
        addGestureSection(page, R.string.section_edge_title, R.string.section_edge_description, true, CORE_GESTURES);
        addGestureSection(page, R.string.section_advanced_title, R.string.section_advanced_description, false, ADVANCED_GESTURES);
        addGestureSection(page, R.string.section_top_title, R.string.section_top_description, false, TOP_GESTURES);
        addGestureSection(page, R.string.section_hardware_title, R.string.section_hardware_description, false, HARDWARE_GESTURES);
        addTuningSection(page);
        addUpdateSection(page);

        TextView footer = text(getString(R.string.footer, getString(R.string.pg_version_name)), 12, secondary);
        footer.setGravity(Gravity.CENTER);
        footer.setLineSpacing(dp(2), 1f);
        page.addView(footer, marginParams(-1, -2, 0, 28, 0, 0));
        return scrollView;
    }

    /** The one raised surface: real service state, its system-settings entry, and the pause switch. */
    private void addStatusPanel(LinearLayout page) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(14), dp(16), dp(10));
        panel.setBackgroundResource(R.drawable.pg_panel);

        panel.addView(label(R.string.service_status_title), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setMinimumHeight(dp(36));
        View dot = new View(this);
        statusDot = (GradientDrawable) getDrawable(R.drawable.pg_status_dot).mutate();
        statusDot.setColor(secondary);
        dot.setBackground(statusDot);
        dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        statusRow.addView(dot, marginParams(dp(10), dp(10), 0, 0, 10, 0));
        serviceStatus = text(getString(R.string.checking), 17, text);
        serviceStatus.setTypeface(medium);
        statusRow.addView(serviceStatus, new LinearLayout.LayoutParams(0, -2, 1));
        panel.addView(statusRow, marginParams(-1, -2, 0, 4, 0, 0));

        serviceButton = button(getString(R.string.open_accessibility_settings), true);
        serviceButton.setOnClickListener(v -> openAccessibilitySettings());
        panel.addView(serviceButton, marginParams(-1, -2, 0, 10, 0, 0));
        Button details = button(getString(R.string.open_app_details), false);
        details.setOnClickListener(v -> openAppDetails());
        panel.addView(details, marginParams(-1, -2, 0, 8, 0, 0));
        detailsHelp = details;
        restrictedHelp = text(getString(R.string.restricted_settings_help), 13, secondary);
        panel.addView(restrictedHelp, marginParams(-1, -2, 0, 8, 0, 0));

        panel.addView(divider(), marginParams(-1, 1, 0, 16, 0, 12));
        panel.addView(label(R.string.master_title), new LinearLayout.LayoutParams(-1, -2));
        Switch master = switchRow(getString(R.string.master_switch));
        master.setChecked(prefs.getBoolean(AppConfig.MASTER_ENABLED, true));
        master.setOnCheckedChangeListener((buttonView, checked) -> {
            prefs.edit().putBoolean(AppConfig.MASTER_ENABLED, checked).apply();
            updateServiceState();
        });
        panel.addView(master, new LinearLayout.LayoutParams(-1, -2));
        panel.addView(text(getString(R.string.master_description), 13, secondary), marginParams(-1, -2, 0, 0, 0, 6));
        page.addView(panel, marginParams(-1, -2, 0, 0, 0, 12));
    }

    /** Local practice is always available, even with Accessibility turned off. */
    private void addPracticeEntry(LinearLayout page) {
        Button practice = button(getString(R.string.practice_title), false);
        practice.setOnClickListener(v -> showPractice());
        page.addView(practice, marginParams(-1, -2, 0, 0, 0, 8));
        page.addView(text(getString(R.string.practice_entry), 13, secondary),
                marginParams(-1, -2, 0, 0, 0, 12));
    }

    private AlertDialog practiceDialog;

    private void showPractice() {
        if (practiceDialog != null && practiceDialog.isShowing()) return;
        String[] zones = {getString(R.string.practice_left), getString(R.string.practice_right),
                getString(R.string.practice_bottom), getString(R.string.practice_top_left),
                getString(R.string.practice_top_right)};
        int[] zone = {TouchGesture.LEFT};
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(8), dp(24), dp(16));
        scroll.addView(content, new ViewGroup.LayoutParams(-1, -2));
        content.addView(text(getString(R.string.practice_description), 14, secondary),
                marginParams(-1, -2, 0, 0, 0, 12));
        Button choice = valueButton("");
        content.addView(choice, new LinearLayout.LayoutParams(-1, -2));
        TextView count = text("", 13, secondary);
        content.addView(count, marginParams(-1, -2, 0, 8, 0, 8));
        TextView result = text(getString(R.string.practice_waiting), 15, text);
        result.setTypeface(medium);
        // Reserve the normal wrapped result height: repeated gestures must not recenter the touch pad.
        result.setMinLines(3);
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        GesturePracticePad pad = new GesturePracticePad(this, prefs, (key, storedAction) -> {
            if (key == null) { result.setText(R.string.practice_waiting); return; }
            int idx = actionIndex(storedAction);
            String action = idx >= 0 ? actionLabels[idx] : getString(R.string.unknown_action);
            result.setText(getString(R.string.practice_recognized, gestureTitle(key), action));
        });
        // Keep the virtual pad well inside the system edge strips, even with the maximum edge width.
        content.addView(pad, marginParams(-1, dp(180), 16, 0, 16, 10));
        content.addView(result, new LinearLayout.LayoutParams(-1, -2));
        Runnable select = () -> {
            choice.setText(getString(R.string.practice_zone, zones[zone[0]]));
            int n = pad.selectZone(zone[0]);
            count.setText(n == 0 ? getString(R.string.practice_no_binding)
                    : getString(R.string.practice_active_count, n));
        };
        choice.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.practice_choose_zone)
                .setSingleChoiceItems(zones, zone[0], (dialog, which) -> {
                    dialog.dismiss(); zone[0] = which; select.run();
                }).setNegativeButton(R.string.cancel, null).show());
        select.run();
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.practice_title)
                .setView(scroll).setPositiveButton(R.string.practice_close, null).create();
        practiceDialog = dialog;
        dialog.setOnDismissListener(d -> {
            pad.dispose();
            if (practiceDialog == dialog) practiceDialog = null;
        });
        dialog.show();
    }

    private void addLanguageSection(LinearLayout page) {
        LinearLayout section = section(page);
        addSectionTitle(section, R.string.language_title, R.string.language_description);
        String[] languages = {getString(R.string.language_english), getString(R.string.language_chinese)};
        int current = AppConfig.LANGUAGE_CHINESE.equals(LanguageManager.current(this)) ? 1 : 0;
        Button select = valueButton(languages[current]);
        select.setContentDescription(getString(R.string.setting_choice, getString(R.string.language_title), languages[current]));
        select.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.language_title)
                .setSingleChoiceItems(languages, current, (dialog, which) -> {
                    dialog.dismiss();
                    String chosen = which == 1 ? AppConfig.LANGUAGE_CHINESE : AppConfig.LANGUAGE_ENGLISH;
                    LanguageManager.setLanguage(this, chosen);
                    if (Build.VERSION.SDK_INT < 33 && current != which) recreate();
                }).setNegativeButton(R.string.cancel, null).show());
        section.addView(select, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addGestureSection(LinearLayout page, int titleRes, int descriptionRes,
                                   boolean initiallyExpanded, GestureSpec[] specs) {
        LinearLayout section = section(page);
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setMinimumHeight(dp(48));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(getString(titleRes), 17, text);
        title.setTypeface(medium);
        titles.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView summary = text("", 13, secondary);
        titles.addView(summary, marginParams(-1, -2, 0, 2, 0, 0));
        heading.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        Runnable renderSummary = () -> summary.setText(getString(R.string.section_enabled_count,
                enabledCount(specs), specs.length));
        renderSummary.run();
        boolean expanded = sections.get(titleRes, initiallyExpanded);
        Button toggle = textButton(getString(expanded ? R.string.hide_section : R.string.show_section));
        toggle.setContentDescription(getString(R.string.setting_choice, title.getText(), toggle.getText()));
        title.setAccessibilityHeading(true);
        heading.addView(toggle, marginParams(-2, -2, 8, 0, 0, 0));
        section.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        TextView description = text(getString(descriptionRes), 13, secondary);
        section.addView(description, marginParams(-1, -2, 0, 4, 0, 4));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        section.addView(content, new LinearLayout.LayoutParams(-1, -2));
        boolean[] built = {false};
        Runnable buildRows = () -> {
            if (built[0]) return;
            built[0] = true;
            for (int i = 0; i < specs.length; i++) addBinding(content, specs[i], i == 0, renderSummary);
        };
        if (expanded) {
            buildRows.run();
            content.setVisibility(View.VISIBLE);
        } else {
            content.setVisibility(View.GONE);
        }
        description.setVisibility(content.getVisibility());
        toggle.setOnClickListener(v -> {
            boolean show = content.getVisibility() != View.VISIBLE;
            if (show) buildRows.run();
            content.setVisibility(show ? View.VISIBLE : View.GONE);
            description.setVisibility(content.getVisibility());
            if (show) quietReveal(content);
            else { content.animate().cancel(); content.setAlpha(1f); }
            sections.put(titleRes, show);
            picker.refreshLabels();
            toggle.setText(show ? R.string.hide_section : R.string.show_section);
            toggle.setContentDescription(getString(R.string.setting_choice, title.getText(), toggle.getText()));
        });
    }

    private int enabledCount(GestureSpec[] specs) {
        int count = 0;
        for (GestureSpec spec : specs) {
            if (AppConfig.bindingActive(prefs, spec.key)) count++;
        }
        return count;
    }

    /** A short fade only; skipped entirely when the system has animations turned off. */
    private void quietReveal(View view) {
        view.animate().cancel();
        if (!ValueAnimator.areAnimatorsEnabled()) { view.setAlpha(1f); return; }
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(160).start();
    }

    private void addTuningSection(LinearLayout page) {
        LinearLayout section = section(page);
        addSectionTitle(section, R.string.section_tuning_title, R.string.section_tuning_description);
        int width = Math.max(12, Math.min(40, prefs.getInt(AppConfig.EDGE_WIDTH, 18)));
        TextView widthLabel = text(getString(R.string.edge_width_format, width), 15, text);
        section.addView(widthLabel, marginParams(-1, -2, 0, 4, 0, 0));
        SeekBar widthBar = new SeekBar(this);
        widthBar.setMax(28);
        widthBar.setProgress(width - 12);
        widthBar.setContentDescription(getString(R.string.edge_width_format, width));
        widthBar.setProgressTintList(ColorStateList.valueOf(primary));
        widthBar.setThumbTintList(ColorStateList.valueOf(primary));
        widthBar.setProgressBackgroundTintList(ColorStateList.valueOf(secondary));
        widthBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = 12 + progress;
                widthLabel.setText(getString(R.string.edge_width_format, value));
                seekBar.setContentDescription(widthLabel.getText());
                if (fromUser) {
                    if (widthEdit.change(value)) flushWidth();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { widthEdit.begin(); }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { flushWidth(); }
        });
        section.addView(widthBar, new LinearLayout.LayoutParams(-1, dp(48)));
        Switch haptic = switchRow(getString(R.string.haptic_feedback));
        haptic.setChecked(prefs.getBoolean(AppConfig.HAPTIC, true));
        haptic.setOnCheckedChangeListener((buttonView, checked) -> prefs.edit().putBoolean(AppConfig.HAPTIC, checked).apply());
        section.addView(haptic, new LinearLayout.LayoutParams(-1, -2));

        addTouchChoice(section, R.string.touch_sensitivity_title, R.string.touch_sensitivity_description,
                AppConfig.TOUCH_SENSITIVITY, TouchProfile.SENSITIVITY,
                new int[]{R.string.touch_shorter, R.string.touch_standard, R.string.touch_longer}, 1);
        addTouchChoice(section, R.string.tap_timing_title, R.string.tap_timing_description,
                AppConfig.TAP_TIMING, TouchProfile.TIMING,
                new int[]{R.string.tap_system, R.string.tap_relaxed}, 0);

        section.addView(divider(), marginParams(-1, 1, 0, 12, 0, 12));
        addPresetControls(section);

        section.addView(divider(), marginParams(-1, 1, 0, 12, 0, 12));
        TextView resetTitle = text(getString(R.string.reset_title), 15, text);
        resetTitle.setTypeface(medium);
        section.addView(resetTitle, marginParams(-1, -2, 0, 0, 0, 2));
        section.addView(text(getString(R.string.reset_description), 13, secondary), marginParams(-1, -2, 0, 0, 0, 8));
        Button reset = button(getString(R.string.reset_button), false);
        reset.setOnClickListener(v -> confirmReset());
        section.addView(reset, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addTouchChoice(LinearLayout parent, int title, int description, String preference,
                                String[] keys, int[] titles, int defaultIndex) {
        TextView heading = text(getString(title), 15, text);
        heading.setTypeface(medium);
        parent.addView(heading, marginParams(-1, -2, 0, 12, 0, 2));
        parent.addView(text(getString(description), 13, secondary), marginParams(-1, -2, 0, 0, 0, 6));
        String[] labels = new String[titles.length];
        for (int i = 0; i < titles.length; i++) labels[i] = getString(titles[i]);
        Button button = valueButton("");
        Runnable render = () -> {
            String value = prefs.getString(preference, keys[defaultIndex]);
            int index = defaultIndex;
            for (int i = 0; i < keys.length; i++) if (keys[i].equals(value)) index = i;
            button.setText(labels[index]);
            button.setContentDescription(getString(R.string.setting_choice, getString(title), labels[index]));
        };
        render.run();
        button.setOnClickListener(v -> {
            int current = defaultIndex;
            for (int i = 0; i < keys.length; i++)
                if (keys[i].equals(prefs.getString(preference, keys[defaultIndex]))) current = i;
            new AlertDialog.Builder(this).setTitle(title)
                    .setSingleChoiceItems(labels, current, (dialog, which) -> {
                        dialog.dismiss();
                        if (!keys[which].equals(prefs.getString(preference, keys[defaultIndex])))
                            prefs.edit().putString(preference, keys[which]).apply();
                        render.run();
                    }).setNegativeButton(R.string.cancel, null).show();
        });
        parent.addView(button, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addPresetControls(LinearLayout parent) {
        TextView heading = text(getString(R.string.preset_title), 15, text);
        heading.setTypeface(medium);
        heading.setAccessibilityHeading(true);
        parent.addView(heading, marginParams(-1, -2, 0, 0, 0, 2));
        parent.addView(text(getString(R.string.preset_description), 13, secondary), marginParams(-1, -2, 0, 0, 0, 8));
        exportPreset = button(getString(R.string.preset_export), false);
        importPreset = button(getString(R.string.preset_import), false);
        exportPreset.setOnClickListener(v -> choosePreset(EXPORT_PRESET));
        importPreset.setOnClickListener(v -> choosePreset(IMPORT_PRESET));
        parent.addView(exportPreset, new LinearLayout.LayoutParams(-1, -2));
        parent.addView(importPreset, marginParams(-1, -2, 0, 8, 0, 0));
    }

    private void presetBusy(boolean value) {
        presetBusy = value;
        if (exportPreset != null) exportPreset.setEnabled(!value);
        if (importPreset != null) importPreset.setEnabled(!value);
    }

    private void choosePreset(int requestCode) {
        if (presetBusy) return;
        if (PresetIoGate.GLOBAL.busy()) {
            Toast.makeText(this, R.string.preset_provider_busy, Toast.LENGTH_LONG).show();
            return;
        }
        flushWidth();
        // Fail before creating a new user document if existing stored values cannot be exported.
        if (requestCode == EXPORT_PRESET) {
            try { GesturePreset.from(prefs).encode(); }
            catch (IllegalArgumentException invalid) {
                Toast.makeText(this, R.string.preset_failed, Toast.LENGTH_LONG).show();
                return;
            }
        }
        Intent intent = new Intent(requestCode == EXPORT_PRESET ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(requestCode == EXPORT_PRESET ? "text/plain" : "*/*");
        if (requestCode == EXPORT_PRESET) intent.putExtra(Intent.EXTRA_TITLE, "PixelGesture-settings.pgpreset");
        presetBusy(true);
        try { startActivityForResult(intent, requestCode); }
        catch (android.content.ActivityNotFoundException | SecurityException e) {
            presetBusy(false);
            Toast.makeText(this, R.string.preset_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void transferPreset(int requestCode, Uri uri) {
        if (isFinishing() || isDestroyed()) return;
        presetBusy(true);
        // Snapshot exactly once before the worker; SAF owns the explicitly chosen document only.
        final byte[] bytes;
        try { bytes = requestCode == EXPORT_PRESET ? GesturePreset.from(prefs).encode() : null; }
        catch (IllegalArgumentException e) {
            presetBusy(false);
            Toast.makeText(this, R.string.preset_failed, Toast.LENGTH_LONG).show();
            return;
        }
        final PresetIoGate.Ticket ticket = PresetIoGate.GLOBAL.begin();
        if (ticket == null) {
            presetBusy(false);
            Toast.makeText(this, R.string.preset_provider_busy, Toast.LENGTH_LONG).show();
            return;
        }
        final CancellationSignal signal = new CancellationSignal();
        final long deadline = android.os.SystemClock.elapsedRealtime() + PRESET_PROVIDER_TIMEOUT_MS;
        presetTicket = ticket;
        presetSignal = signal;
        presetWorker = new Thread(() -> {
            GesturePreset candidate = null;
            boolean success = false;
            try {
                if (ticket.cancelled()) throw new IOException("Cancelled");
                // Cancellation is supported by the chosen document provider when available.
                // Do not assume an unresponsive provider actually exits at the UI deadline.
                if (requestCode == EXPORT_PRESET) {
                    try (AssetFileDescriptor fd = getContentResolver().openAssetFileDescriptor(uri, "wt", signal)) {
                        if (fd == null || ticket.cancelled() || Thread.currentThread().isInterrupted())
                            throw new IOException("No selected document");
                        try (OutputStream out = fd.createOutputStream()) { out.write(bytes); }
                    }
                } else {
                    try (AssetFileDescriptor fd = getContentResolver().openAssetFileDescriptor(uri, "r", signal)) {
                        if (fd == null || ticket.cancelled()) throw new IOException("No selected document");
                        try (InputStream in = fd.createInputStream()) { candidate = GesturePreset.read(in); }
                    }
                }
                success = !ticket.cancelled() && !Thread.currentThread().isInterrupted()
                        && android.os.SystemClock.elapsedRealtime() < deadline;
            } catch (IOException | IllegalArgumentException | SecurityException | OperationCanceledException ignored) {
                // Report only a generic selected-document failure, never provider or app target internals.
            } finally {
                final GesturePreset result = candidate;
                final boolean completed = success;
                runOnUiThread(() -> finishPresetIo(ticket, requestCode, result, completed));
            }
        }, "PixelGesture-preset");
        presetTimeout = () -> cancelPresetIo(true);
        uiHandler.postDelayed(presetTimeout, PRESET_PROVIDER_TIMEOUT_MS);
        try { presetWorker.start(); }
        catch (RuntimeException failedToStart) { finishPresetIo(ticket, requestCode, null, false); }
    }

    private void cancelPresetIo(boolean timedOut) {
        if (presetTimeout != null) uiHandler.removeCallbacks(presetTimeout);
        PresetIoGate.Ticket ticket = presetTicket;
        if (!PresetIoGate.GLOBAL.cancel(ticket)) return;
        // Do not block the main thread on a provider's cancellation binder call.
        CancellationSignal signal = presetSignal;
        Thread signalWorker = new Thread(signal::cancel, "PixelGesture-preset-cancel");
        signalWorker.setDaemon(true);
        signalWorker.start();
        if (presetWorker != null) presetWorker.interrupt();
        if (timedOut && !isFinishing() && !isDestroyed())
            Toast.makeText(this, R.string.preset_provider_timeout, Toast.LENGTH_LONG).show();
    }

    private void finishPresetIo(PresetIoGate.Ticket ticket, int requestCode, GesturePreset result, boolean completed) {
        boolean admitted = PresetIoGate.GLOBAL.finish(ticket);
        if (presetTicket != ticket) return;
        if (presetTimeout != null) uiHandler.removeCallbacks(presetTimeout);
        presetTicket = null; presetSignal = null; presetWorker = null; presetTimeout = null;
        if (isFinishing() || isDestroyed()) return;
        if (!admitted) { presetBusy(false); return; } // No canceled/stale result crosses the preview boundary.
        if (!completed || (requestCode == IMPORT_PRESET && result == null)) {
            presetBusy(false);
            Toast.makeText(this, R.string.preset_failed, Toast.LENGTH_LONG).show();
        } else if (requestCode == EXPORT_PRESET) {
            presetBusy(false);
            Toast.makeText(this, R.string.preset_exported, Toast.LENGTH_SHORT).show();
        } else {
            pendingImport = result;
            presentPendingImport();
        }
    }

    private String gestureTitle(String key) {
        for (GestureSpec[] group : new GestureSpec[][]{CORE_GESTURES, ADVANCED_GESTURES, TOP_GESTURES, HARDWARE_GESTURES})
            for (GestureSpec spec : group) if (spec.key.equals(key)) return getString(spec.title);
        throw new IllegalArgumentException("Unknown preset gesture");
    }

    private void presentPendingImport() {
        if (!resumed || pendingImport == null || isFinishing() || isDestroyed()) return;
        GesturePreset candidate = pendingImport;
        pendingImport = null;
        reviewingImport = candidate;
        List<GesturePreset.Binding> active = candidate.activeBindings();
        StringBuilder detail = new StringBuilder(getString(R.string.preset_review_detail, AppConfig.ALL_GESTURES.length, active.size()));
        if (!active.isEmpty()) {
            detail.append("\n\n").append(getString(R.string.preset_active_review));
            for (GesturePreset.Binding binding : active) {
                String action = actionLabels[actionIndex(binding.action)];
                if (AppConfig.OPEN_APP.equals(binding.action))
                    action = getString(R.string.preset_app_review, action, binding.target);
                detail.append("\n").append(getString(R.string.setting_choice, gestureTitle(binding.gesture), action));
            }
        }
        AlertDialog review = new AlertDialog.Builder(this)
                .setTitle(R.string.preset_review_title)
                .setMessage(detail.toString())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.preset_apply, (d, choice) -> {
                    reviewingImport = null;
                    candidate.apply(prefs);
                    Toast.makeText(this, R.string.preset_imported, Toast.LENGTH_SHORT).show();
                    recreate();
                }).create();
        review.setOnDismissListener(d -> {
            if (reviewingImport == candidate) reviewingImport = null;
            presetBusy(false);
        });
        review.show();
    }

    /** UpdateUi owns all update behavior; this only frames and styles the views it adds. */
    private void addUpdateSection(LinearLayout page) {
        LinearLayout section = section(page);
        TextView title = text(getString(R.string.section_updates_title), 17, text);
        title.setTypeface(medium);
        title.setAccessibilityHeading(true);
        section.addView(title, marginParams(-1, -2, 0, 0, 0, 4));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        section.addView(box, new LinearLayout.LayoutParams(-1, -2));
        updateUi = com.pixelgesture.update.UpdateUi.addTo(this, box);
        for (int i = 0; i < box.getChildCount(); i++) {
            View child = box.getChildAt(i);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            if (child instanceof Switch) {
                styleSwitch((Switch) child);
            } else if (child instanceof Button) {
                styleButton((Button) child, false);
                params.topMargin = dp(8);
            } else if (child instanceof TextView) {
                ((TextView) child).setTextSize(13);
                ((TextView) child).setTextColor(secondary);
                params.bottomMargin = dp(4);
            }
            child.setLayoutParams(params);
        }
    }

    private void addBinding(LinearLayout parent, GestureSpec spec, boolean first, Runnable onToggled) {
        if (!first) parent.addView(divider(), new LinearLayout.LayoutParams(-1, 1));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(first ? 4 : 10), 0, dp(12));
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = text(getString(spec.title), 15, text);
        label.setTypeface(medium);
        heading.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        Switch enabled = new Switch(this);
        enabled.setContentDescription(getString(spec.title));
        enabled.setChecked(prefs.getBoolean(AppConfig.enabledKey(spec.key), false));
        enabled.setOnCheckedChangeListener((buttonView, checked) -> {
            prefs.edit().putBoolean(AppConfig.enabledKey(spec.key), checked).apply();
            onToggled.run();
        });
        enabled.setMinimumWidth(dp(48));
        enabled.setMinimumHeight(dp(48));
        enabled.setBackgroundResource(R.drawable.pg_press);
        heading.addView(enabled, marginParams(-2, -2, 8, 0, 0, 0));
        heading.setMinimumHeight(dp(48));
        row.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        row.addView(text(getString(spec.description), 13, secondary), marginParams(-1, -2, 0, 0, 0, 8));

        Button action = valueButton("");
        Button appButton = valueButton("");
        appButton.setTextColor(textColors(text));
        appButton.setTypeface(Typeface.DEFAULT);
        Runnable render = () -> {
            String key = prefs.getString(spec.key, AppConfig.NONE);
            int index = actionIndex(key);
            String display = index >= 0 ? actionLabels[index] : getString(R.string.unknown_action);
            action.setText(display);
            action.setContentDescription(getString(R.string.setting_choice, getString(spec.title), display));
            picker.refresh(spec.key);
            appButton.setContentDescription(getString(R.string.setting_choice,
                    getString(spec.title), appButton.getText()));
            onToggled.run();
        };
        picker.bind(spec.key, appButton);
        render.run();
        action.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(spec.title)
                .setSingleChoiceItems(actionLabels, actionIndex(prefs.getString(spec.key, AppConfig.NONE)),
                        (dialog, which) -> {
                            dialog.dismiss();
                            String target = AppConfig.ACTION_KEYS[which];
                            if (AppConfig.OPEN_APP.equals(target) && !target.equals(prefs.getString(spec.key, AppConfig.NONE))) {
                                picker.chooseActionTarget(spec.key, action, render);
                                return;
                            }
                            if (!target.equals(prefs.getString(spec.key, AppConfig.NONE)))
                                prefs.edit().putString(spec.key, target).apply();
                            render.run();
                        }).setNegativeButton(R.string.cancel, null).show());
        row.addView(action, new LinearLayout.LayoutParams(-1, -2));
        row.addView(appButton, marginParams(-1, -2, 0, 6, 0, 0));
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private static int actionIndex(String action) {
        for (int i = 0; i < AppConfig.ACTION_KEYS.length; i++)
            if (AppConfig.ACTION_KEYS[i].equals(action)) return i;
        return -1;
    }

    private void confirmReset() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.reset_confirm_title)
                .setMessage(R.string.reset_confirm_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.reset_confirm, (dialog, which) -> {
                    widthEdit.finish(prefs.getInt(AppConfig.EDGE_WIDTH, 18));
                    AppConfig.resetToSafeDefaults(prefs);
                    Toast.makeText(this, R.string.reset_done, Toast.LENGTH_SHORT).show();
                    recreate();
                })
                .show();
    }

    // ---- Shared visual vocabulary -------------------------------------------------------------

    /** Flat section on the page background, separated by a hairline rather than a card. */
    private LinearLayout section(LinearLayout page) {
        page.addView(divider(), marginParams(-1, 1, 0, 12, 0, 0));
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(0, dp(14), 0, dp(4));
        page.addView(section, new LinearLayout.LayoutParams(-1, -2));
        return section;
    }

    private void addSectionTitle(LinearLayout parent, int titleRes, int descriptionRes) {
        TextView title = text(getString(titleRes), 17, text);
        title.setTypeface(medium);
        title.setAccessibilityHeading(true);
        parent.addView(title, marginParams(-1, -2, 0, 0, 0, 2));
        parent.addView(text(getString(descriptionRes), 13, secondary), marginParams(-1, -2, 0, 0, 0, 10));
    }

    /** Compact lavender label used inside the status panel. */
    private TextView label(int res) {
        TextView label = text(getString(res), 12, primary);
        label.setTypeface(medium);
        label.setLetterSpacing(0.04f);
        label.setAccessibilityHeading(true);
        return label;
    }

    private View divider() {
        View line = new View(this);
        line.setBackgroundColor(hairline);
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return line;
    }

    private Button button(String label, boolean filled) {
        Button button = new Button(this);
        button.setText(label);
        styleButton(button, filled);
        return button;
    }

    /** Filled accent for the one primary call to action; tonal otherwise. Height grows with font scale. */
    private void styleButton(Button button, boolean filled) {
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(medium);
        button.setStateListAnimator(null);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setBackgroundResource(filled ? R.drawable.pg_button_primary : R.drawable.pg_button_tonal);
        button.setPadding(dp(16), dp(10), dp(16), dp(10));
        button.setTextColor(textColors(filled ? onPrimary : primary));
    }

    /** Shows a current choice: start-aligned so long or translated values wrap naturally. */
    private Button valueButton(String label) {
        Button button = button(label, false);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return button;
    }

    private Button textButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(medium);
        button.setStateListAnimator(null);
        button.setMinWidth(dp(48));
        button.setMinimumWidth(dp(48));
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setBackgroundResource(R.drawable.pg_press);
        button.setPadding(dp(14), dp(8), dp(14), dp(8));
        button.setTextColor(textColors(primary));
        return button;
    }

    private Switch switchRow(String label) {
        Switch view = new Switch(this);
        view.setText(label);
        styleSwitch(view);
        return view;
    }

    private void styleSwitch(Switch view) {
        view.setTextColor(textColors(text));
        view.setTextSize(15);
        view.setMinHeight(dp(48));
        view.setMinimumHeight(dp(48));
        view.setSwitchPadding(dp(16));
        view.setBackgroundResource(R.drawable.pg_press);
        view.setPadding(0, dp(6), 0, dp(6));
    }

    private ColorStateList textColors(int color) {
        int disabled = Color.argb(97, Color.red(text), Color.green(text), Color.blue(text));
        return new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{disabled, color});
    }

    private TextView text(String value, int sizeSp, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setLineSpacing(dp(1), 1f);
        return view;
    }

    private LinearLayout.LayoutParams marginParams(int width, int height, int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void openAccessibilitySettings() {
        if (!launchSettings(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
            fallbackSettings();
    }

    private void openAppDetails() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
        if (!launchSettings(intent)) fallbackSettings();
    }

    private boolean launchSettings(Intent intent) {
        try { startActivity(intent); return true; }
        catch (android.content.ActivityNotFoundException | SecurityException unavailable) { return false; }
    }

    private void fallbackSettings() {
        if (!launchSettings(new Intent(Settings.ACTION_SETTINGS)))
            Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_SHORT).show();
    }

    private boolean isServiceEnabled() {
        AccessibilityManager manager = (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (manager == null) return false;
        List<AccessibilityServiceInfo> services = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        String expected = getPackageName() + "/" + GestureAccessibilityService.class.getName();
        for (AccessibilityServiceInfo info : services) {
            if (info.getResolveInfo() != null && info.getResolveInfo().serviceInfo != null) {
                String actual = info.getResolveInfo().serviceInfo.packageName + "/" + info.getResolveInfo().serviceInfo.name;
                if (expected.equals(actual)) return true;
            }
        }
        return false;
    }

    private void updateServiceState() {
        if (serviceStatus == null) return;
        boolean enabled = isServiceEnabled();
        boolean anyBinding = false;
        for (String gesture : AppConfig.ALL_GESTURES) if (AppConfig.bindingActive(prefs, gesture)) { anyBinding = true; break; }
        ServiceConnectionState.Status state = ServiceConnectionState.GLOBAL.status(
                enabled, prefs.getBoolean(AppConfig.MASTER_ENABLED, true), anyBinding);
        int label, color;
        switch (state) {
            case CONNECTED: label = R.string.service_enabled; color = success; break;
            case CONNECTING: label = R.string.service_connecting; color = warning; break;
            case PAUSED: label = R.string.service_paused; color = warning; break;
            case NO_BINDINGS: label = R.string.service_no_bindings; color = warning; break;
            default: label = R.string.service_disabled; color = off;
        }
        serviceStatus.setText(label);
        int help = !enabled && Build.VERSION.SDK_INT >= 33 ? View.VISIBLE : View.GONE;
        detailsHelp.setVisibility(help);
        restrictedHelp.setVisibility(help);
        // Colour is reinforcement only; the status text always states the condition.
        statusDot.setColor(color);
        // Enabling is the primary call to action only while the service is actually off.
        styleButton(serviceButton, !enabled);
        serviceButton.setText(enabled ? R.string.manage_accessibility_service : R.string.open_accessibility_settings);
    }


}

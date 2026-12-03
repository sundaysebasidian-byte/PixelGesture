package com.pixelgesture;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Only requests launcher-visible apps and only when a visible binding needs them. */
final class LauncherPicker {
    private final Activity screen;
    private final SharedPreferences prefs;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Map<String, Button> buttons = new LinkedHashMap<>();
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            invalidate();
            refreshLabels();
        }
    };
    private int version;
    private boolean active, loading;
    private AppCatalog catalog;
    private final PickerRequests requests = new PickerRequests();
    private AlertDialog dialog;
    // Choosing "Open app" is a draft until a specific target is picked.
    private String draftKey, priorAction;
    private Button draftAnchor;
    private Runnable onAssigned;

    LauncherPicker(Activity screen, SharedPreferences prefs) {
        this.screen = screen;
        this.prefs = prefs;
    }

    void bind(String gesture, Button button) {
        buttons.put(gesture, button);
        button.setOnClickListener(v -> {
            if (!active || !visible(gesture)) return;
            clearDraft();
            request(gesture);
        });
        refresh(gesture);
    }

    void chooseActionTarget(String gesture, Button actionButton, Runnable afterSave) {
        if (!active || !actionButton.isShown()) return;
        if (dialog != null) dialog.dismiss();
        clearDraft();
        draftKey = gesture;
        priorAction = prefs.getString(gesture, AppConfig.NONE);
        draftAnchor = actionButton;
        onAssigned = afterSave;
        request(gesture);
    }

    private void request(String gesture) {
        requests.choose(gesture);
        if (catalog != null) showIfRequested();
        else {
            refreshLabels(false);
            if (gesture.equals(draftKey))
                Toast.makeText(screen, R.string.loading_apps, Toast.LENGTH_SHORT).show();
            load();
        }
    }

    private void clearDraft() {
        draftKey = priorAction = null;
        draftAnchor = null;
        onAssigned = null;
    }

    void refresh(String gesture) { render(gesture, true); }

    private void render(String gesture, boolean allowLoad) {
        Button button = buttons.get(gesture);
        boolean openApp = AppConfig.OPEN_APP.equals(prefs.getString(gesture, AppConfig.NONE));
        button.setVisibility(openApp ? View.VISIBLE : View.GONE);
        if (!openApp) {
            if (!gesture.equals(draftKey)) requests.remove(gesture);
            return;
        }
        if (catalog == null && requests.isPending(gesture)) {
            button.setText(R.string.loading_apps);
            return;
        }
        if (catalog == null && requests.needsRetry(gesture)) {
            button.setText(R.string.retry_app_list);
            return;
        }
        String pkg = packageFor(gesture);
        if (pkg.isEmpty()) button.setText(R.string.choose_app);
        else if (catalog == null) {
            // A selected but hidden row must not cause PackageManager work on the UI thread.
            button.setText(screen.getString(R.string.selected_app_format, pkg));
            if (allowLoad && active && button.isShown()) load();
        } else {
            AppCatalog.Entry e = catalog.find(pkg);
            button.setText(e == null ? screen.getString(R.string.selected_app_unavailable)
                    : screen.getString(R.string.selected_app_format, e.display));
        }
    }

    void resume() {
        active = true;
        IntentFilter updates = new IntentFilter();
        updates.addAction(Intent.ACTION_PACKAGE_ADDED);
        updates.addAction(Intent.ACTION_PACKAGE_REMOVED);
        updates.addAction(Intent.ACTION_PACKAGE_CHANGED);
        updates.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) screen.registerReceiver(changes, updates, Context.RECEIVER_NOT_EXPORTED);
        else screen.registerReceiver(changes, updates);
        refreshLabels();
    }

    void pause() {
        active = false;
        screen.unregisterReceiver(changes);
        invalidate();
    }

    void destroy() { worker.shutdownNow(); }

    private void invalidate() {
        version++;
        catalog = null;
        requests.reset();
        clearDraft();
        if (dialog != null) dialog.dismiss();
    }

    void refreshLabels() { refreshLabels(true); }

    private void refreshLabels(boolean allowLoad) {
        for (String k : buttons.keySet()) render(k, allowLoad);
    }

    private String packageFor(String gesture) {
        return prefs.getString(AppConfig.appPackageKey(gesture), "");
    }

    private boolean visible(String key) {
        if (key.equals(draftKey))
            return draftAnchor.isShown() && priorAction.equals(prefs.getString(key, AppConfig.NONE));
        Button b = buttons.get(key);
        return b != null && b.isShown() && AppConfig.OPEN_APP.equals(prefs.getString(key, AppConfig.NONE));
    }

    private void load() {
        if (loading || !active || screen.isFinishing()) return;
        loading = true;
        int start = version;
        worker.execute(() -> {
            AppCatalog built;
            try { built = query(); } catch (RuntimeException unavailable) { built = null; }
            AppCatalog result = built;
            screen.runOnUiThread(() -> {
                loading = false;
                if (!active || screen.isDestroyed() || screen.isFinishing()) return;
                if (start != version) {
                    if (requests.hasPending()) load(); else refreshLabels();
                    return;
                }
                // An unavailable PackageManager is not proof the user has no launchable apps.
                if (result == null) {
                    boolean userWasWaiting = requests.hasPending();
                    requests.fail();
                    clearDraft();
                    refreshLabels(false);
                    if (userWasWaiting)
                        Toast.makeText(screen, R.string.retry_app_list, Toast.LENGTH_SHORT).show();
                    return;
                }
                catalog = result;
                refreshLabels();
                showIfRequested();
            });
        });
    }

    @SuppressWarnings("deprecation")
    private AppCatalog query() {
        PackageManager pm = screen.getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> candidates = pm.queryIntentActivities(intent, 0);
        List<AppCatalog.Entry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo r : candidates) {
            if (r.activityInfo == null || !r.activityInfo.enabled || !r.activityInfo.exported) continue;
            ApplicationInfo a = r.activityInfo.applicationInfo;
            if (a == null || !a.enabled || (a.flags & ApplicationInfo.FLAG_SUSPENDED) != 0) continue;
            String pkg = r.activityInfo.packageName;
            if (!seen.add(pkg)) continue;
            CharSequence name;
            try { name = a.loadLabel(pm); } catch (RuntimeException staleEntry) { name = pkg; }
            entries.add(new AppCatalog.Entry(pkg, name == null ? null : name.toString()));
        }
        return new AppCatalog(entries, screen.getResources().getConfiguration().getLocales().get(0));
    }

    private void showIfRequested() {
        String key = requests.take();
        if (key == null) return;
        if (!active || !visible(key)) { clearDraft(); return; }
        final AppCatalog snapshot = catalog;
        if (snapshot.rows.isEmpty()) {
            clearDraft();
            catalog = null; // Managed profiles may temporarily be locked; a tap can always retry.
            Toast.makeText(screen, R.string.no_launchable_apps, Toast.LENGTH_SHORT).show();
            return;
        }
        if (dialog != null) dialog.dismiss();
        LinearLayout box = new LinearLayout(screen);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText search = new EditText(screen);
        search.setSingleLine();
        search.setHint(R.string.search_apps);
        ListView list = new ListView(screen);
        list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        final ArrayAdapter<AppCatalog.Entry> adapter = new ArrayAdapter<>(screen,
                android.R.layout.simple_list_item_single_choice, new ArrayList<>());
        list.setAdapter(adapter);
        TextView empty = new TextView(screen);
        empty.setGravity(android.view.Gravity.CENTER);
        empty.setText(R.string.no_matching_apps);
        box.addView(search);
        box.addView(list, new LinearLayout.LayoutParams(-1, -2));
        box.addView(empty);
        list.setEmptyView(empty);
        Runnable filter = () -> {
            List<AppCatalog.Entry> matches = snapshot.matching(search.getText().toString());
            adapter.setNotifyOnChange(false);
            adapter.clear();
            adapter.addAll(matches);
            adapter.notifyDataSetChanged();
            list.clearChoices();
            int selected = matches.indexOf(snapshot.find(packageFor(key)));
            if (selected >= 0) list.setItemChecked(selected, true);
        };
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { filter.run(); }
            public void afterTextChanged(Editable e) {}
        });
        filter.run();
        final AlertDialog shown = new AlertDialog.Builder(screen)
                .setTitle(R.string.choose_launchable_app).setView(box)
                .setNegativeButton(R.string.cancel, null).create();
        list.setOnItemClickListener((parent, row, index, id) -> {
            AppCatalog.Entry selected = adapter.getItem(index);
            if (active && snapshot == catalog && visible(key) && selected != null) {
                Runnable assigned = onAssigned;
                SharedPreferences.Editor edit = prefs.edit().putString(AppConfig.appPackageKey(key), selected.pkg);
                if (key.equals(draftKey)) edit.putString(key, AppConfig.OPEN_APP);
                edit.apply();
                clearDraft();
                if (assigned != null) assigned.run(); else refresh(key);
            }
            shown.dismiss();
        });
        dialog = shown;
        shown.setOnDismissListener(d -> { if (dialog == shown) { dialog = null; clearDraft(); } });
        shown.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        shown.show();
    }
}

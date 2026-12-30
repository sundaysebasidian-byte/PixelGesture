package com.pixelgesture.update;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Date;

import com.pixelgesture.R;

import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class UpdateUi {
    private static final String KEY_AUTO = "auto_check";
    private static final String KEY_DATE = "last_checked";
    private static final String KEY_ATTEMPT = "last_auto_attempt";
    private static final UpdateWork WORK = new UpdateWork();
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();

    private final Activity activity;
    private final SharedPreferences settings;
    private final Button check;
    private final Button recheck;
    private final TextView status;
    private boolean foreground;
    private final UpdatePermissionRequest permission = new UpdatePermissionRequest();
    private static final int ALLOW_INSTALL = 3917;
    private static final String KEY_VERSION = "discovered_version";
    private static final String KEY_CODE = "discovered_code";
    private static final String KEY_SIZE = "discovered_size";
    private static final String KEY_DIGEST = "discovered_digest";
    private final SharedPreferences.OnSharedPreferenceChangeListener onReleaseChanged = (p, key) -> {
        if (KEY_VERSION.equals(key) || KEY_CODE.equals(key) || KEY_SIZE.equals(key) || KEY_DIGEST.equals(key)
                || KEY_DATE.equals(key)) renderLabel();
    };

    private UpdateUi(Activity activity, LinearLayout page) {
        this.activity = activity;
        settings = activity.getSharedPreferences("release_updates", Activity.MODE_PRIVATE);
        Switch auto = new Switch(activity);
        auto.setText(R.string.updates_auto);
        auto.setChecked(settings.getBoolean(KEY_AUTO, false));
        auto.setOnCheckedChangeListener((view, enabled) -> {
            settings.edit().putBoolean(KEY_AUTO, enabled).apply();
            if (enabled) maybeCheck();
        });
        page.addView(auto);
        status = new TextView(activity);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(status);

        check = new Button(activity);
        check.setOnClickListener(view -> {
            UpdateRelease discovered = discoveredRelease();
            if (discovered == null) startCheck(true);
            else if (UpdateClient.cachedApk(activity, discovered).isFile()) promptInstall(discovered);
            else promptDownload(discovered);
        });
        check.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {
                settings.registerOnSharedPreferenceChangeListener(onReleaseChanged);
                WORK.addListener(workChanged);
                renderLabel();
                renderBusy();
                showReturnedPermission();
                maybeCheck();
            }
            @Override public void onViewDetachedFromWindow(View view) {
                settings.unregisterOnSharedPreferenceChangeListener(onReleaseChanged);
                WORK.removeListener(workChanged);
            }
        });
        recheck = new Button(activity);
        recheck.setText(R.string.updates_check);
        recheck.setOnClickListener(view -> startCheck(true));
        page.addView(check);
        page.addView(recheck);
        renderLabel();
        renderBusy();
    }

    public static UpdateUi addTo(Activity activity, LinearLayout page) {
        return new UpdateUi(activity, page);
    }

    public void onResume() {
        foreground = true;
        renderLabel();
        renderBusy();
        showReturnedPermission();
        maybeCheck();
    }

    public void onPause() { foreground = false; }

    public void onActivityResult(int requestCode) {
        if (requestCode != ALLOW_INSTALL) return;
        permission.result(activity.getPackageManager().canRequestPackageInstalls());
        showReturnedPermission(); // onResume also handles delivery before the Activity becomes active.
    }

    private void showReturnedPermission() {
        if (!active()) return;
        UpdateRelease expected = permission.take(true, discoveredRelease());
        if (expected != null && UpdateClient.cachedApk(activity, expected).isFile()) promptInstall(expected);
    }

    private boolean active() {
        return foreground && !activity.isFinishing() && !activity.isDestroyed() && check.isAttachedToWindow();
    }

    private void maybeCheck() {
        long now = System.currentTimeMillis();
        long last = settings.getLong(KEY_DATE, 0);
        if (UpdateWork.autoEligible(active(), settings.getBoolean(KEY_AUTO, false),
                now, last, settings.getLong(KEY_ATTEMPT, 0))) startCheck(false);
    }

    private long installedVersion() throws PackageManager.NameNotFoundException {
        return activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).getLongVersionCode();
    }

    private final Runnable workChanged = this::renderBusy;

    private void renderBusy() {
        check.setEnabled(!WORK.busy());
        recheck.setEnabled(!WORK.busy());
        renderStatus();
    }

    private void startCheck(boolean explicit) {
        if (!active()) return;
        long ticket = WORK.begin(UpdateWork.Operation.CHECK);
        if (ticket == 0) return;
        if (!explicit) settings.edit().putLong(KEY_ATTEMPT, System.currentTimeMillis()).apply();
        NETWORK.execute(() -> {
            try {
                UpdateRelease release = UpdateClient.check(activity.getApplicationContext());
                boolean newer = release.newerThan(installedVersion());
                activity.runOnUiThread(() -> {
                    if (!WORK.finish(ticket)) return;
                    if (!explicit && !settings.getBoolean(KEY_AUTO, false)) return;
                    rememberRelease(newer ? release : null);
                    if (explicit && active()) {
                        if (newer) promptDownload(release);
                        else message(R.string.updates_current);
                    }
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    if (!WORK.finish(ticket)) return;
                    if (explicit && active()) message(R.string.updates_check_failed);
                });
            }
        });
    }

    private void rememberRelease(UpdateRelease release) {
        SharedPreferences.Editor edit = settings.edit().putLong(KEY_DATE, System.currentTimeMillis());
        if (release == null) {
            edit.remove(KEY_VERSION).remove(KEY_CODE).remove(KEY_SIZE).remove(KEY_DIGEST).apply();
        } else {
            edit.putString(KEY_VERSION, release.version)
                    .putLong(KEY_CODE, release.versionCode)
                    .putLong(KEY_SIZE, release.size)
                    .putString(KEY_DIGEST, release.sha256).apply();
        }
        renderLabel();
    }

    private UpdateRelease discoveredRelease() {
        if (!settings.contains(KEY_VERSION)) return null;
        try {
            Properties p = new Properties();
            p.setProperty("schema", "1");
            p.setProperty("package", activity.getPackageName());
            p.setProperty("version", settings.getString(KEY_VERSION, ""));
            p.setProperty("versionCode", Long.toString(settings.getLong(KEY_CODE, 0)));
            p.setProperty("size", Long.toString(settings.getLong(KEY_SIZE, 0)));
            p.setProperty("sha256", settings.getString(KEY_DIGEST, ""));
            UpdateRelease release = UpdateRelease.parse(p, activity.getPackageName());
            return release.newerThan(installedVersion()) ? release : null;
        } catch (IllegalArgumentException | PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private boolean isCurrent(UpdateRelease release) {
        return release != null && release.sameIdentity(discoveredRelease());
    }

    private void renderStatus() {
        switch (WORK.operation()) {
            case CHECK: status.setText(R.string.updates_status_checking); return;
            case DOWNLOAD: status.setText(R.string.updates_status_downloading); return;
            case VERIFY: status.setText(R.string.updates_status_verifying); return;
            default: break;
        }
        long last = settings.getLong(KEY_DATE, 0);
        String installed = activity.getString(R.string.pg_version_name);
        if (last <= 0 || last > System.currentTimeMillis()) {
            status.setText(activity.getString(R.string.updates_status_initial, installed));
        } else {
            DateFormat format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT,
                    activity.getResources().getConfiguration().getLocales().get(0));
            status.setText(activity.getString(R.string.updates_status_checked, installed, format.format(new Date(last))));
        }
    }

    private void renderLabel() {
        UpdateRelease available = discoveredRelease();
        check.setText(available == null ? activity.getString(R.string.updates_check)
                : activity.getString(R.string.updates_available_version, available.version));
        recheck.setVisibility(available != null ? View.VISIBLE : View.GONE);
        renderStatus();
    }

    private void promptDownload(UpdateRelease release) {
        if (!active() || !isCurrent(release)) return;
        new AlertDialog.Builder(activity).setTitle(R.string.updates_available)
                .setMessage(activity.getString(R.string.updates_download_detail, release.version))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.updates_download, (dialog, choice) -> download(release))
                .show();
    }

    private void download(UpdateRelease release) {
        if (!active()) return;
        if (!isCurrent(release)) { message(R.string.updates_release_changed); return; }
        long ticket = WORK.begin(UpdateWork.Operation.DOWNLOAD);
        if (ticket == 0) return;
        NETWORK.execute(() -> {
            try {
                UpdateClient.download(activity.getApplicationContext(), release, installedVersion());
                activity.runOnUiThread(() -> {
                    if (!WORK.finish(ticket)) return;
                    if (active()) promptInstall(release);
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    if (!WORK.finish(ticket)) return;
                    if (active()) message(R.string.updates_verify_failed);
                });
            }
        });
    }

    private void promptInstall(UpdateRelease release) {
        if (!active() || !isCurrent(release)) return;
        new AlertDialog.Builder(activity).setTitle(R.string.updates_ready)
                .setMessage(activity.getString(R.string.updates_ready_detail, release.version))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.updates_install, (dialog, choice) -> install(release))
                .show();
    }

    private void install(UpdateRelease release) {
        if (!active() || WORK.busy()) return;
        if (!isCurrent(release)) { message(R.string.updates_release_changed); return; }
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(activity).setTitle(R.string.updates_permission)
                    .setMessage(R.string.updates_permission_detail)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.updates_open_settings, (d, w) -> {
                        if (!active() || !isCurrent(release)) return;
                        permission.begin(release);
                        try {
                            activity.startActivityForResult(
                                    new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                            Uri.parse("package:" + activity.getPackageName())),
                                    ALLOW_INSTALL);
                        } catch (ActivityNotFoundException | SecurityException e) {
                            permission.cancel();
                            message(R.string.updates_install_failed);
                        }
                    }).show();
            return;
        }
        long ticket = WORK.begin(UpdateWork.Operation.VERIFY);
        if (ticket == 0) return;
        NETWORK.execute(() -> {
            try {
                UpdateClient.verifyCachedApk(activity.getApplicationContext(), release);
                activity.runOnUiThread(() -> {
                    if (!WORK.finish(ticket)) return;
                    if (active() && isCurrent(release)) launchInstaller(release);
                });
            } catch (Exception e) {
                final boolean cleared = !UpdateClient.cachedApk(activity, release).exists()
                        || UpdateClient.cachedApk(activity, release).delete();
                activity.runOnUiThread(() -> {
                    if (!WORK.finish(ticket)) return;
                    if (active()) {
                        if (!cleared) message(R.string.updates_verify_failed);
                        else promptDownload(release);
                    }
                });
            }
        });
    }

    private void launchInstaller(UpdateRelease release) {
        // Android repeats cryptographic verification and retains its confirmation.
        try {
            Uri uri = Uri.parse("content://" + activity.getPackageName() + ".updates/" + release.fileName());
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            message(R.string.updates_install_failed);
        }
    }

    private void message(int text) {
        new AlertDialog.Builder(activity).setMessage(text)
                .setPositiveButton(android.R.string.ok, null).show();
    }
}

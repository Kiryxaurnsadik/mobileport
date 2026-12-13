package net.kdt.pojavlaunch.atlantworld;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import net.kdt.pojavlaunch.BuildConfig;
import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.utils.DownloadUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;

/**
 * Updates the app from the GitHub releases of the port repository. CI publishes every build of
 * main as release "build-N" with the APK attached; this build knows its own N (BuildConfig.AW_BUILD).
 * All builds are signed with the same key, so the new APK installs over the old one and keeps data.
 */
public final class UpdateChecker {
    public static final String REPO = "Kiryxaurnsadik/mobileport";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static boolean sCheckedThisSession;

    private UpdateChecker() {}

    public static int currentBuild() {
        return BuildConfig.AW_BUILD;
    }

    /** "1.0.0 (49)", as shown to players. */
    public static String currentVersion() {
        return BuildConfig.VERSION_NAME;
    }

    private static String releaseVersion(String name, int build) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+\\.\\d+\\.\\d+)").matcher(name);
        return (m.find() ? m.group(1) : "?") + " (" + build + ")";
    }

    /** Quiet check once per app start: shows a dialog only when a newer build exists. */
    public static void checkOnStart(Activity activity) {
        if (sCheckedThisSession || currentBuild() <= 0) return; // local builds have no number
        sCheckedThisSession = true;
        check(activity, false);
    }

    /** Check from the menu: also says "you have the latest version" or that the check failed. */
    public static void checkManually(Activity activity) {
        Toast.makeText(activity, R.string.aw_update_checking, Toast.LENGTH_SHORT).show();
        check(activity, true);
    }

    private static void check(Activity activity, boolean manual) {
        PojavApplication.sExecutorService.execute(() -> {
            try {
                JSONObject release = new JSONObject(DownloadUtils.downloadString(LATEST));
                int latest = parseBuild(release.optString("tag_name"));
                String apkUrl = null;
                long apkSize = 0;
                JSONArray assets = release.optJSONArray("assets");
                for (int i = 0; assets != null && i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    if (a.optString("name").endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url");
                        apkSize = a.optLong("size");
                        break;
                    }
                }
                final String url = apkUrl;
                final long size = apkSize;
                String notes = release.optString("body").trim();
                String latestVersion = releaseVersion(release.optString("name"), latest);
                Tools.runOnUiThread(() -> {
                    if (activity.isFinishing()) return;
                    if (latest > currentBuild() && url != null) {
                        offer(activity, latestVersion, notes, url, size);
                    } else if (manual) {
                        Toast.makeText(activity, activity.getString(R.string.aw_update_latest, currentVersion()),
                                Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception e) {
                if (manual) Tools.runOnUiThread(() ->
                        Toast.makeText(activity, R.string.aw_appupdate_failed, Toast.LENGTH_LONG).show());
            }
        });
    }

    private static int parseBuild(String tag) {
        String digits = tag.replaceAll("\\D+", "");
        try {
            return digits.isEmpty() ? 0 : Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void offer(Activity activity, String latest, String notes, String url, long size) {
        String message = activity.getString(R.string.aw_update_message, currentVersion(), latest,
                size / 1048576f);
        if (!notes.isEmpty()) message += "\n\n" + notes;
        if (AwImages.isDataSaver(activity)) {
            message += "\n\n" + activity.getString(R.string.aw_update_mobile_note, size / 1048576f);
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.aw_update_title)
                .setMessage(message)
                .setPositiveButton(R.string.aw_update_download, (d, w) -> download(activity, url))
                .setNegativeButton(R.string.aw_update_later, null)
                .show();
    }

    private static void download(Activity activity, String url) {
        int pad = (int) (20 * activity.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        TextView label = new TextView(activity);
        label.setText(activity.getString(R.string.aw_addon_installing, 0));
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        box.addView(label);
        box.addView(bar);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.aw_update_title)
                .setView(box)
                .setCancelable(false)
                .show();

        File dir = Build.VERSION.SDK_INT >= 24 ? new File(activity.getCacheDir(), "update")
                : new File(activity.getExternalCacheDir(), "update");
        File apk = new File(dir, "AtlantWorld-Mobile.apk");
        PojavApplication.sExecutorService.execute(() -> {
            try {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                //noinspection ResultOfMethodCallIgnored
                apk.delete();
                final int[] last = {-1};
                DownloadUtils.downloadFileMonitored(url, apk, new byte[65536], (curr, max) -> {
                    int pct = max > 0 ? (int) (curr * 100L / max) : 0;
                    if (pct == last[0]) return;
                    last[0] = pct;
                    Tools.runOnUiThread(() -> {
                        bar.setProgress(pct);
                        label.setText(activity.getString(R.string.aw_addon_installing, pct));
                    });
                });
                Tools.runOnUiThread(() -> {
                    dialog.dismiss();
                    install(activity, apk);
                });
            } catch (Exception e) {
                Tools.runOnUiThread(() -> {
                    dialog.dismiss();
                    Toast.makeText(activity, R.string.aw_appupdate_failed, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private static void install(Activity activity, File apk) {
        if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(activity, R.string.aw_update_allow, Toast.LENGTH_LONG).show();
            try {
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName())));
            } catch (ActivityNotFoundException ignored) {
                // Some devices have no such screen; the installer will ask itself.
            }
            return; // the user presses "Скачать" again after allowing; the file is re-downloaded quickly
        }
        Uri uri = Build.VERSION.SDK_INT >= 24
                ? FileProvider.getUriForFile(activity, activity.getPackageName() + ".awupdate", apk)
                : Uri.fromFile(apk);
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.aw_appupdate_failed, Toast.LENGTH_LONG).show();
        }
    }
}

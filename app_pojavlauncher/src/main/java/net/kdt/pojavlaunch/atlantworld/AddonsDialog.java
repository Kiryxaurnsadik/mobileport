package net.kdt.pojavlaunch.atlantworld;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.utils.DownloadUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Optional mods from launcher.atlantworld.com/api/addons, like the "Дополнения" window on PC:
 * mod icon, description, tags, and a button that shows the live state (install, download
 * progress, installed).
 */
public class AddonsDialog {
    /** Icons stay in memory while the launcher runs, so reopening the list is instant. */
    private static final Map<String, Bitmap> ICONS = new ConcurrentHashMap<>();

    private final Activity mActivity;
    private final List<JSONObject> mAddons = new ArrayList<>();
    private final Adapter mAdapter = new Adapter();
    /** slug -> download percent (0..100), or -1 while removing. */
    private final Map<String, Integer> mBusy = new HashMap<>();

    public AddonsDialog(Activity activity) {
        mActivity = activity;
    }

    public void show() {
        RecyclerView list = new RecyclerView(mActivity);
        int pad = (int) (12 * mActivity.getResources().getDisplayMetrics().density);
        list.setPadding(pad, pad, pad, 0);
        list.setLayoutManager(new LinearLayoutManager(mActivity));
        list.setAdapter(mAdapter);
        list.setItemAnimator(null); // no flicker on every progress update
        new AlertDialog.Builder(mActivity)
                .setTitle(R.string.aw_addons)
                .setMessage(R.string.aw_addons_subtitle)
                .setView(list)
                .setPositiveButton(android.R.string.ok, null)
                .show();
        PojavApplication.sExecutorService.execute(() -> {
            try {
                JSONArray addons = new JSONObject(DownloadUtils.downloadString(AtlantWorldInstaller.API + "/api/addons"))
                        .getJSONArray("addons");
                List<JSONObject> items = new ArrayList<>();
                for (int i = 0; i < addons.length(); i++) items.add(addons.getJSONObject(i));
                Tools.runOnUiThread(() -> mAdapter.set(items));
                for (JSONObject addon : items) loadIcon(addon.optString("iconUrl"));
            } catch (IOException | JSONException e) {
                Tools.runOnUiThread(() -> Toast.makeText(mActivity, R.string.aw_addons_error, Toast.LENGTH_LONG).show());
            }
        });
    }

    private void loadIcon(String url) {
        if (url.isEmpty() || ICONS.containsKey(url)) return;
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            Bitmap bitmap;
            try (InputStream in = conn.getInputStream()) {
                bitmap = BitmapFactory.decodeStream(in);
            } finally {
                conn.disconnect();
            }
            if (bitmap == null) return;
            ICONS.put(url, bitmap);
            Tools.runOnUiThread(() -> {
                for (int i = 0; i < mAddons.size(); i++) {
                    if (url.equals(mAddons.get(i).optString("iconUrl"))) mAdapter.notifyItemChanged(i);
                }
            });
        } catch (IOException | RuntimeException ignored) {
            // The list works without icons.
        }
    }

    private static File modsDir() {
        return new File(AtlantWorldInstaller.getInstanceDir(), "mods");
    }

    private static boolean isInstalled(JSONObject addon) {
        JSONArray files = addon.optJSONArray("files");
        if (files == null || files.length() == 0) return false;
        for (int i = 0; i < files.length(); i++) {
            String name = files.optJSONObject(i).optString("fileName");
            if (!new File(modsDir(), new File(name).getName()).isFile()) return false;
        }
        return true;
    }

    private static long totalSize(JSONObject addon) {
        JSONArray files = addon.optJSONArray("files");
        long size = 0;
        for (int i = 0; files != null && i < files.length(); i++) size += files.optJSONObject(i).optLong("size");
        return size;
    }

    private void refresh(String slug) {
        for (int i = 0; i < mAddons.size(); i++) {
            if (slug.equals(mAddons.get(i).optString("slug"))) mAdapter.notifyItemChanged(i);
        }
    }

    private void onButton(JSONObject addon) {
        String slug = addon.optString("slug");
        if (mBusy.containsKey(slug)) return;
        if (isInstalled(addon)) {
            new AlertDialog.Builder(mActivity)
                    .setTitle(mActivity.getString(R.string.aw_addon_remove_title, addon.optString("name")))
                    .setPositiveButton(R.string.aw_addon_remove, (d, w) -> run(addon, true))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        } else {
            run(addon, false);
        }
    }

    private void run(JSONObject addon, boolean remove) {
        String slug = addon.optString("slug");
        String name = addon.optString("name");
        mBusy.put(slug, remove ? -1 : 0);
        refresh(slug);
        final long total = Math.max(1, totalSize(addon));
        PojavApplication.sExecutorService.execute(() -> {
            String message;
            try {
                JSONArray files = addon.getJSONArray("files");
                //noinspection ResultOfMethodCallIgnored
                modsDir().mkdirs();
                long doneBefore = 0;
                for (int i = 0; i < files.length(); i++) {
                    JSONObject f = files.getJSONObject(i);
                    String fileName = new File(f.getString("fileName")).getName();
                    File target = new File(modsDir(), fileName);
                    if (remove) {
                        //noinspection ResultOfMethodCallIgnored
                        target.delete();
                        continue;
                    }
                    File part = new File(modsDir(), fileName + ".part");
                    final long base = doneBefore;
                    DownloadUtils.downloadFileMonitored(AtlantWorldInstaller.API + "/api/addons/download/"
                                    + URLEncoder.encode(fileName, "UTF-8").replace("+", "%20"), part, new byte[65536],
                            (curr, max) -> {
                                int pct = (int) Math.min(99, (base + curr) * 100L / total);
                                Tools.runOnUiThread(() -> {
                                    Integer old = mBusy.get(slug);
                                    if (old != null && old != pct) {
                                        mBusy.put(slug, pct);
                                        refresh(slug);
                                    }
                                });
                            });
                    String sha = f.optString("sha256");
                    if (!sha.isEmpty() && !sha.equalsIgnoreCase(AtlantWorldInstaller.sha256(part))) {
                        //noinspection ResultOfMethodCallIgnored
                        part.delete();
                        throw new IOException("Checksum mismatch for " + fileName);
                    }
                    //noinspection ResultOfMethodCallIgnored
                    target.delete();
                    if (!part.renameTo(target)) throw new IOException("Could not save " + fileName);
                    doneBefore += f.optLong("size");
                }
                message = mActivity.getString(remove ? R.string.aw_addon_removed : R.string.aw_addon_installed, name);
            } catch (IOException | JSONException e) {
                message = e.getMessage();
            }
            final String toast = message;
            Tools.runOnUiThread(() -> {
                mBusy.remove(slug);
                refresh(slug);
                Toast.makeText(mActivity, toast, Toast.LENGTH_SHORT).show();
            });
        });
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        @SuppressWarnings("NotifyDataSetChanged")
        void set(List<JSONObject> items) {
            mAddons.clear();
            mAddons.addAll(items);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_aw_addon, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            JSONObject addon = mAddons.get(position);
            h.name.setText(addon.optString("name") + "  · " + addon.optString("author"));
            h.desc.setText(addon.optString("description"));
            JSONArray tags = addon.optJSONArray("tags");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; tags != null && i < tags.length(); i++) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(tags.optString(i));
            }
            long size = totalSize(addon);
            if (size > 0) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(String.format(Locale.ROOT, mActivity.getString(R.string.aw_addon_size), size / 1048576f));
            }
            h.tags.setText(sb);
            h.tags.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);

            Bitmap icon = ICONS.get(addon.optString("iconUrl"));
            if (icon != null) h.icon.setImageBitmap(icon);
            else h.icon.setImageResource(R.drawable.aw_logo);

            Integer busy = mBusy.get(addon.optString("slug"));
            boolean installed = isInstalled(addon);
            if (busy != null) {
                h.toggle.setEnabled(false);
                h.toggle.setText(busy < 0 ? mActivity.getString(R.string.aw_addon_removing)
                        : mActivity.getString(R.string.aw_addon_installing, busy));
                h.progress.setVisibility(busy < 0 ? View.GONE : View.VISIBLE);
                h.progress.setProgress(Math.max(0, busy));
            } else {
                h.toggle.setEnabled(true);
                h.progress.setVisibility(View.GONE);
                h.toggle.setText(installed ? R.string.aw_addon_is_installed : R.string.aw_addon_install);
                h.toggle.setTextColor(installed ? 0xFF4ADE80 : mActivity.getResources().getColor(R.color.aw_orange));
            }
            h.toggle.setOnClickListener(v -> onButton(addon));
        }

        @Override
        public int getItemCount() {
            return mAddons.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            final TextView name, desc, tags;
            final Button toggle;
            final ImageView icon;
            final ProgressBar progress;
            Holder(View v) {
                super(v);
                name = v.findViewById(R.id.aw_addon_name);
                desc = v.findViewById(R.id.aw_addon_desc);
                tags = v.findViewById(R.id.aw_addon_tags);
                toggle = v.findViewById(R.id.aw_addon_toggle);
                icon = v.findViewById(R.id.aw_addon_icon);
                progress = v.findViewById(R.id.aw_addon_progress);
            }
        }
    }
}

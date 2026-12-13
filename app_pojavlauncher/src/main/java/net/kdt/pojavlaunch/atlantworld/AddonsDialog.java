package net.kdt.pojavlaunch.atlantworld;

import android.app.Activity;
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
import androidx.recyclerview.widget.GridLayoutManager;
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
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Optional mods from launcher.atlantworld.com/api/addons, like the "Дополнения" window on PC:
 * mod icon, description, tags, and a button that shows the live state (install, download
 * progress, installed).
 */
public class AddonsDialog {
    private final Activity mActivity;
    private final List<JSONObject> mAddons = new ArrayList<>();
    private final Adapter mAdapter = new Adapter();
    /** slug -> download percent (0..100), or -1 while removing. */
    private final Map<String, Integer> mBusy = new HashMap<>();
    private View mRoot;
    private TextView mCounter;

    public AddonsDialog(Activity activity) {
        mActivity = activity;
    }

    public void show() {
        mRoot = LayoutInflater.from(mActivity).inflate(R.layout.dialog_aw_addons, null, false);
        RecyclerView list = mRoot.findViewById(R.id.aw_addons_list);
        mCounter = mRoot.findViewById(R.id.aw_addons_counter);
        // Two cards per row on wide screens, like the grid on PC.
        float widthDp = mActivity.getResources().getDisplayMetrics().widthPixels
                / mActivity.getResources().getDisplayMetrics().density;
        list.setLayoutManager(new GridLayoutManager(mActivity, widthDp >= 600 ? 2 : 1));
        list.setAdapter(mAdapter);
        list.setItemAnimator(null); // no flicker on every progress update
        mRoot.findViewById(R.id.aw_addons_retry).setOnClickListener(v -> load());
        AwDialog.show(mActivity, mRoot, 860);
        load();
    }

    private void setState(boolean loading, @androidx.annotation.Nullable String text, boolean retry) {
        View state = mRoot.findViewById(R.id.aw_addons_state);
        state.setVisibility(loading || text != null ? View.VISIBLE : View.GONE);
        mRoot.findViewById(R.id.aw_addons_spinner).setVisibility(loading ? View.VISIBLE : View.GONE);
        TextView label = mRoot.findViewById(R.id.aw_addons_state_text);
        label.setText(loading ? mActivity.getString(R.string.aw_addons_loading) : text);
        mRoot.findViewById(R.id.aw_addons_retry).setVisibility(retry ? View.VISIBLE : View.GONE);
    }

    private void load() {
        setState(true, null, false);
        PojavApplication.sExecutorService.execute(() -> {
            try {
                JSONArray addons = new JSONObject(DownloadUtils.downloadString(AtlantWorldInstaller.API + "/api/addons"))
                        .getJSONArray("addons");
                List<JSONObject> items = new ArrayList<>();
                for (int i = 0; i < addons.length(); i++) items.add(addons.getJSONObject(i));
                Tools.runOnUiThread(() -> {
                    mAdapter.set(items);
                    setState(false, items.isEmpty() ? mActivity.getString(R.string.aw_addons_empty) : null, false);
                    updateCounter();
                });
            } catch (IOException | JSONException e) {
                Tools.runOnUiThread(() -> {
                    if (mAddons.isEmpty()) setState(false, mActivity.getString(R.string.aw_addons_offline), true);
                });
            }
        });
    }

    private void updateCounter() {
        if (mAddons.isEmpty()) {
            mCounter.setVisibility(View.GONE);
            return;
        }
        int installed = 0;
        for (JSONObject a : mAddons) if (isInstalled(a)) installed++;
        mCounter.setVisibility(View.VISIBLE);
        mCounter.setText(mActivity.getString(R.string.aw_addons_counter, installed, mAddons.size()));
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
        } else if (AwImages.isDataSaver(mActivity) && totalSize(addon) > 5L * 1048576) {
            new AlertDialog.Builder(mActivity)
                    .setMessage(String.format(Locale.ROOT, mActivity.getString(R.string.aw_addon_size_mobile),
                            addon.optString("name"), totalSize(addon) / 1048576f))
                    .setPositiveButton(R.string.aw_download, (d, w) -> run(addon, false))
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
                updateCounter();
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
            h.name.setText(addon.optString("name"));
            String author = addon.optString("author");
            h.author.setText(author.isEmpty() ? "" : mActivity.getString(R.string.aw_addon_by, author));
            h.desc.setText(addon.optString("description"));

            float dp = mActivity.getResources().getDisplayMetrics().density;
            h.chips.removeAllViews();
            JSONArray tags = addon.optJSONArray("tags");
            for (int i = 0; tags != null && i < tags.length(); i++) {
                String tag = tags.optString(i);
                boolean hot = tag.toLowerCase(Locale.ROOT).startsWith("рекоменд");
                h.chips.addView(chip(tag, hot ? 0xFFF97316 : 0xFF2A2A2E, dp));
            }
            long size = totalSize(addon);
            if (size > 0) h.chips.addView(chip(String.format(Locale.ROOT,
                    mActivity.getString(R.string.aw_addon_size), size / 1048576f), 0xFF2A2A2E, dp));
            h.chips.setVisibility(h.chips.getChildCount() == 0 ? View.GONE : View.VISIBLE);

            String modrinth = addon.optString("modrinthUrl");
            h.modrinth.setVisibility(modrinth.startsWith("https://") ? View.VISIBLE : View.INVISIBLE);
            h.modrinth.setOnClickListener(v -> Tools.openURL(mActivity, modrinth));

            String iconUrl = addon.optString("iconUrl");
            if (iconUrl.startsWith("https://")) {
                AwImages.load(h.icon, iconUrl, 96, true, b -> {
                    if (b == null) h.icon.setImageResource(R.drawable.aw_logo);
                });
            } else {
                h.icon.setTag(null);
                h.icon.setImageResource(R.drawable.aw_logo);
            }

            Integer busy = mBusy.get(addon.optString("slug"));
            boolean installed = isInstalled(addon);
            if (busy != null) {
                h.toggle.setEnabled(false);
                h.toggle.setBackgroundResource(R.drawable.aw_play);
                h.toggle.setTextColor(0xFFFFFFFF);
                h.toggle.setText(busy < 0 ? mActivity.getString(R.string.aw_addon_removing)
                        : mActivity.getString(R.string.aw_addon_installing, busy));
                h.progress.setVisibility(busy < 0 ? View.GONE : View.VISIBLE);
                h.progress.setProgress(Math.max(0, busy));
            } else {
                h.toggle.setEnabled(true);
                h.progress.setVisibility(View.GONE);
                h.toggle.setText(installed ? R.string.aw_addon_is_installed : R.string.aw_addon_install);
                h.toggle.setBackgroundResource(installed ? R.drawable.aw_outline_green : R.drawable.aw_play);
                h.toggle.setTextColor(installed ? 0xFF4ADE80 : 0xFFFFFFFF);
            }
            h.toggle.setOnClickListener(v -> onButton(addon));
        }

        private TextView chip(String text, int color, float dp) {
            TextView chip = new TextView(mActivity);
            chip.setText(text);
            chip.setTextColor(0xFFFFFFFF);
            chip.setTextSize(10);
            chip.setMaxLines(1);
            chip.setPadding((int) (6 * dp), (int) (1 * dp), (int) (6 * dp), (int) (1 * dp));
            chip.setBackgroundResource(R.drawable.aw_tag);
            androidx.core.view.ViewCompat.setBackgroundTintList(chip, android.content.res.ColorStateList.valueOf(color));
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd((int) (4 * dp));
            chip.setLayoutParams(lp);
            return chip;
        }

        @Override
        public int getItemCount() {
            return mAddons.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            final TextView name, author, desc, modrinth;
            final android.widget.LinearLayout chips;
            final Button toggle;
            final ImageView icon;
            final ProgressBar progress;
            Holder(View v) {
                super(v);
                name = v.findViewById(R.id.aw_addon_name);
                desc = v.findViewById(R.id.aw_addon_desc);
                author = v.findViewById(R.id.aw_addon_author);
                modrinth = v.findViewById(R.id.aw_addon_modrinth);
                chips = v.findViewById(R.id.aw_addon_chips);
                toggle = v.findViewById(R.id.aw_addon_toggle);
                icon = v.findViewById(R.id.aw_addon_icon);
                progress = v.findViewById(R.id.aw_addon_progress);
            }
        }
    }
}

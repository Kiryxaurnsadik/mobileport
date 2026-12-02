package net.kdt.pojavlaunch.atlantworld;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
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
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/** Optional mods from launcher.atlantworld.com/api/addons, like the "Дополнения" window on PC. */
public class AddonsDialog {
    private final Activity mActivity;
    private final List<JSONObject> mAddons = new ArrayList<>();
    private final Adapter mAdapter = new Adapter();

    public AddonsDialog(Activity activity) {
        mActivity = activity;
    }

    public void show() {
        RecyclerView list = new RecyclerView(mActivity);
        int pad = (int) (12 * mActivity.getResources().getDisplayMetrics().density);
        list.setPadding(pad, pad, pad, 0);
        list.setLayoutManager(new LinearLayoutManager(mActivity));
        list.setAdapter(mAdapter);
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
            } catch (IOException | JSONException e) {
                Tools.runOnUiThread(() -> Toast.makeText(mActivity, R.string.aw_addons_error, Toast.LENGTH_LONG).show());
            }
        });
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

    private void toggle(JSONObject addon, int position) {
        String name = addon.optString("name");
        boolean installed = isInstalled(addon);
        PojavApplication.sExecutorService.execute(() -> {
            String message;
            try {
                JSONArray files = addon.getJSONArray("files");
                for (int i = 0; i < files.length(); i++) {
                    JSONObject f = files.getJSONObject(i);
                    String fileName = new File(f.getString("fileName")).getName();
                    File target = new File(modsDir(), fileName);
                    if (installed) {
                        //noinspection ResultOfMethodCallIgnored
                        target.delete();
                        continue;
                    }
                    DownloadUtils.downloadFile(AtlantWorldInstaller.API + "/api/addons/download/"
                            + URLEncoder.encode(fileName, "UTF-8").replace("+", "%20"), target);
                    String sha = f.optString("sha256");
                    if (!sha.isEmpty() && !sha.equalsIgnoreCase(AtlantWorldInstaller.sha256(target))) {
                        //noinspection ResultOfMethodCallIgnored
                        target.delete();
                        throw new IOException("Checksum mismatch for " + fileName);
                    }
                }
                message = mActivity.getString(installed ? R.string.aw_addon_removed : R.string.aw_addon_installed, name);
            } catch (IOException | JSONException e) {
                message = e.getMessage();
            }
            final String toast = message;
            Tools.runOnUiThread(() -> {
                Toast.makeText(mActivity, toast, Toast.LENGTH_SHORT).show();
                mAdapter.notifyItemChanged(position);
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
            h.tags.setText(sb);
            h.tags.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
            h.toggle.setText(isInstalled(addon) ? "✓" : "+");
            h.toggle.setOnClickListener(v -> toggle(addon, h.getBindingAdapterPosition()));
        }

        @Override
        public int getItemCount() {
            return mAddons.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            final TextView name, desc, tags;
            final Button toggle;
            Holder(View v) {
                super(v);
                name = v.findViewById(R.id.aw_addon_name);
                desc = v.findViewById(R.id.aw_addon_desc);
                tags = v.findViewById(R.id.aw_addon_tags);
                toggle = v.findViewById(R.id.aw_addon_toggle);
            }
        }
    }
}

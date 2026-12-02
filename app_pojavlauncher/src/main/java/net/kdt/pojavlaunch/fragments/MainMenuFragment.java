package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.hasNoOnlineProfileDialog;
import static net.kdt.pojavlaunch.Tools.hasOnlineProfile;
import static net.kdt.pojavlaunch.Tools.openPath;
import static net.kdt.pojavlaunch.Tools.shareLog;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kdt.mcgui.mcVersionSpinner;

import net.kdt.pojavlaunch.CustomControlsActivity;
import net.kdt.pojavlaunch.LauncherActivity;
import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.atlantworld.AddonsDialog;
import net.kdt.pojavlaunch.atlantworld.AtlantWorldApi;
import net.kdt.pojavlaunch.atlantworld.AtlantWorldInstaller;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Home screen styled after the AtlantWorld PC launcher. */
public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";
    private static final String URL_WIKI = "https://wiki.atlantworld.com";
    private static final String URL_DISCORD = "https://discord.gg/atlantworld";
    private static final String URL_TELEGRAM = "https://t.me/atlantworld";

    private mcVersionSpinner mVersionSpinner;
    private Button mPlayButton;
    private TextView mOnlineCount;
    private TextView mNewsStatus;
    private android.widget.EditText mNickEdit;
    private Button mAccountButton;
    private final Runnable mAccountRefresher = this::refreshAccountButton;
    private final NewsAdapter mNewsAdapter = new NewsAdapter();

    public MainMenuFragment(){
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);
        mPlayButton = view.findViewById(R.id.play_button);
        mOnlineCount = view.findViewById(R.id.aw_online_count);
        mNewsStatus = view.findViewById(R.id.aw_news_status);
        ImageButton editProfileButton = view.findViewById(R.id.edit_profile_button);

        view.findViewById(R.id.aw_wiki_btn).setOnClickListener(v -> Tools.openURL(requireActivity(), URL_WIKI));
        view.findViewById(R.id.aw_discord_btn).setOnClickListener(v -> Tools.openURL(requireActivity(), URL_DISCORD));
        view.findViewById(R.id.aw_telegram_btn).setOnClickListener(v -> Tools.openURL(requireActivity(), URL_TELEGRAM));
        view.findViewById(R.id.aw_problems_btn).setOnClickListener(v -> showSupportDialog());
        view.findViewById(R.id.aw_footer).setOnClickListener(v -> showSupportDialog());
        view.findViewById(R.id.aw_controls_btn).setOnClickListener(v -> startActivity(new Intent(requireContext(), CustomControlsActivity.class)));
        view.findViewById(R.id.aw_settings_btn).setOnClickListener(v -> {
            View settings = requireActivity().findViewById(R.id.setting_button);
            if (settings != null) settings.performClick();
        });
        view.findViewById(R.id.aw_addons_btn).setOnClickListener(v -> {
            if (!AtlantWorldInstaller.isInstalled()) {
                Toast.makeText(requireContext(), R.string.aw_install_first, Toast.LENGTH_LONG).show();
                return;
            }
            new AddonsDialog(requireActivity()).show();
        });
        view.findViewById(R.id.aw_mods_folder_btn).setOnClickListener(v -> {
            File mods = new File(getCurrentProfileDirectory(), "mods");
            //noinspection ResultOfMethodCallIgnored
            mods.mkdirs();
            openPath(v.getContext(), mods, false);
        });
        editProfileButton.setOnClickListener(v -> mVersionSpinner.openProfileEditor(requireActivity()));
        mPlayButton.setOnClickListener(v -> onPlay());

        mAccountButton = view.findViewById(R.id.aw_account_btn);
        mAccountButton.setOnClickListener(v -> showAccountPicker());
        mNickEdit = view.findViewById(R.id.aw_nick_edit);
        view.findViewById(R.id.aw_nick_apply).setOnClickListener(v -> applyNickname());
        view.findViewById(R.id.aw_microsoft_btn).setOnClickListener(v ->
                Tools.swapFragment(requireActivity(), MicrosoftLoginFragment.class, MicrosoftLoginFragment.TAG, null));
        mNickEdit.setOnEditorActionListener((tv, actionId, event) -> {
            applyNickname();
            return true;
        });

        RecyclerView news = view.findViewById(R.id.aw_news_list);
        news.setLayoutManager(new LinearLayoutManager(requireContext()));
        news.setAdapter(mNewsAdapter);
        loadNews();
        loadOnline();
        showUnofficialNoticeOnce();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshAccountButton();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (mAccountButton != null) mAccountButton.removeCallbacks(mAccountRefresher);
    }

    @Nullable
    private com.kdt.mcgui.mcAccountSpinner accountSpinner() {
        return requireActivity().findViewById(R.id.account_spinner);
    }

    /** The top bar is hidden on this screen, so the account lives on the home card. */
    private void refreshAccountButton() {
        if (mAccountButton == null || !isAdded()) return;
        com.kdt.mcgui.mcAccountSpinner spinner = accountSpinner();
        net.kdt.pojavlaunch.value.MinecraftAccount account = spinner == null ? null : spinner.getSelectedAccount();
        String label = account == null
                ? getString(R.string.aw_account_none)
                : getString(R.string.aw_account_current, account.username);
        if (!label.contentEquals(mAccountButton.getText())) mAccountButton.setText(label);
        // Logins finish in the background, refresh the label for a little while.
        mAccountButton.removeCallbacks(mAccountRefresher);
        mAccountButton.postDelayed(mAccountRefresher, 1500);
    }

    private void showAccountPicker() {
        com.kdt.mcgui.mcAccountSpinner spinner = accountSpinner();
        if (spinner == null) return;
        java.util.List<String> names = spinner.getAccountNames();
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.aw_account_pick)
                .setNegativeButton(android.R.string.cancel, null);
        if (names.isEmpty()) {
            builder.setMessage(R.string.aw_account_empty);
        } else {
            net.kdt.pojavlaunch.value.MinecraftAccount current = spinner.getSelectedAccount();
            int checked = current == null ? -1 : names.indexOf(current.username);
            builder.setSingleChoiceItems(names.toArray(new String[0]), checked, (d, which) -> {
                spinner.selectAccountByName(names.get(which));
                refreshAccountButton();
                d.dismiss();
            });
            if (current != null) {
                builder.setNeutralButton(R.string.aw_account_delete, (d, w) -> new AlertDialog.Builder(requireContext())
                        .setMessage(getString(R.string.aw_account_delete_confirm, current.username))
                        .setPositiveButton(android.R.string.ok, (d2, w2) -> {
                            spinner.removeCurrentAccount();
                            refreshAccountButton();
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show());
            }
        }
        builder.show();
    }

    private void showUnofficialNoticeOnce() {
        if (LauncherPreferences.DEFAULT_PREF.getBoolean("atlantworld_notice_shown", false)) return;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.aw_unofficial_badge)
                .setMessage(R.string.aw_support_text)
                .setCancelable(false)
                .setPositiveButton(android.R.string.ok, (d, w) ->
                        LauncherPreferences.DEFAULT_PREF.edit().putBoolean("atlantworld_notice_shown", true).apply())
                .show();
    }

    private void onPlay() {
        if (ProgressKeeper.getTaskCount() > 0) {
            Toast.makeText(requireContext(), R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return;
        }
        String current = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, null);
        boolean wantsAtlantWorld = current == null || AtlantWorldInstaller.PROFILE_KEY.equals(current)
                || !AtlantWorldInstaller.isInstalled();
        if (!wantsAtlantWorld) {
            ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
            return;
        }
        mPlayButton.setEnabled(false);
        // Simple Voice Chat needs the microphone, ask once while the files download.
        if (requireActivity() instanceof LauncherActivity
                && !LauncherPreferences.DEFAULT_PREF.getBoolean("atlantworld_mic_asked", false)) {
            LauncherActivity activity = (LauncherActivity) requireActivity();
            LauncherPreferences.DEFAULT_PREF.edit().putBoolean("atlantworld_mic_asked", true).apply();
            if (!activity.checkForMicrophonePermission()) activity.askForMicrophonePermission(null);
        }
        Context appContext = requireContext().getApplicationContext();
        PojavApplication.sExecutorService.execute(() -> {
            String error = null;
            boolean canLaunch = true;
            try {
                AtlantWorldInstaller.installOrUpdate(appContext);
            } catch (IOException e) {
                Log.e(TAG, "AtlantWorld install failed", e);
                if (AtlantWorldInstaller.isInstalled()) error = appContext.getString(R.string.aw_update_failed_offline);
                else {
                    error = appContext.getString(R.string.aw_update_failed, e.getMessage());
                    canLaunch = false;
                }
            }
            if (canLaunch) {
                LauncherPreferences.DEFAULT_PREF.edit()
                        .putString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, AtlantWorldInstaller.PROFILE_KEY)
                        .commit();
            }
            final String message = error;
            final boolean launch = canLaunch;
            Tools.runOnUiThread(() -> {
                if (mPlayButton != null) mPlayButton.setEnabled(true);
                if (message != null) {
                    if (launch) Toast.makeText(appContext, message, Toast.LENGTH_LONG).show();
                    else if (isAdded()) Tools.dialog(requireContext(), getString(R.string.aw_install_error_title), message);
                }
                if (mVersionSpinner != null) mVersionSpinner.reloadProfiles();
                if (launch) ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
            });
        });
    }

    /** Same rules as the stock local login: nickname accounts unlock after one Microsoft sign-in. */
    private void applyNickname() {
        String nick = mNickEdit.getText().toString().trim();
        if (!nick.matches("^[a-zA-Z0-9_]{3,16}$")) {
            Toast.makeText(requireContext(), R.string.aw_nick_bad, Toast.LENGTH_LONG).show();
            return;
        }
        hasNoOnlineProfileDialog(requireActivity(), () -> {
            if (new File(Tools.DIR_ACCOUNT_NEW + "/" + nick + ".json").exists()) {
                Toast.makeText(requireContext(), R.string.aw_nick_exists, Toast.LENGTH_LONG).show();
                return;
            }
            ExtraCore.setValue(ExtraConstants.MOJANG_LOGIN_TODO, new String[]{nick, ""});
            mNickEdit.setText("");
        });
    }

    private void showSupportDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.aw_support_title)
                .setMessage(R.string.aw_support_text)
                .setPositiveButton(R.string.aw_copy_discord, (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("Discord", getString(R.string.aw_support_discord)));
                    Toast.makeText(requireContext(), R.string.aw_copied, Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton(R.string.aw_share_logs, (d, w) -> shareLog(requireContext()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void loadNews() {
        PojavApplication.sExecutorService.execute(() -> {
            List<AtlantWorldApi.NewsItem> items;
            try {
                items = AtlantWorldApi.fetchNews();
            } catch (IOException e) {
                items = null;
            }
            final List<AtlantWorldApi.NewsItem> result = items;
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                if (result == null || result.isEmpty()) {
                    mNewsStatus.setVisibility(View.VISIBLE);
                    mNewsStatus.setText(R.string.aw_news_error);
                    return;
                }
                mNewsStatus.setVisibility(View.GONE);
                mNewsAdapter.setItems(result);
            });
        });
    }

    private void loadOnline() {
        PojavApplication.sExecutorService.execute(() -> {
            String host = AtlantWorldApi.fetchServerAddress();
            int online = AtlantWorldApi.pingOnline(host, 25565);
            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                mOnlineCount.setText(online >= 0 ? getString(R.string.aw_online_count, online) : getString(R.string.aw_online_unknown));
            });
        });
    }

    private File getCurrentProfileDirectory() {
        String currentProfile = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, null);
        if(!Tools.isValidString(currentProfile)) return new File(Tools.DIR_GAME_NEW);
        LauncherProfiles.load();
        MinecraftProfile profileObject = LauncherProfiles.mainProfileJson.profiles.get(currentProfile);
        if(profileObject == null) return new File(Tools.DIR_GAME_NEW);
        return Tools.getGameDirPath(profileObject);
    }

    @Override
    public void onResume() {
        super.onResume();
        mVersionSpinner.reloadProfiles();
    }

    private static class NewsAdapter extends RecyclerView.Adapter<NewsAdapter.Holder> {
        private final List<AtlantWorldApi.NewsItem> mItems = new ArrayList<>();

        @SuppressWarnings("NotifyDataSetChanged")
        void setItems(List<AtlantWorldApi.NewsItem> items) {
            mItems.clear();
            mItems.addAll(items);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_aw_news, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            AtlantWorldApi.NewsItem item = mItems.get(position);
            holder.title.setText(item.title);
            holder.text.setText(item.text);
            holder.date.setText(item.timestamp > 0 ? DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(item.timestamp)) : "");
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        static class Holder extends RecyclerView.ViewHolder {
            final TextView title, text, date;
            Holder(View v) {
                super(v);
                title = v.findViewById(R.id.aw_news_item_title);
                text = v.findViewById(R.id.aw_news_item_text);
                date = v.findViewById(R.id.aw_news_item_date);
            }
        }
    }
}

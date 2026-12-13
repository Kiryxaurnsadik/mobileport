package net.kdt.pojavlaunch.fragments;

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

/** Home screen styled after the AtlantWorld PC launcher 3.0.0 (left rail, hero, community tiles, news feed). */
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
    /** News and online refresh like the PC launcher: on return to the screen and every 5 minutes. */
    private static final long FEED_REFRESH_MS = 5 * 60 * 1000L;
    private long mLastFeedLoad;
    private final Runnable mFeedRefresher = new Runnable() {
        @Override
        public void run() {
            refreshFeed(true);
        }
    };

    private void refreshFeed(boolean force) {
        if (mOnlineCount == null || !isAdded()) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (force || mLastFeedLoad == 0 || now - mLastFeedLoad > 60_000L) {
            mLastFeedLoad = now;
            loadNews();
            loadOnline();
        }
        mOnlineCount.removeCallbacks(mFeedRefresher);
        mOnlineCount.postDelayed(mFeedRefresher, FEED_REFRESH_MS);
    }
    private final NewsAdapter mNewsAdapter = new NewsAdapter(this::showNewsItem);
    private View mHomePage, mRailHome, mRailNews;

    /** "Главная" shows hero + news, "Новости" gives the whole width to the feed, like the PC rail. */
    private void showPage(boolean news) {
        mHomePage.setVisibility(news ? View.GONE : View.VISIBLE);
        selectRail(mRailHome, !news);
        selectRail(mRailNews, news);
    }

    private static void selectRail(View item, boolean selected) {
        item.setSelected(selected);
        int color = selected ? 0xFFF97316 : 0xFF8A8A93;
        for (int i = 0; i < ((ViewGroup) item).getChildCount(); i++) {
            View child = ((ViewGroup) item).getChildAt(i);
            if (child instanceof android.widget.ImageView) {
                androidx.core.widget.ImageViewCompat.setImageTintList((android.widget.ImageView) child,
                        android.content.res.ColorStateList.valueOf(color));
            } else if (child instanceof TextView) {
                ((TextView) child).setTextColor(color);
            }
        }
    }

    /** The PC launcher changes the hero picture with the time of day: night, morning, day, evening. */
    private static int heroForTimeOfDay() {
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        if (hour < 6) return R.drawable.aw_load_10;
        if (hour < 12) return R.drawable.aw_load_12;
        if (hour < 18) return R.drawable.aw_load_4;
        return R.drawable.aw_load_13;
    }

    /** Full post, like the reader page of the PC launcher. */
    private void showNewsItem(AtlantWorldApi.NewsItem item) {
        if (!isAdded()) return;
        new AlertDialog.Builder(requireContext())
                .setTitle(item.title)
                .setMessage(item.text)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(R.string.aw_news_all, (d, w) -> Tools.openURL(requireActivity(), URL_DISCORD))
                .show();
    }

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
        view.findViewById(R.id.aw_tile_wiki).setOnClickListener(v -> Tools.openURL(requireActivity(), URL_WIKI));
        view.findViewById(R.id.aw_discord_btn).setOnClickListener(v -> Tools.openURL(requireActivity(), URL_DISCORD));
        view.findViewById(R.id.aw_tile_discord).setOnClickListener(v -> Tools.openURL(requireActivity(), URL_DISCORD));
        view.findViewById(R.id.aw_news_all).setOnClickListener(v -> Tools.openURL(requireActivity(), URL_DISCORD));
        view.findViewById(R.id.aw_telegram_btn).setOnClickListener(v -> Tools.openURL(requireActivity(), URL_TELEGRAM));
        view.findViewById(R.id.aw_problems_btn).setOnClickListener(v -> showSupportDialog());
        mHomePage = view.findViewById(R.id.aw_home_page);
        mRailHome = view.findViewById(R.id.aw_rail_home);
        mRailNews = view.findViewById(R.id.aw_rail_news);
        mRailHome.setOnClickListener(v -> showPage(false));
        mRailNews.setOnClickListener(v -> showPage(true));
        showPage(false);
        View hero = view.findViewById(R.id.aw_hero);
        hero.setClipToOutline(true); // round the picture with the card corners
        ((android.widget.ImageView) view.findViewById(R.id.aw_hero_bg)).setImageResource(heroForTimeOfDay());
        view.findViewById(R.id.aw_footer).setOnClickListener(v -> showSupportDialog());
        view.findViewById(R.id.aw_controls_btn).setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                .setItems(new CharSequence[]{getString(R.string.aw_scheme_change), getString(R.string.aw_controls_edit),
                        getString(R.string.aw_quality_change)}, (d, which) -> {
                    if (which == 0) showSchemePicker(null);
                    else if (which == 2) showQualityPicker(null);
                    else startActivity(new Intent(requireContext(), CustomControlsActivity.class));
                })
                .show());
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
        showUnofficialNoticeOnce();
        net.kdt.pojavlaunch.atlantworld.UpdateChecker.checkOnStart(requireActivity());
    }

    @Override
    public void onPause() {
        super.onPause();
        if (mAccountButton != null) mAccountButton.removeCallbacks(mAccountRefresher);
        if (mOnlineCount != null) {
            mOnlineCount.removeCallbacks(mFeedRefresher);
            mOnlineCount.removeCallbacks(mOnlineRetry);
        }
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
                .setPositiveButton(R.string.aw_account_add, (d, w) -> ExtraCore.setValue(ExtraConstants.SELECT_AUTH_METHOD, true))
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

    /**
     * Warns once on phones where 1.21.11 with mods is likely to struggle: 32-bit only,
     * under 3 GB of RAM, or Android older than 8. The game can still be started.
     * @return true when the dialog is shown, Play continues from its button
     */
    private boolean showDeviceWarningOnce() {
        if (LauncherPreferences.DEFAULT_PREF.getBoolean("atlantworld_device_warned", false)) return false;
        List<String> problems = new ArrayList<>();
        if (android.os.Build.SUPPORTED_64_BIT_ABIS.length == 0) problems.add(getString(R.string.aw_device_32bit));
        int ram = Tools.getTotalDeviceMemory(requireContext());
        if (ram < 3000) problems.add(getString(R.string.aw_device_ram, ram));
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O)
            problems.add(getString(R.string.aw_device_android, android.os.Build.VERSION.RELEASE));
        LauncherPreferences.DEFAULT_PREF.edit().putBoolean("atlantworld_device_warned", true).apply();
        if (problems.isEmpty()) return false;
        StringBuilder text = new StringBuilder(getString(R.string.aw_device_intro));
        for (String p : problems) text.append("\n• ").append(p);
        text.append("\n\n").append(getString(R.string.aw_device_tips));
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.aw_device_title)
                .setMessage(text)
                .setPositiveButton(R.string.aw_device_continue, (d, w) -> onPlay())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        return true;
    }

    /** First-launch choice between the Bedrock-like control schemes, each with a preview. */
    private void showSchemePicker(@Nullable Runnable then) {
        String[][] schemes = {
                {AtlantWorldInstaller.SCHEME_TOUCH, "Касание", String.valueOf(R.drawable.aw_scheme_touch), getString(R.string.aw_scheme_touch_desc)},
                {AtlantWorldInstaller.SCHEME_CROSSHAIR, "Прицел", String.valueOf(R.drawable.aw_scheme_crosshair), getString(R.string.aw_scheme_crosshair_desc)},
                {AtlantWorldInstaller.SCHEME_CLASSIC, "Классика", String.valueOf(R.drawable.aw_scheme_classic), getString(R.string.aw_scheme_classic_desc)},
        };
        showCardPicker(R.string.aw_scheme_pick_title, R.string.aw_scheme_pick_hint, schemes, then, item -> {
            AtlantWorldInstaller.setControlScheme(item[0]);
            Toast.makeText(requireContext(), getString(R.string.aw_scheme_chosen, item[1]), Toast.LENGTH_SHORT).show();
        });
    }

    /** Texture quality of the optimizer mod, picked once before the first game like the controls. */
    private void showQualityPicker(@Nullable Runnable then) {
        String[][] levels = {
                {AtlantWorldInstaller.QUALITY_LOW, getString(R.string.aw_quality_low), String.valueOf(R.drawable.aw_quality_low), getString(R.string.aw_quality_low_desc)},
                {AtlantWorldInstaller.QUALITY_MEDIUM, getString(R.string.aw_quality_medium), String.valueOf(R.drawable.aw_quality_medium), getString(R.string.aw_quality_medium_desc)},
                {AtlantWorldInstaller.QUALITY_HIGH, getString(R.string.aw_quality_high), String.valueOf(R.drawable.aw_quality_high), getString(R.string.aw_quality_high_desc)},
        };
        showCardPicker(R.string.aw_quality_pick_title, R.string.aw_quality_pick_hint, levels, then, item -> {
            LauncherPreferences.DEFAULT_PREF.edit()
                    .putString(AtlantWorldInstaller.PREF_PACK_QUALITY, item[0])
                    .putBoolean(AtlantWorldInstaller.PREF_QUALITY_CHOSEN, true).apply();
            Toast.makeText(requireContext(), getString(R.string.aw_quality_chosen, item[1]), Toast.LENGTH_SHORT).show();
        });
    }

    private interface OnPick { void pick(String[] item); }

    /** Dialog with picture cards: {key, title, drawable id, description}. */
    private void showCardPicker(int titleRes, int hintRes, String[][] items, @Nullable Runnable then,
                                OnPick onPick) {
        Context ctx = requireContext();
        float dp = getResources().getDisplayMetrics().density;
        android.widget.LinearLayout row = new android.widget.LinearLayout(ctx);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setPadding((int) (12 * dp), (int) (4 * dp), (int) (12 * dp), 0);
        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle(titleRes)
                .setMessage(hintRes)
                .setCancelable(then == null)
                .create();
        for (String[] item : items) {
            android.widget.LinearLayout card = new android.widget.LinearLayout(ctx);
            card.setOrientation(android.widget.LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.aw_button);
            card.setPadding((int) (6 * dp), (int) (6 * dp), (int) (6 * dp), (int) (8 * dp));
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins((int) (4 * dp), 0, (int) (4 * dp), 0);
            android.widget.ImageView image = new android.widget.ImageView(ctx);
            image.setImageResource(Integer.parseInt(item[2]));
            image.setAdjustViewBounds(true);
            card.addView(image, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView title = new TextView(ctx);
            title.setText(item[1]);
            title.setTextColor(0xFFFFFFFF);
            title.setTextSize(15);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            title.setPadding(0, (int) (6 * dp), 0, (int) (2 * dp));
            card.addView(title);
            TextView desc = new TextView(ctx);
            desc.setText(item[3]);
            desc.setTextColor(0xFFBBBBBB);
            desc.setTextSize(11);
            card.addView(desc);
            card.setOnClickListener(v -> {
                onPick.pick(item);
                dialog.dismiss();
                if (then != null) then.run();
            });
            row.addView(card, lp);
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(ctx);
        scroll.addView(row);
        dialog.setView(scroll);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout((int) (Math.min(getResources().getDisplayMetrics().widthPixels * 0.92f, 760 * dp)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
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
        if (showDeviceWarningOnce()) return;
        if (AtlantWorldInstaller.getControlScheme() == null) {
            showSchemePicker(this::onPlay);
            return;
        }
        if (!LauncherPreferences.DEFAULT_PREF.getBoolean(AtlantWorldInstaller.PREF_QUALITY_CHOSEN, false)) {
            showQualityPicker(this::onPlay);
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
        if (new File(Tools.DIR_ACCOUNT_NEW + "/" + nick + ".json").exists()) {
            Toast.makeText(requireContext(), R.string.aw_nick_exists, Toast.LENGTH_LONG).show();
            return;
        }
        ExtraCore.setValue(ExtraConstants.MOJANG_LOGIN_TODO, new String[]{nick, ""});
        mNickEdit.setText("");
    }

    private void showSupportDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.aw_support_title)
                .setMessage(getString(R.string.aw_support_text) + "\n\n"
                        + getString(R.string.aw_version_line, net.kdt.pojavlaunch.atlantworld.UpdateChecker.currentVersion()))
                .setPositiveButton(R.string.aw_copy_discord, (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("Discord", getString(R.string.aw_support_discord)));
                    Toast.makeText(requireContext(), R.string.aw_copied, Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton(R.string.aw_share_logs, (d, w) -> shareLog(requireContext()))
                .setNegativeButton(R.string.aw_update_check, (d, w) ->
                        net.kdt.pojavlaunch.atlantworld.UpdateChecker.checkManually(requireActivity()))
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
                    if (mNewsAdapter.getItemCount() > 0) return; // keep the news we already show
                    mNewsStatus.setVisibility(View.VISIBLE);
                    mNewsStatus.setText(result == null ? R.string.aw_news_error : R.string.aw_news_empty);
                    return;
                }
                mNewsStatus.setVisibility(View.GONE);
                mNewsAdapter.setItems(result);
            });
        });
    }

    private void loadOnline() {
        if (mOnlineCount.getText().toString().equals("…")) mOnlineCount.setText(R.string.aw_online_checking);
        PojavApplication.sExecutorService.execute(() -> {
            java.util.LinkedHashSet<String> hosts = new java.util.LinkedHashSet<>();
            java.util.List<String[]> api = AtlantWorldApi.fetchServers();
            if (api != null) for (String[] s : api) hosts.add(s[1]);
            hosts.add(AtlantWorldApi.DEFAULT_SERVER);
            hosts.add("mc.atlantworld.com");
            hosts.add("play.atlantworld.com");
            final int count = AtlantWorldApi.fetchOnline(hosts);
            Tools.runOnUiThread(() -> {
                if (!isAdded() || mOnlineCount == null) return;
                mOnlineCount.setText(count >= 0 ? getString(R.string.aw_online_short, count) : getString(R.string.aw_online_unknown));
                if (count < 0) { // try again soon instead of waiting for the 5 minute refresh
                    mOnlineCount.removeCallbacks(mOnlineRetry);
                    mOnlineCount.postDelayed(mOnlineRetry, 30_000L);
                }
            });
        });
    }

    private final Runnable mOnlineRetry = () -> {
        if (isAdded() && mOnlineCount != null) loadOnline();
    };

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
        refreshAccountButton();
        refreshFeed(false);
    }

    private static class NewsAdapter extends RecyclerView.Adapter<NewsAdapter.Holder> {
        interface OnOpen { void open(AtlantWorldApi.NewsItem item); }
        private static final long NEW_MS = 3L * 24 * 60 * 60 * 1000;
        private static final int[] TAG_TEXT = {R.string.aw_tag_news, R.string.aw_tag_tech, R.string.aw_tag_event,
                R.string.aw_tag_update, R.string.aw_tag_announce};
        private static final int[] TAG_COLOR = {0xFFF97316, 0xFFDC2626, 0xFFA855F7, 0xFF16A34A, 0xFF2563EB};
        /** Decoded previews, small (about 480 px wide), shared by all rows. */
        private static final android.util.LruCache<String, android.graphics.Bitmap> IMAGES =
                new android.util.LruCache<String, android.graphics.Bitmap>(6 * 1024 * 1024) {
                    @Override
                    protected int sizeOf(String key, android.graphics.Bitmap value) {
                        return value.getByteCount();
                    }
                };
        private static final java.util.Set<String> FAILED = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
        private final List<AtlantWorldApi.NewsItem> mItems = new ArrayList<>();
        private final OnOpen mOnOpen;

        NewsAdapter(OnOpen onOpen) {
            mOnOpen = onOpen;
        }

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
            int tag = item.tag >= 0 && item.tag < TAG_TEXT.length ? item.tag : 0;
            holder.tag.setText(TAG_TEXT[tag]);
            androidx.core.view.ViewCompat.setBackgroundTintList(holder.tag, android.content.res.ColorStateList.valueOf(TAG_COLOR[tag]));
            holder.isNew.setVisibility(item.timestamp > 0 && System.currentTimeMillis() - item.timestamp < NEW_MS
                    ? View.VISIBLE : View.GONE);
            holder.itemView.setOnClickListener(v -> mOnOpen.open(item));
            bindImage(holder, item);
        }

        private void bindImage(Holder holder, AtlantWorldApi.NewsItem item) {
            String url = AtlantWorldApi.thumbnailUrl(item.imageUrl, item.imageWidth, item.imageHeight, 480);
            holder.image.setTag(url);
            holder.image.setImageDrawable(null);
            if (url == null || FAILED.contains(url)) {
                holder.image.setVisibility(View.GONE);
                return;
            }
            holder.image.setVisibility(View.VISIBLE);
            android.graphics.Bitmap cached = IMAGES.get(url);
            if (cached != null) {
                holder.image.setImageBitmap(cached);
                return;
            }
            PojavApplication.sExecutorService.execute(() -> {
                android.graphics.Bitmap bitmap = null;
                try {
                    java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                    net.kdt.pojavlaunch.utils.DownloadUtils.download(url, bytes);
                    byte[] data = bytes.toByteArray();
                    android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                    int sample = 1;
                    while (opts.outWidth / (sample * 2) >= 480) sample *= 2; // original URL fallback can be huge
                    opts = new android.graphics.BitmapFactory.Options();
                    opts.inSampleSize = sample;
                    opts.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
                    bitmap = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    Log.w(TAG, "News picture failed: " + e);
                }
                final android.graphics.Bitmap result = bitmap;
                if (result != null) IMAGES.put(url, result);
                else FAILED.add(url);
                Tools.runOnUiThread(() -> {
                    if (!url.equals(holder.image.getTag())) return; // row was reused
                    if (result != null) holder.image.setImageBitmap(result);
                    else holder.image.setVisibility(View.GONE);
                });
            });
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        static class Holder extends RecyclerView.ViewHolder {
            final TextView title, text, date, tag, isNew;
            final android.widget.ImageView image;
            Holder(View v) {
                super(v);
                title = v.findViewById(R.id.aw_news_item_title);
                text = v.findViewById(R.id.aw_news_item_text);
                date = v.findViewById(R.id.aw_news_item_date);
                tag = v.findViewById(R.id.aw_news_item_tag);
                isNew = v.findViewById(R.id.aw_news_item_new);
                image = v.findViewById(R.id.aw_news_item_image);
            }
        }
    }
}

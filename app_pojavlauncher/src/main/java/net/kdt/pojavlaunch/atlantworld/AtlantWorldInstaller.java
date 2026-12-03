package net.kdt.pojavlaunch.atlantworld;

import android.content.Context;
import android.util.Log;

import com.kdt.mcgui.ProgressLayout;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.modloaders.FabriclikeUtils;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.utils.DownloadUtils;
import net.kdt.pojavlaunch.utils.FileUtils;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Enumeration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Downloads the same client files the AtlantWorld PC launcher uses
 * (launcher.atlantworld.com/meta/manifest) into one instance and makes a profile for it.
 * This is an unofficial port; it does not use the PC launcher's launch token.
 */
public final class AtlantWorldInstaller {
    public static final String TAG = "AtlantWorldInstaller";
    public static final String API = "https://launcher.atlantworld.com";
    /** Must be a canonical UUID, LauncherProfiles renames every other key on load. */
    public static final String PROFILE_KEY = "6a7d1a4e-0b5e-4c2a-9f3e-a71a9f000001";
    public static final String INSTANCE_DIR = "custom_instances/atlantworld";
    public static final String CONTROL_FILE = "atlantworld.json";
    public static final String PREF_ALLOW_SODIUM = "atlantworld_allow_sodium";
    public static final String PREF_LITE_MODE = "atlantworld_lite_mode";
    public static final String PREF_TOUCHCONTROLLER = "atlantworld_touchcontroller";
    /** Main and backup addresses shown first in the multiplayer list. */
    private static final String[][] SERVERS = {
            {"AtlantWorld", "mc.atlantworld.com"},
            {"AtlantWorld (резервный)", "launch.atlantworld.pro"},
    };
    public static final String CONTROL_FILE_TC = "atlantworld_tc.json";
    public static final String CONTROL_FILE_CLASSIC = "atlantworld_classic.json";
    /** Control scheme picked on first launch: touch, crosshair or classic, like Bedrock. */
    public static final String PREF_CONTROL_SCHEME = "atlantworld_control_scheme";
    public static final String SCHEME_TOUCH = "touch";
    private static final String PREF_SCHEME_APPLIED = "atlantworld_scheme_applied";
    public static final String SCHEME_CROSSHAIR = "crosshair";
    public static final String SCHEME_CLASSIC = "classic";

    @androidx.annotation.Nullable
    public static String getControlScheme() {
        return LauncherPreferences.DEFAULT_PREF.getString(PREF_CONTROL_SCHEME, null);
    }

    /**
     * Saves the scheme. Crosshair aims every action at the screen centre, so tapping the
     * screen must not break or place blocks there; the other schemes keep tap actions.
     */
    public static void setControlScheme(String scheme) {
        boolean noGestures = SCHEME_CROSSHAIR.equals(scheme);
        LauncherPreferences.DEFAULT_PREF.edit()
                .putString(PREF_CONTROL_SCHEME, scheme)
                .putString(PREF_SCHEME_APPLIED, scheme)
                .putBoolean("disableGestures", noGestures)
                .apply();
        LauncherPreferences.PREF_DISABLE_GESTURES = noGestures;
    }
    /** Client-only performance mods from Modrinth that run fine without Sodium. */
    private static final String[] PERF_MODS = {"lithium", "dynamic-fps"};
    /** Bedrock-style touch controls drawn in game, with their Kotlin runtime. */
    private static final String[] TOUCH_MODS = {"touchcontroller", "fabric-language-kotlin"};
    private static final String[][] LITE_OPTIONS = {
            {"renderDistance", "6"},
            {"simulationDistance", "5"},
            {"graphicsMode", "0"},
            {"renderClouds", "\"false\""},
            {"particles", "2"},
            {"entityShadows", "false"},
            {"biomeBlendRadius", "0"},
            {"mipmapLevels", "0"},
            {"ao", "false"},
            {"maxFps", "60"},
            {"enableVsync", "false"},
            {"entityDistanceScaling", "0.75"},
    };

    private static final String FALLBACK_MC = "1.21.11";
    private static final String FALLBACK_LOADER = "0.19.3";
    private static final String STATE_FILE = ".atlantworld-state.json";
    /**
     * Shaders are heavy on phones, so Iris is skipped unless the user turns it on.
     * Sodium always stays: Better Block Entities from the official pack requires it.
     */
    private static final String[] RISKY_MODS = {"iris"};
    /** Bump to make existing installs unpack mods.zip again after a change in which mods are skipped. */
    private static final int MODS_LAYOUT = 2;
    /** Bump to unpack resourcepacks.zip again, 2 = packs renamed to aw_*.zip like the PC launcher. */
    private static final int RP_LAYOUT = 2;
    /**
     * Lowest Fabric Loader the extra mods accept: current Fabric Language Kotlin (TouchController's
     * runtime) needs 0.19.5. Loader updates are backward compatible, the official mods keep working.
     */
    private static final String MIN_LOADER = "0.19.5";

    private AtlantWorldInstaller() {}

    public static File getInstanceDir() {
        return new File(Tools.DIR_GAME_HOME, INSTANCE_DIR);
    }

    public static boolean isInstalled() {
        LauncherProfiles.load();
        MinecraftProfile profile = LauncherProfiles.mainProfileJson.profiles.get(PROFILE_KEY);
        return profile != null && new File(getInstanceDir(), STATE_FILE).isFile();
    }

    public static boolean isAtlantWorldSelected() {
        String current = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, null);
        return PROFILE_KEY.equals(current);
    }

    /**
     * Brings the instance up to date with the server manifest. Safe to call before every launch:
     * archives whose hash did not change are skipped.
     * @return the version id to launch
     */
    public static synchronized String installOrUpdate(Context context) throws IOException {
        try {
            return run(context);
        } catch (JSONException e) {
            throw new IOException("Bad manifest from " + API, e);
        } catch (RuntimeException e) {
            throw new IOException(e.toString(), e);
        } finally {
            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
        }
    }

    private static String run(Context context) throws IOException, JSONException {
        progress(0, R.string.aw_progress_manifest);
        JSONObject manifest = new JSONObject(DownloadUtils.downloadString(API + "/meta/manifest"));

        String mcVersion = FALLBACK_MC;
        String loaderVersion = FALLBACK_LOADER;
        JSONObject libraries = manifest.optJSONObject("libraries");
        if (libraries != null) {
            Pattern intermediary = Pattern.compile("^intermediary-(.+)\\.jar$");
            Pattern loader = Pattern.compile("^fabric-loader-(.+)\\.jar$");
            for (Iterator<String> it = libraries.keys(); it.hasNext(); ) {
                String name = it.next();
                Matcher m = intermediary.matcher(name);
                if (m.matches()) mcVersion = m.group(1);
                m = loader.matcher(name);
                if (m.matches()) loaderVersion = m.group(1);
            }
        }

        if (compareVersions(loaderVersion, MIN_LOADER) < 0) loaderVersion = MIN_LOADER;
        String versionId = installFabric(mcVersion, loaderVersion);

        File instance = getInstanceDir();
        FileUtils.ensureDirectory(instance);
        File stateFile = new File(instance, STATE_FILE);
        JSONObject state = stateFile.isFile() ? new JSONObject(Tools.read(stateFile)) : new JSONObject();
        state.put("mc_version", mcVersion);
        boolean allowRisky = LauncherPreferences.DEFAULT_PREF.getBoolean(PREF_ALLOW_SODIUM, false);
        String stateKey = "mods_allow_risky";
        boolean riskyChanged = state.optBoolean(stateKey, false) != allowRisky;

        JSONObject zips = manifest.getJSONObject("zips");
        String[] order = {"mods.zip", "config.zip", "other.zip", "resourcepacks.zip"};
        int step = 0;
        for (String zipName : order) {
            step++;
            JSONObject zip = zips.optJSONObject(zipName);
            if (zip == null) continue;
            String sha256 = zip.getString("sha256").toLowerCase(Locale.ROOT);
            boolean unchanged = sha256.equals(state.optString(zipName));
            if (zipName.equals("resourcepacks.zip") && (state.optInt("rp_layout") != RP_LAYOUT
                    || !resourcePacksPresent(instance, state))) unchanged = false;
            if (zipName.equals("mods.zip") && (riskyChanged || state.optInt("mods_layout") != MODS_LAYOUT
                    || !modsPresent(instance, state))) unchanged = false;
            if (unchanged) continue;

            String url = zip.getString("url");
            if (url.startsWith("/")) url = API + url;
            File cache = new File(Tools.DIR_CACHE, "atlantworld-" + zipName);
            final int base = (step - 1) * 25;
            DownloadUtils.downloadFileMonitored(url, cache, new byte[65536], (curr, max) -> {
                int pct = max > 0 ? (int) (curr * 25L / max) : 0;
                ProgressKeeper.submitProgress(ProgressLayout.INSTALL_MODPACK, base + pct, R.string.aw_progress_download, zipName);
            });
            if (!sha256.equals(sha256(cache))) {
                //noinspection ResultOfMethodCallIgnored
                cache.delete();
                throw new IOException("Checksum mismatch for " + zipName);
            }
            progress(base + 25, R.string.aw_progress_unpack, zipName);
            switch (zipName) {
                case "mods.zip":
                    state.put("mods", installMods(cache, new File(instance, "mods"), state.optJSONArray("mods"), allowRisky));
                    state.put(stateKey, allowRisky);
                    state.put("mods_layout", MODS_LAYOUT);
                    break;
                case "config.zip":
                    unzip(cache, new File(instance, "config"), true);
                    break;
                case "resourcepacks.zip":
                    state.put("resource_packs", installResourcePacks(cache, new File(instance, "resourcepacks")));
                    state.put("rp_layout", RP_LAYOUT);
                    break;
                case "other.zip":
                    // Keep the player's own settings after the first install.
                    unzip(cache, instance, false);
                    break;
            }
            //noinspection ResultOfMethodCallIgnored
            cache.delete();
            state.put(zipName, sha256);
            Tools.write(stateFile.getAbsolutePath(), state.toString());
        }

        // Every launch: the official pack, downloaded and updated above like on the PC launcher,
        // stays switched on unchanged. Heavy textures are made lighter inside the game by the
        // AtlantWorld Mobile Optimizer mod while it builds the texture atlases.
        if (!LauncherPreferences.DEFAULT_PREF.getBoolean("atlantworld_runtime_optimizer_seen", false)) {
            // New optimizer: give the pack another chance once.
            LauncherPreferences.DEFAULT_PREF.edit().putBoolean("atlantworld_runtime_optimizer_seen", true)
                    .putBoolean(PREF_LOCAL_PACK, true).putBoolean(LoadingOverlay.PREF_GAME_READY, true).apply();
        }
        // A start that never finished loading: first make textures lighter, then leave the pack off.
        if (!LauncherPreferences.DEFAULT_PREF.getBoolean(LoadingOverlay.PREF_GAME_READY, true)) {
            String quality = LauncherPreferences.DEFAULT_PREF.getString(PREF_PACK_QUALITY, DEFAULT_QUALITY);
            android.content.SharedPreferences.Editor edit = LauncherPreferences.DEFAULT_PREF.edit()
                    .putBoolean(LoadingOverlay.PREF_GAME_READY, true);
            int[] now = qualityLimits(quality);
            if (now[0] != 64 && LauncherPreferences.DEFAULT_PREF.getBoolean(PREF_LOCAL_PACK, true)) {
                String lower = now[0] == 0 ? QUALITY_HIGH : now[0] == 256 ? QUALITY_MEDIUM : QUALITY_LOW;
                Log.w(TAG, "Previous start did not finish loading, texture limit " + quality + " -> " + lower);
                edit.putString(PREF_PACK_QUALITY, lower);
            } else {
                Log.w(TAG, "Previous start did not finish loading even with light textures, resource pack switched off");
                edit.putBoolean(PREF_LOCAL_PACK, false);
            }
            edit.apply();
        }
        boolean localPack = LauncherPreferences.DEFAULT_PREF.getBoolean(PREF_LOCAL_PACK, true);
        removeOldMobileCopies(instance, state);
        Tools.write(stateFile.getAbsolutePath(), state.toString());
        installOptimizer(context, instance);
        enableResourcePacks(state.optJSONArray("resource_packs"), new File(instance, "options.txt"), localPack);
        writeServers(context, new File(instance, "servers.dat"));

        boolean lite = LauncherPreferences.DEFAULT_PREF.getBoolean(PREF_LITE_MODE, true);
        String scheme = getControlScheme();
        if (scheme == null) scheme = SCHEME_TOUCH;
        // Changed in the settings list: apply its gesture setting once.
        if (!scheme.equals(LauncherPreferences.DEFAULT_PREF.getString(PREF_SCHEME_APPLIED, ""))) setControlScheme(scheme);
        boolean touch = SCHEME_TOUCH.equals(scheme);
        try {
            JSONObject wanted = new JSONObject();
            for (String slug : PERF_MODS) wanted.put(slug, lite);
            for (String slug : TOUCH_MODS) wanted.put(slug, touch);
            installExtras(new File(instance, "mods"), state, wanted);
            Tools.write(stateFile.getAbsolutePath(), state.toString());
        } catch (IOException | JSONException e) {
            Log.w(TAG, "Extra mods skipped", e);
        }
        if (lite) applyLiteOptions(new File(instance, "options.txt"));

        writeProfile(versionId, scheme);
        progress(100, R.string.aw_progress_done);
        return versionId;
    }

    private static String installFabric(String mcVersion, String loaderVersion) throws IOException, JSONException {
        progress(0, R.string.fabric_dl_progress, "Fabric");
        String id = "fabric-loader-" + loaderVersion + "-" + mcVersion;
        File json = new File(Tools.DIR_HOME_VERSION, id + "/" + id + ".json");
        if (json.isFile()) return id;
        String fabricJson = DownloadUtils.downloadString(
                FabriclikeUtils.FABRIC_UTILS.createJsonDownloadUrl(mcVersion, loaderVersion));
        id = new JSONObject(fabricJson).getString("id");
        json = new File(Tools.DIR_HOME_VERSION, id + "/" + id + ".json");
        FileUtils.ensureParentDirectory(json);
        Tools.write(json.getAbsolutePath(), fabricJson);
        return id;
    }

    private static void installExtras(File modsDir, JSONObject state, JSONObject wanted) throws IOException, JSONException {
        JSONObject extras = state.optJSONObject("extra_mods");
        if (extras == null) extras = new JSONObject();
        JSONArray official = state.optJSONArray("mods");
        for (Iterator<String> it = wanted.keys(); it.hasNext(); ) {
            String slug = it.next();
            boolean enabled = wanted.getBoolean(slug);
            String old = extras.optString(slug, null);
            boolean shipped = false;
            for (int i = 0; official != null && i < official.length(); i++) {
                if (official.optString(i).toLowerCase(Locale.ROOT).startsWith(slug)) shipped = true;
            }
            if (!enabled || shipped) {
                if (old != null) //noinspection ResultOfMethodCallIgnored
                    new File(modsDir, old).delete();
                extras.remove(slug);
                continue;
            }
            String url = "https://api.modrinth.com/v2/project/" + slug + "/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%22"
                    + state.optString("mc_version", FALLBACK_MC) + "%22%5D";
            JSONArray versions = new JSONArray(DownloadUtils.downloadString(url));
            if (versions.length() == 0) continue;
            JSONArray files = versions.getJSONObject(0).getJSONArray("files");
            JSONObject file = files.getJSONObject(0);
            for (int i = 0; i < files.length(); i++) {
                if (files.getJSONObject(i).optBoolean("primary")) file = files.getJSONObject(i);
            }
            String name = new File(file.getString("filename")).getName();
            File target = new File(modsDir, name);
            if (name.equals(old) && target.isFile()) continue;
            if (old != null) //noinspection ResultOfMethodCallIgnored
                new File(modsDir, old).delete();
            progress(95, R.string.aw_progress_download, name);
            DownloadUtils.downloadFile(file.getString("url"), target);
            String sha1 = file.getJSONObject("hashes").optString("sha1");
            if (!sha1.isEmpty() && !sha1.equalsIgnoreCase(digest(target, "SHA-1"))) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
                throw new IOException("Checksum mismatch for " + name);
            }
            extras.put(slug, name);
        }
        state.put("extra_mods", extras);
    }

    /** Lighter video settings for phones, written on every launch while the option is on. */
    private static void applyLiteOptions(File options) {
        try {
            List<String> lines = new ArrayList<>();
            if (options.isFile()) {
                for (String line : Tools.read(options).split("\n")) lines.add(line);
            }
            for (String[] kv : LITE_OPTIONS) {
                String prefix = kv[0] + ":";
                boolean found = false;
                for (int i = 0; i < lines.size(); i++) {
                    if (lines.get(i).startsWith(prefix)) {
                        lines.set(i, prefix + kv[1]);
                        found = true;
                    }
                }
                if (!found) lines.add(prefix + kv[1]);
            }
            StringBuilder sb = new StringBuilder();
            for (String line : lines) if (!line.isEmpty()) sb.append(line).append('\n');
            Tools.write(options.getAbsolutePath(), sb.toString());
        } catch (IOException e) {
            Log.w(TAG, "Could not write lite options", e);
        }
    }

    /**
     * The official options.txt lists the pack under another file name, so make sure every
     * downloaded pack is switched on, after the default "fabric" entry.
     */
    /**
     * Unpacks the server resource packs as aw_<name>.zip, the names the official options.txt
     * refers to (file/aw_roleplay.zip), and returns their options.txt ids.
     */
    private static JSONArray installResourcePacks(File zip, File packDir) throws IOException {
        FileUtils.ensureDirectory(packDir);
        JSONArray ids = new JSONArray();
        ZipFile zf = new ZipFile(zip);
        try {
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String name = e.getName();
                if (e.isDirectory() || name.contains("/") || name.contains("\\")) continue;
                String target = name.startsWith("aw_") ? name : "aw_" + name;
                File tmp = new File(packDir, target + ".part");
                copyEntry(zf, e, tmp);
                File out = new File(packDir, target);
                //noinspection ResultOfMethodCallIgnored
                out.delete();
                if (!tmp.renameTo(out)) throw new IOException("Could not save " + target);
                // Older builds of this launcher kept the original name.
                if (!target.equals(name)) //noinspection ResultOfMethodCallIgnored
                    new File(packDir, name).delete();
                ids.put("file/" + target);
            }
        } finally {
            zf.close();
        }
        return ids;
    }

    private static boolean resourcePacksPresent(File instance, JSONObject state) {
        JSONArray ids = state.optJSONArray("resource_packs");
        if (ids == null || ids.length() == 0) return false;
        for (int i = 0; i < ids.length(); i++) {
            String id = ids.optString(i);
            if (!new File(instance, "resourcepacks/" + id.substring("file/".length())).isFile()) return false;
        }
        return true;
    }

    private static void enableResourcePacks(@androidx.annotation.Nullable JSONArray ids, File options, boolean enable) {
        try {
            if (ids == null) return;
            List<String> packs = new ArrayList<>();
            for (int i = 0; i < ids.length(); i++) packs.add(ids.optString(i));
            if (packs.isEmpty()) return;
            List<String> lines = new ArrayList<>();
            if (options.isFile()) for (String l : Tools.read(options).split("\n")) lines.add(l);
            JSONArray current = new JSONArray();
            int index = -1;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).startsWith("resourcePacks:")) {
                    index = i;
                    try {
                        current = new JSONArray(lines.get(i).substring("resourcePacks:".length()));
                    } catch (JSONException ignored) {}
                }
            }
            List<String> list = new ArrayList<>();
            for (int i = 0; i < current.length(); i++) list.add(current.optString(i));
            if (!list.contains("fabric")) list.add(0, "fabric");
            list.remove("file/roleplay.zip");
            for (String pack : packs) {
                // Only one variant of each pack: the original or its _mobile copy.
                String base = pack.replace("_mobile.zip", ".zip");
                list.remove(base);
                list.remove(base.replace(".zip", "_mobile.zip"));
                if (enable) list.add(pack);
            }
            if (!enable) list.remove("file/aw_roleplay.zip");
            String line = "resourcePacks:" + new JSONArray(list).toString().replace("\\/", "/");
            if (index >= 0) lines.set(index, line);
            else lines.add(line);
            StringBuilder sb = new StringBuilder();
            for (String l : lines) if (!l.isEmpty()) sb.append(l).append('\n');
            Tools.write(options.getAbsolutePath(), sb.toString());
        } catch (IOException e) {
            Log.w(TAG, "Could not enable resource packs", e);
        }
    }

    public static final String PREF_AUTO_SERVER = "atlantworld_auto_server";
    public static final String PREF_LOCAL_PACK = "atlantworld_local_pack";
    /** Texture quality of the optimizer mod: "low", "medium" (default), "high" or "original". */
    public static final String PREF_PACK_QUALITY = "atlantworld_pack_quality";

    /** Texture quality presets of the optimizer mod (pref atlantworld_pack_quality). */
    public static final String QUALITY_LOW = "low", QUALITY_MEDIUM = "medium", QUALITY_HIGH = "high", QUALITY_ORIGINAL = "original";
    public static final String DEFAULT_QUALITY = QUALITY_MEDIUM;
    public static final String PREF_QUALITY_CHOSEN = "atlantworld_quality_chosen";

    /**
     * {largest sprite side, largest shrink factor}. The factor cap keeps big shared texture sheets
     * (the pack has 4096 px ones used by many models) readable: they shrink at most 8/4/2 times.
     * Older builds stored a pixel limit ("32", "64", "128").
     */
    static int[] qualityLimits(String quality) {
        switch (quality == null ? "" : quality) {
            case QUALITY_LOW: case "32": case "64": return new int[]{64, 8};
            case QUALITY_HIGH: return new int[]{256, 2};
            case QUALITY_ORIGINAL: case "0": return new int[]{0, 1};
            case QUALITY_MEDIUM: case "128": default: return new int[]{128, 4};
        }
    }

    private static final String OPTIMIZER_JAR = "aw-mobile-optimizer.jar";

    /**
     * Puts the AtlantWorld Mobile Optimizer mod (our own, source in mobile-optimizer/) into the
     * mods folder and writes its texture limit from the "Качество текстур" setting.
     */
    private static void installOptimizer(Context context, File instance) {
        int[] limits = qualityLimits(LauncherPreferences.DEFAULT_PREF.getString(PREF_PACK_QUALITY, DEFAULT_QUALITY));
        try {
            File mods = new File(instance, "mods");
            FileUtils.ensureDirectory(mods);
            File jar = new File(mods, OPTIMIZER_JAR);
            File tmp = new File(mods, OPTIMIZER_JAR + ".part");
            try (java.io.InputStream in = context.getAssets().open("mods/" + OPTIMIZER_JAR);
                 java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
            //noinspection ResultOfMethodCallIgnored
            jar.delete();
            if (!tmp.renameTo(jar)) throw new IOException("Could not save " + OPTIMIZER_JAR);
            File config = new File(instance, "config");
            FileUtils.ensureDirectory(config);
            Tools.write(new File(config, "aw-mobile-optimizer.properties").getAbsolutePath(),
                    "# Written by AtlantWorld Mobile on every launch, change it in the launcher settings\n"
                            + "maxSpriteSize=" + limits[0] + "\nmaxShrinkFactor=" + limits[1] + "\n");
        } catch (IOException e) {
            Log.w(TAG, "Could not install the texture optimizer", e);
        }
    }

    /** Earlier builds kept a downscaled copy of the pack (aw_X_mobile.zip); the mod replaces it. */
    private static void removeOldMobileCopies(File instance, JSONObject state) {
        File[] files = new File(instance, "resourcepacks").listFiles();
        if (files != null) for (File f : files) {
            if (f.getName().endsWith("_mobile.zip") || f.getName().endsWith("_mobile.zip.part")) //noinspection ResultOfMethodCallIgnored
                f.delete();
        }
        java.util.Iterator<String> keys = state.keys();
        List<String> old = new ArrayList<>();
        while (keys.hasNext()) {
            String k = keys.next();
            if (k.startsWith("rp_mobile_")) old.add(k);
        }
        for (String k : old) state.remove(k);
    }

    /**
     * Server list for the game: the addresses the PC launcher gets from the API plus
     * mc.atlantworld.com, with the one that answers fastest from this phone first.
     */
    private static List<String[]> pickServers() {
        List<String[]> servers = new ArrayList<>();
        List<String[]> api = AtlantWorldApi.fetchServers();
        for (String[] s : SERVERS) servers.add(s.clone());
        if (api != null) {
            for (String[] s : api) {
                boolean known = false;
                for (String[] have : servers) if (have[1].equalsIgnoreCase(s[1])) known = true;
                if (!known) servers.add(s);
            }
        }
        if (!LauncherPreferences.DEFAULT_PREF.getBoolean(PREF_AUTO_SERVER, true)) return servers;
        final long[] ping = new long[servers.size()];
        Thread[] threads = new Thread[servers.size()];
        for (int i = 0; i < servers.size(); i++) {
            final int n = i;
            threads[i] = new Thread(() -> ping[n] = AtlantWorldApi.measureLatency(servers.get(n)[1]));
            threads[i].start();
        }
        for (Thread t : threads) {
            try { t.join(6000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        }
        Integer[] order = new Integer[servers.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        // Reachable first, then by ping; the original order breaks ties.
        java.util.Arrays.sort(order, (a, b) -> {
            long pa = ping[a] < 0 ? Long.MAX_VALUE : ping[a], pb = ping[b] < 0 ? Long.MAX_VALUE : ping[b];
            return pa != pb ? Long.compare(pa, pb) : Integer.compare(a, b);
        });
        List<String[]> sorted = new ArrayList<>();
        for (int i = 0; i < order.length; i++) {
            String[] s = servers.get(order[i]);
            long p = ping[order[i]];
            String name = i == 0 && p >= 0 ? "AtlantWorld ★ лучший пинг (" + p + " мс)"
                    : s[0] + (p >= 0 ? " (" + p + " мс)" : "");
            sorted.add(new String[]{name, s[1]});
        }
        Log.i(TAG, "Servers by ping: " + java.util.Arrays.toString(ping));
        return sorted;
    }

    /** Writes an uncompressed NBT servers.dat with the AtlantWorld addresses and logo. */
    private static void writeServers(Context context, File target) {
        String icon = null;
        try (InputStream in = context.getAssets().open("atlantworld_icon64.png")) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bytes.write(buf, 0, n);
            icon = android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP);
        } catch (IOException e) {
            Log.w(TAG, "No server icon", e);
        }
        try (java.io.DataOutputStream out = new java.io.DataOutputStream(new FileOutputStream(target))) {
            out.writeByte(10);
            out.writeUTF("");
            out.writeByte(9);
            out.writeUTF("servers");
            out.writeByte(10);
            List<String[]> servers = pickServers();
            out.writeInt(servers.size());
            for (String[] server : servers) {
                out.writeByte(8); out.writeUTF("name"); out.writeUTF(server[0]);
                out.writeByte(8); out.writeUTF("ip"); out.writeUTF(server[1]);
                if (icon != null) { out.writeByte(8); out.writeUTF("icon"); out.writeUTF(icon); }
                out.writeByte(1); out.writeUTF("hidden"); out.writeByte(0);
                // "Server resource packs: enabled", so the server's pack downloads on join without a prompt
                // even when the local copy could not be loaded.
                out.writeByte(1); out.writeUTF("acceptTextures"); out.writeByte(1);
                out.writeByte(0);
            }
            out.writeByte(0);
        } catch (IOException e) {
            Log.w(TAG, "Could not write servers.dat", e);
        }
    }

    private static void writeProfile(String versionId, String scheme) {
        LauncherProfiles.load();
        MinecraftProfile profile = LauncherProfiles.mainProfileJson.profiles.get(PROFILE_KEY);
        if (profile == null) profile = new MinecraftProfile();
        profile.icon = "atlantworld";
        // Drop copies left by older builds, they all point at the same instance folder.
        java.util.Iterator<java.util.Map.Entry<String, MinecraftProfile>> it =
                LauncherProfiles.mainProfileJson.profiles.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<String, MinecraftProfile> e = it.next();
            if (!PROFILE_KEY.equals(e.getKey()) && ("./" + INSTANCE_DIR).equals(e.getValue().gameDir)) it.remove();
        }
        for (MinecraftProfile other : LauncherProfiles.mainProfileJson.profiles.values()) {
            if ("1.7.10".equals(other.lastVersionId) && "Default".equals(other.name)) {
                other.name = "Minecraft 1.21.11";
                other.lastVersionId = "1.21.11";
            }
        }
        // Only swap between our two layouts, a layout the player picked stays.
        if (profile.controlFile == null || CONTROL_FILE.equals(profile.controlFile)
                || CONTROL_FILE_TC.equals(profile.controlFile) || CONTROL_FILE_CLASSIC.equals(profile.controlFile)) {
            profile.controlFile = SCHEME_TOUCH.equals(scheme) ? CONTROL_FILE_TC
                    : SCHEME_CLASSIC.equals(scheme) ? CONTROL_FILE_CLASSIC : CONTROL_FILE;
        }
        profile.name = "AtlantWorld";
        profile.gameDir = "./" + INSTANCE_DIR;
        profile.lastVersionId = versionId;
        LauncherProfiles.mainProfileJson.profiles.put(PROFILE_KEY, profile);
        LauncherProfiles.write();
        LauncherPreferences.DEFAULT_PREF.edit()
                .putString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, PROFILE_KEY)
                .apply();
    }

    /** Compares dotted numeric versions such as 0.19.3 and 0.19.5. */
    static int compareVersions(String a, String b) {
        String[] x = a.split("[.+-]"), y = b.split("[.+-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? parseIntSafe(x[i]) : 0, q = i < y.length ? parseIntSafe(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    private static int parseIntSafe(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    private static boolean modsPresent(File instance, JSONObject state) {
        JSONArray mods = state.optJSONArray("mods");
        if (mods == null || mods.length() == 0) return false;
        for (int i = 0; i < mods.length(); i++) {
            if (!new File(instance, "mods/" + mods.optString(i)).isFile()) return false;
        }
        return true;
    }

    private static boolean isRisky(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        for (String bad : RISKY_MODS) if (lower.contains(bad)) return true;
        return false;
    }

    private static JSONArray installMods(File zip, File modsDir, JSONArray previous, boolean allowRisky) throws IOException {
        FileUtils.ensureDirectory(modsDir);
        if (previous != null) {
            for (int i = 0; i < previous.length(); i++) {
                //noinspection ResultOfMethodCallIgnored
                new File(modsDir, previous.optString(i)).delete();
            }
        }
        JSONArray installed = new JSONArray();
        ZipFile zf = new ZipFile(zip);
        try {
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = new File(entry.getName()).getName();
                if (!name.endsWith(".jar")) continue;
                if (!allowRisky && isRisky(name)) {
                    Log.i(TAG, "Skipping " + name + " on mobile");
                    continue;
                }
                copyEntry(zf, entry, new File(modsDir, name));
                installed.put(name);
            }
        } finally {
            zf.close();
        }
        return installed;
    }

    private static void unzip(File zip, File target, boolean overwrite) throws IOException {
        FileUtils.ensureDirectory(target);
        String root = target.getCanonicalPath() + File.separator;
        ZipFile zf = new ZipFile(zip);
        try {
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                File out = new File(target, entry.getName());
                if (!out.getCanonicalPath().startsWith(root)) throw new IOException("Bad zip entry " + entry.getName());
                if (entry.isDirectory()) {
                    FileUtils.ensureDirectory(out);
                    continue;
                }
                if (!overwrite && out.exists()) continue;
                copyEntry(zf, entry, out);
            }
        } finally {
            zf.close();
        }
    }

    private static void copyEntry(ZipFile zf, ZipEntry entry, File out) throws IOException {
        FileUtils.ensureParentDirectory(out);
        try (InputStream in = zf.getInputStream(entry); FileOutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) os.write(buf, 0, n);
        }
    }

    static String sha256(File file) throws IOException {
        return digest(file, "SHA-256");
    }

    private static String digest(File file, String algorithm) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance(algorithm);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static void progress(int pct, int res, Object... args) {
        ProgressKeeper.submitProgress(ProgressLayout.INSTALL_MODPACK, pct, res, args);
    }
}

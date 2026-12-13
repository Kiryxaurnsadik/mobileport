package net.kdt.pojavlaunch.atlantworld;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.util.Log;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.utils.DownloadUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * All launcher pictures (news, addon icons) go through here to save mobile data:
 * <ul>
 *   <li>each picture is downloaded once and kept on disk (cache/aw_images, about 25 MB at most),
 *   so the next launch shows it without traffic;</li>
 *   <li>Discord pictures come as small WebP previews from the media proxy;</li>
 *   <li>data saver mode (on mobile data by default, or always/never in settings) uses even
 *   smaller previews and only loads big pictures when the player taps them.</li>
 * </ul>
 */
public final class AwImages {
    private static final String TAG = "AwImages";
    public static final String PREF_DATA_SAVER = "atlantworld_data_saver";
    private static final long DISK_LIMIT = 25L * 1024 * 1024;

    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private static final Set<String> FAILED = Collections.synchronizedSet(new HashSet<>());
    private static volatile boolean sTrimmed;

    private AwImages() {}

    /** "auto" (default): save data on metered networks (mobile data, hotspot); "on"; "off". */
    public static boolean isDataSaver(Context context) {
        String mode = LauncherPreferences.DEFAULT_PREF.getString(PREF_DATA_SAVER, "auto");
        if ("on".equals(mode)) return true;
        if ("off".equals(mode)) return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            return cm != null && cm.isActiveNetworkMetered();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Preview width for list pictures: smaller in data saver mode. */
    public static int listWidth(Context context) {
        return isDataSaver(context) ? 320 : 480;
    }

    @Nullable
    public static Bitmap cached(String url) {
        return url == null ? null : MEMORY.get(cacheKey(url));
    }

    public static boolean isOnDisk(Context context, String url) {
        return url != null && file(context, url).isFile();
    }

    public interface Callback { void done(@Nullable Bitmap bitmap); }

    /**
     * Shows the picture in the view: from memory, from disk, or downloaded (and kept on disk).
     * With {@code allowNetwork} false only cached pictures are shown and the callback gets null.
     */
    public static void load(ImageView view, String url, int maxWidth, boolean allowNetwork, @Nullable Callback callback) {
        view.setTag(url);
        Bitmap mem = cached(url);
        if (mem != null) {
            view.setImageBitmap(mem);
            if (callback != null) callback.done(mem);
            return;
        }
        view.setImageDrawable(null);
        if (url == null || FAILED.contains(url)) {
            if (callback != null) callback.done(null);
            return;
        }
        Context app = view.getContext().getApplicationContext();
        PojavApplication.sExecutorService.execute(() -> {
            Bitmap bitmap = fetch(app, url, maxWidth, allowNetwork);
            Tools.runOnUiThread(() -> {
                if (!url.equals(view.getTag())) return; // the row was reused for another item
                if (bitmap != null) view.setImageBitmap(bitmap);
                if (callback != null) callback.done(bitmap);
            });
        });
    }

    @Nullable
    private static Bitmap fetch(Context context, String url, int maxWidth, boolean allowNetwork) {
        trimOnce(context);
        File file = file(context, url);
        try {
            byte[] data = null;
            if (file.isFile()) {
                data = readAll(file);
                //noinspection ResultOfMethodCallIgnored
                file.setLastModified(System.currentTimeMillis()); // LRU on disk
            } else if (allowNetwork) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                DownloadUtils.download(url, bytes);
                data = bytes.toByteArray();
                File tmp = new File(file.getPath() + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(data);
                }
                //noinspection ResultOfMethodCallIgnored
                tmp.renameTo(file);
            }
            if (data == null) return null;
            Bitmap bitmap = decode(data, maxWidth);
            if (bitmap != null) MEMORY.put(cacheKey(url), bitmap);
            else FAILED.add(url);
            return bitmap;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "Picture failed: " + e);
            if (allowNetwork) FAILED.add(url);
            return null;
        }
    }

    private static Bitmap decode(byte[] data, int maxWidth) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        int sample = 1;
        while (opts.outWidth / (sample * 2) >= maxWidth) sample *= 2;
        opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.RGB_565; // half the memory, fine for photos
        return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    }

    private static byte[] readAll(File file) throws IOException {
        byte[] data = new byte[(int) file.length()];
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(file))) {
            in.readFully(data);
        }
        return data;
    }

    private static File dir(Context context) {
        File dir = new File(context.getCacheDir(), "aw_images");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    /** Discord links carry signatures (ex, is, hm) that change daily; the picture itself does not. */
    static String cacheKey(String url) {
        return url.replaceAll("(?<=[?&])(ex|is|hm)=[^&]*&?", "");
    }

    private static File file(Context context, String url) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-1").digest(cacheKey(url).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return new File(dir(context), sb.toString());
        } catch (Exception e) {
            return new File(dir(context), Integer.toHexString(url.hashCode()));
        }
    }

    /** Keeps the disk cache under the limit, oldest pictures go first. Once per app start. */
    private static void trimOnce(Context context) {
        if (sTrimmed) return;
        sTrimmed = true;
        File[] files = dir(context).listFiles();
        if (files == null) return;
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        long total = 0;
        for (File f : files) {
            total += f.length();
            //noinspection ResultOfMethodCallIgnored
            if (total > DISK_LIMIT) f.delete();
        }
    }
}

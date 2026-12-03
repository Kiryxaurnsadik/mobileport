package net.kdt.pojavlaunch.atlantworld;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Builds a phone-friendly copy of a resource pack: large world textures (blocks, items, the
 * server's custom models, entities) are scaled down by powers of two so the texture atlases the
 * game stitches at start are several times smaller. On the AtlantWorld pack, a 128 px limit cuts
 * the texture pixels from about 65 to 26 million, a 64 px limit to 13 million.
 *
 * Left untouched: GUI, fonts and any picture a font uses (custom HUD), colour maps, and every
 * non-texture file. Models use 0..16 UV coordinates, so a smaller texture maps the same way.
 * Animated textures are scaled by frame width; ones whose .mcmeta sets frame sizes in pixels stay.
 */
public final class MobilePackOptimizer {
    private static final String TAG = "AWPackOptimizer";
    private static final Pattern SKIP_DIRS = Pattern.compile(
            ".*/textures/(gui|font|colormap|misc|environment|map|effect|trims)/.*");
    private static final Pattern FONT_FILE = Pattern.compile("\"file\"\\s*:\\s*\"([^\"]+\\.png)\"");

    public interface Progress {
        void onProgress(int done, int total);
    }

    private MobilePackOptimizer() {}

    /** @return how many textures were scaled down */
    public static int optimize(File source, File target, int maxSize, Progress progress) throws IOException {
        File tmp = new File(target.getPath() + ".part");
        int scaled = 0;
        try (ZipFile in = new ZipFile(source);
             ZipOutputStream out = new ZipOutputStream(new FileOutputStream(tmp))) {
            out.setLevel(Deflater.BEST_SPEED);
            Set<String> names = new HashSet<>();
            for (Enumeration<? extends ZipEntry> en = in.entries(); en.hasMoreElements(); ) names.add(en.nextElement().getName());
            Set<String> fontPictures = findFontPictures(in, names);

            int total = names.size(), done = 0;
            Set<String> written = new HashSet<>();
            for (Enumeration<? extends ZipEntry> en = in.entries(); en.hasMoreElements(); ) {
                ZipEntry entry = en.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || !written.add(name)) continue;
                byte[] data = readAll(in, entry);
                byte[] result = data;
                if (name.endsWith(".png") && name.contains("/textures/") && !SKIP_DIRS.matcher(name).matches()
                        && !fontPictures.contains(name)) {
                    boolean animated = names.contains(name + ".mcmeta");
                    int factor = animated && hasExplicitFrameSize(in, name + ".mcmeta") ? 1
                            : factorFor(data, animated, maxSize);
                    if (factor > 1) {
                        byte[] small = downscale(data, factor);
                        if (small != null) {
                            result = small;
                            scaled++;
                        }
                    }
                }
                ZipEntry copy = new ZipEntry(name);
                copy.setTime(entry.getTime());
                out.putNextEntry(copy);
                out.write(result);
                out.closeEntry();
                if (progress != null && (++done % 200 == 0)) progress.onProgress(done, total);
            }
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw e instanceof IOException ? (IOException) e : new IOException(e);
        }
        //noinspection ResultOfMethodCallIgnored
        target.delete();
        if (!tmp.renameTo(target)) throw new IOException("Could not save " + target.getName());
        Log.i(TAG, "Scaled " + scaled + " textures, limit " + maxSize + " px");
        return scaled;
    }

    private static int factorFor(byte[] png, boolean animated, int maxSize) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(png, 0, png.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return 1;
        int edge = animated ? o.outWidth : Math.max(o.outWidth, o.outHeight);
        int factor = 1;
        while (edge / factor > maxSize && o.outWidth / (factor * 2) >= 16 && o.outHeight / (factor * 2) >= 1) factor *= 2;
        // Keep animation strips whole: the height must stay a multiple of the new frame width.
        if (animated && factor > 1 && (o.outHeight / factor) % (o.outWidth / factor) != 0) return 1;
        return factor;
    }

    private static byte[] downscale(byte[] png, int factor) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inPremultiplied = false;
        Bitmap src = BitmapFactory.decodeByteArray(png, 0, png.length, o);
        if (src == null) return null;
        try {
            Bitmap dst = Bitmap.createScaledBitmap(src, src.getWidth() / factor, src.getHeight() / factor, true);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(png.length / 2 + 64);
            boolean ok = dst.compress(Bitmap.CompressFormat.PNG, 100, bytes);
            if (dst != src) dst.recycle();
            return ok ? bytes.toByteArray() : null;
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "Kept a texture at full size", e);
            return null;
        } finally {
            src.recycle();
        }
    }

    /** Pictures used by font providers, as zip paths in every overlay folder. */
    private static Set<String> findFontPictures(ZipFile zip, Set<String> names) {
        Set<String> result = new HashSet<>();
        for (String name : names) {
            if (!name.endsWith(".json") || !name.contains("/font/")) continue;
            try {
                String json = new String(readAll(zip, zip.getEntry(name)), StandardCharsets.UTF_8);
                Matcher m = FONT_FILE.matcher(json);
                while (m.find()) {
                    String id = m.group(1);
                    int colon = id.indexOf(':');
                    String ns = colon < 0 ? "minecraft" : id.substring(0, colon);
                    String path = colon < 0 ? id : id.substring(colon + 1);
                    String suffix = "assets/" + ns + "/textures/" + path;
                    for (String n : names) if (n.endsWith(suffix)) result.add(n);
                }
            } catch (IOException | RuntimeException ignored) {}
        }
        return result;
    }

    /** True when an animation .mcmeta sets frame sizes in pixels, those textures are kept as is. */
    static boolean hasExplicitFrameSize(ZipFile zip, String metaName) {
        ZipEntry e = zip.getEntry(metaName);
        if (e == null) return false;
        try {
            JSONObject anim = new JSONObject(new String(readAll(zip, e), StandardCharsets.UTF_8)).optJSONObject("animation");
            return anim != null && (anim.has("width") || anim.has("height"));
        } catch (IOException | JSONException ex) {
            return true;
        }
    }

    private static byte[] readAll(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream is = zip.getInputStream(entry)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(8192);
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) != -1) bytes.write(buf, 0, n);
            return bytes.toByteArray();
        }
    }
}

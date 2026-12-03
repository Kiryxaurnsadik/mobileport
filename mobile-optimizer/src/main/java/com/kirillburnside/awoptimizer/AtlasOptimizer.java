package com.kirillburnside.awoptimizer;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceMetadata;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Loads atlas sprites like vanilla, then shrinks frames larger than the limit by a power of two
 * with an alpha-aware box filter. Every sprite keeps its name and UV square, so models map the
 * same way; animations keep their frame grid. Works for any pack, including the one the server
 * sends on join, because it runs inside the game's own atlas building.
 *
 * Config: config/aw-mobile-optimizer.properties, maxSpriteSize = 128 (0 turns it off),
 * maxShrinkFactor = 4 (largest shrink per side).
 */
public final class AtlasOptimizer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Properties CONFIG = readConfig();
    private static final int MAX = intProp("maxSpriteSize", 128);
    /** Never shrink a sprite more than this many times per side, so big shared sheets stay readable. */
    private static final int MAX_FACTOR = Math.max(1, intProp("maxShrinkFactor", 4));
    private static final AtomicInteger SHRUNK = new AtomicInteger();
    private static final AtomicLong SAVED = new AtomicLong();

    private AtlasOptimizer() {}

    public static SpriteResourceLoader wrap(Identifier atlas, Set<MetadataSectionType<?>> sections, SpriteResourceLoader vanilla) {
        String path = atlas.getPath();
        // Interface pictures use nine-slice sizes in pixels and must stay sharp.
        if (MAX <= 0 || path.contains("gui") || path.contains("mob_effects") || path.contains("map_decorations")) return vanilla;
        LOGGER.info("[AW Optimizer] atlas {}: sprites over {} px are shrunk, at most {}x", atlas, MAX, MAX_FACTOR);
        return (id, resource) -> load(id, resource, sections, vanilla);
    }

    private static SpriteContents load(Identifier id, Resource resource, Set<MetadataSectionType<?>> sections, SpriteResourceLoader vanilla) {
        Optional<AnimationMetadataSection> animation;
        Optional<TextureMetadataSection> texture;
        List<MetadataSectionType.WithValue<?>> extra;
        try {
            ResourceMetadata meta = resource.metadata();
            animation = meta.getSection(AnimationMetadataSection.TYPE);
            texture = meta.getSection(TextureMetadataSection.TYPE);
            extra = meta.getTypedSections(sections);
        } catch (Exception e) {
            return vanilla.loadSprite(id, resource); // let vanilla report it
        }
        NativeImage image;
        try (InputStream in = resource.open()) {
            image = NativeImage.read(in);
        } catch (IOException e) {
            return vanilla.loadSprite(id, resource);
        }
        int w = image.getWidth(), h = image.getHeight();
        FrameSize frame = animation.isPresent() ? animation.get().calculateFrameSize(w, h) : new FrameSize(w, h);
        if (frame.width() <= 0 || frame.height() <= 0 || w % frame.width() != 0 || h % frame.height() != 0) {
            image.close();
            return vanilla.loadSprite(id, resource);
        }
        boolean animated = animation.isPresent() && (frame.width() != w || frame.height() != h);
        int factor = 1;
        if (animated) {
            // Animation strips keep a whole number of frames: halve only while the frame divides.
            while (Math.max(frame.width(), frame.height()) / factor > MAX
                    && frame.width() % (factor * 2) == 0 && frame.height() % (factor * 2) == 0
                    && frame.width() / (factor * 2) >= 16 && factor * 2 <= MAX_FACTOR) {
                factor *= 2;
            }
        } else {
            // Single pictures may have any size (the server pack has 4096x3327 ones): UVs are
            // relative to the sprite, so the picture can be resampled to any smaller size.
            while (Math.max(w, h) / factor > MAX && Math.min(w, h) / (factor * 2) >= 16 && factor * 2 <= MAX_FACTOR) factor *= 2;
        }
        if (factor > 1 && image.format() == NativeImage.Format.RGBA) {
            int nw = Math.max(1, Math.round(w / (float) factor)), nh = Math.max(1, Math.round(h / (float) factor));
            NativeImage small = shrink(image, nw, nh);
            if (small != null) {
                SAVED.addAndGet((long) w * h - (long) nw * nh);
                if (SHRUNK.incrementAndGet() % 250 == 0) {
                    LOGGER.info("[AW Optimizer] {} sprites shrunk, {} M pixels saved", SHRUNK.get(), SAVED.get() / 1_000_000);
                }
                image.close();
                image = small;
                frame = animated ? new FrameSize(frame.width() / factor, frame.height() / factor) : new FrameSize(nw, nh);
            }
        } else if (Math.max(frame.width(), frame.height()) > 1024) {
            LOGGER.warn("[AW Optimizer] kept large sprite {} {}x{} (frame {}x{})", id, w, h, frame.width(), frame.height());
        }
        return new SpriteContents(id, frame, image, animation, extra, texture);
    }

    /** Area filter weighted by alpha, so transparent pixels do not darken edges; cutout stays cutout. */
    private static NativeImage shrink(NativeImage src, int w, int h) {
        int sw = src.getWidth(), sh = src.getHeight();
        NativeImage dst = new NativeImage(NativeImage.Format.RGBA, w, h, false);
        boolean binaryAlpha = true;
        for (int y = 0; y < sh && binaryAlpha; y++) {
            for (int x = 0; x < sw; x++) {
                int a = (src.getPixel(x, y) >>> 24);
                if (a != 0 && a != 255) { binaryAlpha = false; break; }
            }
        }
        for (int y = 0; y < h; y++) {
            int y0 = (int) ((long) y * sh / h), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * sh / h));
            for (int x = 0; x < w; x++) {
                int x0 = (int) ((long) x * sw / w), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * sw / w));
                long r = 0, g = 0, b = 0, a = 0;
                for (int sy = y0; sy < y1; sy++) {
                    for (int sx = x0; sx < x1; sx++) {
                        int p = src.getPixel(sx, sy);
                        int pa = p >>> 24;
                        a += pa;
                        r += (long) (p & 0xFF) * pa;
                        g += (long) ((p >>> 8) & 0xFF) * pa;
                        b += (long) ((p >>> 16) & 0xFF) * pa;
                    }
                }
                int area = (y1 - y0) * (x1 - x0);
                int cr = 0, cg = 0, cb = 0;
                if (a > 0) {
                    cr = (int) (r / a);
                    cg = (int) (g / a);
                    cb = (int) (b / a);
                }
                int outA = (int) (a / area);
                if (binaryAlpha) outA = outA >= 128 ? 255 : 0;
                dst.setPixel(x, y, (outA << 24) | (cb << 16) | (cg << 8) | cr);
            }
        }
        return dst;
    }

    private static Properties readConfig() {
        Path file = Path.of("config", "aw-mobile-optimizer.properties");
        Properties p = new Properties();
        try {
            if (Files.isRegularFile(file)) {
                try (Reader r = Files.newBufferedReader(file)) { p.load(r); }
            } else {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "# Largest sprite side in pixels before shrinking; 0 turns the optimizer off\n"
                        + "maxSpriteSize=128\n# Largest shrink per side (2, 4, 8)\nmaxShrinkFactor=4\n");
            }
        } catch (IOException e) {
            LOGGER.warn("[AW Optimizer] config not readable, using defaults", e);
        }
        return p;
    }

    private static int intProp(String key, int fallback) {
        try {
            return Integer.parseInt(CONFIG.getProperty(key, String.valueOf(fallback)).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}

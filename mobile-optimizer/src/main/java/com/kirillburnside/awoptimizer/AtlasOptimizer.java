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
 * Config: config/aw-mobile-optimizer.properties, maxSpriteSize = 128 (0 turns it off).
 */
public final class AtlasOptimizer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX = readLimit();
    private static final AtomicInteger SHRUNK = new AtomicInteger();
    private static final AtomicLong SAVED = new AtomicLong();

    private AtlasOptimizer() {}

    public static SpriteResourceLoader wrap(Identifier atlas, Set<MetadataSectionType<?>> sections, SpriteResourceLoader vanilla) {
        String path = atlas.getPath();
        // Interface pictures use nine-slice sizes in pixels and must stay sharp.
        if (MAX <= 0 || path.contains("gui") || path.contains("mob_effects") || path.contains("map_decorations")) return vanilla;
        LOGGER.info("[AW Optimizer] atlas {}: sprites over {} px are shrunk", atlas, MAX);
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
        int factor = 1;
        while (Math.max(frame.width(), frame.height()) / factor > MAX
                && frame.width() % (factor * 2) == 0 && frame.height() % (factor * 2) == 0
                && frame.width() / (factor * 2) >= 16 && frame.height() / (factor * 2) >= 1) {
            factor *= 2;
        }
        if (factor > 1 && image.format() == NativeImage.Format.RGBA) {
            NativeImage small = shrink(image, factor);
            if (small != null) {
                SAVED.addAndGet((long) w * h - (long) small.getWidth() * small.getHeight());
                if (SHRUNK.incrementAndGet() % 250 == 0) {
                    LOGGER.info("[AW Optimizer] {} sprites shrunk, {} M pixels saved", SHRUNK.get(), SAVED.get() / 1_000_000);
                }
                image.close();
                image = small;
                frame = new FrameSize(frame.width() / factor, frame.height() / factor);
            }
        }
        return new SpriteContents(id, frame, image, animation, extra, texture);
    }

    /** Box filter weighted by alpha, so transparent pixels do not darken edges; cutout stays cutout. */
    private static NativeImage shrink(NativeImage src, int f) {
        int w = src.getWidth() / f, h = src.getHeight() / f;
        NativeImage dst = new NativeImage(NativeImage.Format.RGBA, w, h, false);
        int area = f * f;
        boolean binaryAlpha = true;
        for (int y = 0; y < src.getHeight() && binaryAlpha; y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                int a = (src.getPixel(x, y) >>> 24);
                if (a != 0 && a != 255) { binaryAlpha = false; break; }
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                long r = 0, g = 0, b = 0, a = 0;
                for (int dy = 0; dy < f; dy++) {
                    for (int dx = 0; dx < f; dx++) {
                        int p = src.getPixel(x * f + dx, y * f + dy);
                        int pa = p >>> 24;
                        a += pa;
                        r += (long) (p & 0xFF) * pa;
                        g += (long) ((p >>> 8) & 0xFF) * pa;
                        b += (long) ((p >>> 16) & 0xFF) * pa;
                    }
                }
                int outA;
                int cr = 0, cg = 0, cb = 0;
                if (a > 0) {
                    cr = (int) (r / a);
                    cg = (int) (g / a);
                    cb = (int) (b / a);
                }
                outA = (int) (a / area);
                if (binaryAlpha) outA = outA >= 128 ? 255 : 0;
                dst.setPixel(x, y, (outA << 24) | (cb << 16) | (cg << 8) | cr);
            }
        }
        return dst;
    }

    private static int readLimit() {
        Path file = Path.of("config", "aw-mobile-optimizer.properties");
        Properties p = new Properties();
        try {
            if (Files.isRegularFile(file)) {
                try (Reader r = Files.newBufferedReader(file)) { p.load(r); }
            } else {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "# Largest sprite side in pixels before shrinking; 0 turns the optimizer off\nmaxSpriteSize=128\n");
            }
        } catch (IOException e) {
            LOGGER.warn("[AW Optimizer] config not readable, using 128", e);
        }
        try {
            return Integer.parseInt(p.getProperty("maxSpriteSize", "128").trim());
        } catch (NumberFormatException e) {
            return 128;
        }
    }
}

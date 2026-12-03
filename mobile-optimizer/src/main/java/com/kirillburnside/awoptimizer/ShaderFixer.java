package com.kirillburnside.awoptimizer;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Makes desktop GLSL from resource packs compile on phones (OpenGL ES through MobileGlues/ANGLE).
 *
 * Packs may declare lookup tables as uniforms with an initializer, e.g.
 * {@code uniform int TABLE[242] = int[242](...);}. Desktop drivers accept that, OpenGL ES does not
 * (uniforms cannot be initialised there), the table is lost and the shader fails, which stops the
 * resource reload and leaves a black screen. The game never sets such uniforms, so they are
 * constants: they are rewritten as {@code const}, which means the same on every driver.
 */
public final class ShaderFixer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern UNIFORM_WITH_VALUE = Pattern.compile(
            "\\buniform\\s+((?:(?:lowp|mediump|highp)\\s+)?\\w+\\s+\\w+\\s*(?:\\[\\s*\\w*\\s*\\])?\\s*=)");
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();

    private ShaderFixer() {}

    public static String fix(Identifier id, String source) {
        if (!source.contains("uniform")) return source;
        Matcher m = UNIFORM_WITH_VALUE.matcher(source);
        if (!m.find()) return source;
        String fixed = m.replaceAll("const $1");
        if (LOGGED.add(id.toString())) LOGGER.info("[AW Optimizer] shader {}: uniform tables made const for OpenGL ES", id);
        return fixed;
    }
}

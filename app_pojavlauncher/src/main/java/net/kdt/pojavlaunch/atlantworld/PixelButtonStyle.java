package net.kdt.pojavlaunch.atlantworld;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.HashMap;
import java.util.Map;

/**
 * AtlantWorld pixel-art touch buttons: a translucent grey tile with a dark outline, cut corners
 * and a darker bottom edge, with a 12x12 pixel icon. Drawn with rectangles, so it stays sharp at
 * any button size and on any screen density (phones, tablets, Chromebooks).
 *
 * A control whose name starts with "@" shows the icon of that name ("@jump"); one that starts
 * with "#" shows the rest of the name as text on the same tile ("#Закрыть").
 * All artwork is original to this project.
 */
public final class PixelButtonStyle {
    private static final int OUTLINE = 0xE6262A30;
    private static final int BODY = 0x8CA7ADB5;
    private static final int BODY_PRESSED = 0xB0CDD3DA;
    private static final int HIGHLIGHT = 0x66FFFFFF;
    private static final int EDGE = 0xB0545A63;
    private static final int GLYPH = 0xF0262A30;
    private static final int ACCENT_BODY = 0xD8F97316;
    private static final int ACCENT_PRESSED = 0xF0FB9A55;
    private static final int ACCENT_EDGE = 0xD8A84A0B;
    private static final int ACCENT_GLYPH = 0xFFFFFFFF;

    private static final Map<String, boolean[][]> ICONS = new HashMap<>();
    private final Paint mPaint = new Paint();

    public static boolean isStyled(String name) {
        return name != null && name.length() > 1 && (name.charAt(0) == '@' || name.charAt(0) == '#');
    }

    /** Text the TextView should show for a control name. */
    public static String label(String name) {
        if (!isStyled(name)) return name;
        return name.charAt(0) == '@' ? "" : name.substring(1);
    }

    public static int textColor(boolean accent) {
        return accent ? ACCENT_GLYPH : GLYPH;
    }

    /** Orange tile for buttons whose layout colour is orange (F, Команды). */
    public static boolean isAccent(int bgColor) {
        int r = (bgColor >> 16) & 0xFF, g = (bgColor >> 8) & 0xFF, b = bgColor & 0xFF;
        return r > 200 && g > 80 && g < 160 && b < 80;
    }

    public void draw(Canvas c, int w, int h, String name, boolean pressed, boolean accent) {
        int u = Math.max(1, Math.round(Math.min(w, h) / 22f));
        int edge = pressed ? u : 2 * u;
        // Outline with cut corners
        fill(c, u, 0, w - u, h, OUTLINE);
        fill(c, 0, u, w, h - u, OUTLINE);
        // Body
        int top = u + (pressed ? u : 0);
        fill(c, u, top, w - u, h - u, accent ? (pressed ? ACCENT_PRESSED : ACCENT_BODY) : (pressed ? BODY_PRESSED : BODY));
        fill(c, u, top, w - u, top + u, HIGHLIGHT);
        fill(c, u, h - u - edge, w - u, h - u, accent ? ACCENT_EDGE : EDGE);

        if (name == null || name.isEmpty() || name.charAt(0) != '@') return;
        boolean[][] icon = icon(name.substring(1));
        if (icon == null) return;
        int area = Math.min(w - 4 * u, h - 3 * u - edge);
        int g = Math.max(1, area / 14);
        int size = 12 * g;
        int x0 = (w - size) / 2;
        int y0 = top + (h - u - edge - top - size) / 2;
        mPaint.setColor(accent ? ACCENT_GLYPH : GLYPH);
        for (int y = 0; y < 12; y++) {
            for (int x = 0; x < 12; x++) {
                if (icon[y][x]) c.drawRect(x0 + x * g, y0 + y * g, x0 + (x + 1) * g, y0 + (y + 1) * g, mPaint);
            }
        }
    }

    private void fill(Canvas c, int l, int t, int r, int b, int color) {
        if (r <= l || b <= t) return;
        mPaint.setColor(color);
        c.drawRect(l, t, r, b, mPaint);
    }

    static synchronized boolean[][] icon(String id) {
        if (ICONS.isEmpty()) buildIcons();
        return ICONS.get(id);
    }

    private static void buildIcons() {
        String[] up = {
                "............",
                ".....##.....",
                "....####....",
                "...######...",
                "..########..",
                ".##########.",
                "....####....",
                "....####....",
                "....####....",
                "....####....",
                "....####....",
                "............"};
        String[] sneak = {
                "....####....",
                "....####....",
                "....####....",
                ".##########.",
                "..########..",
                "...######...",
                "....####....",
                ".....##.....",
                "............",
                ".##########.",
                ".##########.",
                "............"};
        put("up", up);
        put("down", flipV(up));
        put("left", transpose(up));
        put("right", flipH(transpose(up)));
        put("sneak", sneak);
        put("jump", flipV(sneak));
        put("sprint", new String[]{
                "............",
                ".##...##....",
                "..##...##...",
                "...##...##..",
                "....##...##.",
                ".....##...##",
                ".....##...##",
                "....##...##.",
                "...##...##..",
                "..##...##...",
                ".##...##....",
                "............"});
        put("attack", new String[]{
                "..........##",
                ".........###",
                "........###.",
                ".......###..",
                "......###...",
                ".#...###....",
                ".##.###.....",
                "..####......",
                "...##.......",
                "..####......",
                ".##..##.....",
                "##.........."});
        put("use", new String[]{
                "............",
                "....####....",
                "..##....##..",
                "..#......#..",
                ".#...##...#.",
                ".#..####..#.",
                ".#..####..#.",
                ".#...##...#.",
                "..#......#..",
                "..##....##..",
                "....####....",
                "............"});
        put("emote", new String[]{
                "..########..",
                ".#........#.",
                "#..##..##..#",
                "#..##..##..#",
                "#..........#",
                "#..........#",
                "#.#......#.#",
                "#..#....#..#",
                "#...####...#",
                ".#........#.",
                "..########..",
                "............"});
        put("chat", new String[]{
                "............",
                ".##########.",
                "############",
                "##........##",
                "############",
                "##......####",
                "############",
                ".##########.",
                "..###.......",
                "..##........",
                "..#.........",
                "............"});
        put("pause", new String[]{
                "............",
                "..###..###..",
                "..###..###..",
                "..###..###..",
                "..###..###..",
                "..###..###..",
                "..###..###..",
                "..###..###..",
                "..###..###..",
                "..###..###..",
                "..###..###..",
                "............"});
        put("inventory", new String[]{
                "............",
                "............",
                "............",
                "............",
                "............",
                ".##..##..##.",
                ".##..##..##.",
                "............",
                "............",
                "............",
                "............",
                "............"});
        String[] mic = {
                "....####....",
                "...######...",
                "...######...",
                "...######...",
                "...######...",
                ".#.######.#.",
                ".#..####..#.",
                "..#......#..",
                "...######...",
                ".....##.....",
                "...######...",
                "............"};
        put("mic", mic);
        boolean[][] mute = parse(mic);
        for (int i = 0; i < 12; i++) {
            mute[i][i] = true;
            if (i + 1 < 12) mute[i][i + 1] = false;
            if (i > 0) mute[i][i - 1] = false;
        }
        ICONS.put("mute", mute);
        put("player", new String[]{
                "....####....",
                "....####....",
                "....####....",
                "....####....",
                "............",
                "..########..",
                ".##########.",
                ".#.######.#.",
                ".#.######.#.",
                "...##..##...",
                "...##..##...",
                "...##..##..."});
        put("vehicle", new String[]{
                "............",
                "..#######...",
                "..#######...",
                "..##........",
                "..##........",
                "..######....",
                "..######....",
                "..##........",
                "..##........",
                "..##........",
                "..##........",
                "............"});
        put("center", new String[]{
                "............",
                ".....##.....",
                "....####....",
                "...######...",
                "..########..",
                ".##########.",
                ".##########.",
                "..########..",
                "...######...",
                "....####....",
                ".....##.....",
                "............"});
        put("keyboard", new String[]{
                "............",
                "............",
                "############",
                "#..........#",
                "#.#.#.#.#..#",
                "#..........#",
                "#.#.#.#.#..#",
                "#..........#",
                "#..######..#",
                "#..........#",
                "############",
                "............"});
        put("menu", new String[]{
                "............",
                "............",
                ".##########.",
                ".##########.",
                "............",
                ".##########.",
                ".##########.",
                "............",
                ".##########.",
                ".##########.",
                "............",
                "............"});
        put("close", new String[]{
                "............",
                ".##......##.",
                ".###....###.",
                "..###..###..",
                "...######...",
                "....####....",
                "....####....",
                "...######...",
                "..###..###..",
                ".###....###.",
                ".##......##.",
                "............"});
    }

    private static void put(String id, String[] rows) {
        ICONS.put(id, parse(rows));
    }

    private static boolean[][] parse(String[] rows) {
        boolean[][] m = new boolean[12][12];
        for (int y = 0; y < 12; y++) for (int x = 0; x < 12; x++) m[y][x] = rows[y].charAt(x) == '#';
        return m;
    }

    private static String[] flipV(String[] rows) {
        String[] r = new String[12];
        for (int i = 0; i < 12; i++) r[i] = rows[11 - i];
        return r;
    }

    private static String[] flipH(String[] rows) {
        String[] r = new String[12];
        for (int i = 0; i < 12; i++) r[i] = new StringBuilder(rows[i]).reverse().toString();
        return r;
    }

    private static String[] transpose(String[] rows) {
        String[] r = new String[12];
        for (int y = 0; y < 12; y++) {
            StringBuilder b = new StringBuilder();
            for (int x = 0; x < 12; x++) b.append(rows[x].charAt(y));
            r[y] = b.toString();
        }
        return r;
    }

    /** Icon ids, for the controls editor and previews. */
    public static String[] iconIds() {
        if (ICONS.isEmpty()) icon("up");
        return ICONS.keySet().toArray(new String[0]);
    }
}

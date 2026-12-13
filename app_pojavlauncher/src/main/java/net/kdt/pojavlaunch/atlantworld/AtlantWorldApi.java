package net.kdt.pojavlaunch.atlantworld;

import net.kdt.pojavlaunch.utils.DownloadUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Read-only calls to the public AtlantWorld launcher API and a plain server list ping. */
public final class AtlantWorldApi {
    public static final String DEFAULT_SERVER = "launch.atlantworld.com";

    private AtlantWorldApi() {}

    public static final class NewsItem {
        public String title;
        public String text;
        public String author;
        public long timestamp;
        public String imageUrl;
        public int imageWidth, imageHeight;
        /** Category the PC launcher 3.0.0 shows on the card, see {@link #TAG_NEWS}. */
        public int tag = TAG_NEWS;
    }

    public static final int TAG_NEWS = 0, TAG_TECH = 1, TAG_EVENT = 2, TAG_UPDATE = 3, TAG_ANNOUNCE = 4;

    /** Same keyword rules as the feed of PC launcher 3.0.0. */
    static int guessTag(String content) {
        String s = content.toLowerCase(java.util.Locale.ROOT);
        if (s.contains("техработ") || s.contains("техническ")) return TAG_TECH;
        if (s.contains("обновлен") || s.contains("патч")) return TAG_UPDATE;
        if (s.contains("ивент") || s.contains("событи") || s.contains("конкурс")
                || s.contains("хэллоуин") || s.contains("хеллоуин")) return TAG_EVENT;
        if (s.contains("анонс") || s.contains("грядущ") || s.contains("скоро")) return TAG_ANNOUNCE;
        return TAG_NEWS;
    }

    /**
     * A small WebP preview from Discord's media proxy instead of the full attachment
     * (about 15 KB instead of 1 MB), keeps mobile data and memory low.
     */
    public static String thumbnailUrl(String url, int srcWidth, int srcHeight, int width) {
        if (url == null || !url.startsWith("https://cdn.discordapp.com/attachments/")
                || srcWidth <= 0 || srcHeight <= 0) return url;
        if (srcWidth <= width) width = srcWidth;
        int height = Math.max(1, Math.round(srcHeight * (float) width / srcWidth));
        String proxied = "https://media.discordapp.net/" + url.substring("https://cdn.discordapp.com/".length());
        return proxied + (proxied.contains("?") ? (proxied.endsWith("&") || proxied.endsWith("?") ? "" : "&") : "?")
                + "format=webp&width=" + width + "&height=" + height;
    }

    public static List<NewsItem> fetchNews() throws IOException {
        List<NewsItem> out = new ArrayList<>();
        try {
            JSONArray news = new JSONObject(DownloadUtils.downloadString(AtlantWorldInstaller.API + "/api/news"))
                    .getJSONArray("news");
            for (int i = 0; i < news.length(); i++) {
                JSONObject n = news.getJSONObject(i);
                NewsItem item = new NewsItem();
                String content = cleanDiscord(n.optString("content"));
                String[] lines = content.split("\n");
                String title = "";
                StringBuilder body = new StringBuilder();
                for (String line : lines) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty()) continue;
                    if (title.isEmpty()) title = trimmed.replaceFirst("^#+\\s*", "");
                    else body.append(trimmed.replaceFirst("^[#>\\-\\s]+", "")).append('\n');
                }
                item.title = title;
                item.text = body.toString().trim();
                item.tag = guessTag(content);
                item.author = n.optString("author");
                item.timestamp = n.optLong("timestamp");
                JSONArray att = n.optJSONArray("attachments");
                if (att != null) {
                    for (int j = 0; j < att.length(); j++) {
                        JSONObject a = att.getJSONObject(j);
                        if (a.optString("contentType").startsWith("image/")) {
                            item.imageUrl = a.optString("url");
                            item.imageWidth = a.optInt("width");
                            item.imageHeight = a.optInt("height");
                            break;
                        }
                    }
                }
                out.add(item);
            }
        } catch (JSONException e) {
            throw new IOException(e);
        }
        return out;
    }

    /** Strips Discord custom emoji, mentions, spoilers and markdown marks. */
    static String cleanDiscord(String s) {
        return s.replaceAll("<a?:\\w+:\\d+>", "")
                .replaceAll("<@[!&]?\\d+>", "")
                .replaceAll("\\|\\|[^|]*\\|\\|", "")
                .replaceAll("(?m)^-# .*$", "")
                .replace("**", "")
                .replace("__", "")
                .replaceAll("@everyone|@here", "");
    }

    public static String fetchServerAddress() {
        try {
            JSONArray servers = new JSONObject(DownloadUtils.downloadString(AtlantWorldInstaller.API + "/api/servers?region=ru"))
                    .getJSONArray("servers");
            if (servers.length() > 0) return servers.getJSONObject(0).getString("ip");
        } catch (IOException | JSONException ignored) {}
        return DEFAULT_SERVER;
    }

    /** Server list the PC launcher shows, as {name, ip} pairs; null when the API is unreachable. */
    @androidx.annotation.Nullable
    public static List<String[]> fetchServers() {
        try {
            JSONArray servers = new JSONObject(DownloadUtils.downloadString(AtlantWorldInstaller.API + "/api/servers?region=ru"))
                    .getJSONArray("servers");
            List<String[]> list = new ArrayList<>();
            for (int i = 0; i < servers.length(); i++) {
                JSONObject s = servers.getJSONObject(i);
                list.add(new String[]{s.optString("name", "AtlantWorld"), s.getString("ip")});
            }
            return list.isEmpty() ? null : list;
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    /** Connect time to the Minecraft port in milliseconds, best of two tries; -1 when unreachable. */
    public static long measureLatency(String host) {
        long best = -1;
        for (int i = 0; i < 2; i++) {
            try (Socket socket = new Socket()) {
                long start = System.nanoTime();
                socket.connect(new InetSocketAddress(host, 25565), 2500);
                long ms = (System.nanoTime() - start) / 1_000_000L;
                if (best < 0 || ms < best) best = ms;
            } catch (IOException ignored) {}
        }
        return best;
    }

    private static final java.util.concurrent.ExecutorService PING_POOL =
            java.util.concurrent.Executors.newCachedThreadPool();

    /**
     * Online count from whichever source answers first: a status ping to every project address
     * at once, and the public HTTPS status API (works on networks that slow down or block port 25565).
     * Runs on its own threads so it never waits behind downloads in the shared executor.
     * @return online player count, or -1 when nothing answered within about 12 seconds
     */
    public static int fetchOnline(java.util.Collection<String> hosts) {
        List<java.util.concurrent.Callable<Integer>> tasks = new ArrayList<>();
        for (String host : hosts) {
            tasks.add(() -> {
                int online = pingOnline(host, 25565);
                if (online < 0) throw new IOException("no answer from " + host);
                return online;
            });
        }
        String first = hosts.isEmpty() ? DEFAULT_SERVER : hosts.iterator().next();
        tasks.add(() -> {
            JSONObject status = new JSONObject(DownloadUtils.downloadString(
                    "https://api.mcstatus.io/v2/status/java/" + first));
            if (!status.optBoolean("online")) throw new IOException("offline per mcstatus.io");
            return status.getJSONObject("players").getInt("online");
        });
        try {
            return PING_POOL.invokeAny(tasks, 12, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            return -1;
        }
    }

    /** @return online player count, or -1 when the server did not answer */
    public static int pingOnline(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 4000);
            socket.setSoTimeout(4000);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(socket.getInputStream());

            ByteArrayOutputStream handshake = new ByteArrayOutputStream();
            DataOutputStream hs = new DataOutputStream(handshake);
            writeVarInt(hs, 0x00);
            writeVarInt(hs, 774);
            byte[] hostBytes = host.getBytes(StandardCharsets.UTF_8);
            writeVarInt(hs, hostBytes.length);
            hs.write(hostBytes);
            hs.writeShort(port);
            writeVarInt(hs, 1);
            writeVarInt(out, handshake.size());
            out.write(handshake.toByteArray());
            out.writeByte(0x01);
            out.writeByte(0x00);
            out.flush();

            readVarInt(in);
            if (readVarInt(in) != 0x00) return -1;
            int len = readVarInt(in);
            byte[] json = new byte[len];
            in.readFully(json);
            JSONObject status = new JSONObject(new String(json, StandardCharsets.UTF_8));
            return status.getJSONObject("players").getInt("online");
        } catch (IOException | JSONException e) {
            return -1;
        }
    }

    private static void writeVarInt(DataOutputStream out, int value) throws IOException {
        while ((value & ~0x7F) != 0) {
            out.writeByte((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }

    private static int readVarInt(InputStream in) throws IOException {
        int value = 0;
        int shift = 0;
        while (true) {
            int b = in.read();
            if (b == -1) throw new IOException("Stream ended");
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return value;
            shift += 7;
            if (shift > 35) throw new IOException("VarInt too big");
        }
    }
}

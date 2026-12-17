package dev.openchannel.station;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Links {
    public static final int MOST_LINKS = 64;
    public static final int URL_LIMIT = 512;
    public static final int TITLE_LIMIT = 64;
    public static final long MOST_FILE_BYTES = 64L << 20;
    private static final int MOST_REDIRECTS = 4;
    private static final int CONNECT_MILLIS = 6_000;
    private static final int READ_MILLIS = 12_000;
    private static final int MOST_PLAYLIST_BYTES = 64 << 10;

    public record Link(String url, String title, boolean live) {
        public Link {
            url = url == null ? "" : url;
            title = title == null || title.isBlank() ? url : title.strip();
            if (title.length() > TITLE_LIMIT) title = title.substring(0, TITLE_LIMIT);
        }
    }

    public enum Kind { LIVE, MP3_FILE, WAV_FILE, PLAYLIST, HLS, PAGE, UNSUPPORTED }

    public static final class Refused extends Exception {
        private final String reason;
        private final String detail;

        public Refused(String reason, String detail) {
            super(reason + (detail.isEmpty() ? "" : ": " + detail));
            this.reason = reason;
            this.detail = detail;
        }

        public Refused(String reason) {
            this(reason, "");
        }

        public String reason() {
            return reason;
        }

        public String detail() {
            return detail;
        }
    }

    static final ExecutorService CHECKS = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "openchannel-link-check");
        thread.setDaemon(true);
        return thread;
    });

    private Links() {}

    public static boolean isLink(String source) {
        String lower = source.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    public static URI parse(String text) throws Refused {
        String trimmed = text == null ? "" : text.strip();
        if (trimmed.isEmpty() || trimmed.length() > URL_LIMIT) throw new Refused("bad");
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            throw new Refused("bad");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) throw new Refused("bad");
        if (uri.getHost() == null || uri.getHost().isBlank() || uri.getRawUserInfo() != null) throw new Refused("bad");
        return uri;
    }

    public static boolean isPrivate(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] b = address.getAddress();
        if (address instanceof Inet6Address) {
            return (b[0] & 0xFE) == 0xFC;
        }
        int first = b[0] & 0xFF, second = b[1] & 0xFF;
        return first == 0 || (first == 100 && second >= 64 && second < 128) || (first == 192 && second == 0)
                || (first == 198 && (second == 18 || second == 19)) || first >= 240;
    }

    static void checkHost(URI uri) throws Refused {
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(uri.getHost());
        } catch (UnknownHostException e) {
            throw new Refused("failed", uri.getHost());
        }
        for (InetAddress address : addresses) {
            if (isPrivate(address)) throw new Refused("private");
        }
    }

    public static HttpURLConnection open(URI start) throws Refused, IOException {
        URI uri = start;
        for (int hop = 0; hop <= MOST_REDIRECTS; hop++) {
            checkHost(uri);
            HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_MILLIS);
            connection.setReadTimeout(READ_MILLIS);
            connection.setRequestProperty("User-Agent", "OpenChannel-Radio");
            connection.setRequestProperty("Icy-MetaData", "0");
            int code = connection.getResponseCode();
            if (code >= 300 && code < 400) {
                String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null) throw new Refused("failed", "HTTP " + code);
                uri = parse(uri.resolve(location).toString());
                continue;
            }
            if (code < 200 || code >= 300) {
                connection.disconnect();
                throw new Refused("failed", "HTTP " + code);
            }
            return connection;
        }
        throw new Refused("failed", "too many redirects");
    }

    public static Kind classify(String contentType, long length, boolean icy, String path) {
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        String file = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (type.contains("mpegurl") && file.endsWith(".m3u8") || file.endsWith(".m3u8")
                || type.contains("vnd.apple.mpegurl")) {
            return Kind.HLS;
        }
        if (type.contains("mpegurl") || type.contains("scpls") || file.endsWith(".pls") || file.endsWith(".m3u")) {
            return Kind.PLAYLIST;
        }
        if (type.contains("html")) return Kind.PAGE;
        boolean mp3 = type.contains("audio/mpeg") || type.contains("audio/mp3") || type.contains("audio/mpeg3")
                || (type.contains("octet-stream") || type.isEmpty()) && file.endsWith(".mp3");
        boolean wav = type.contains("wav") || type.contains("wave")
                || (type.contains("octet-stream") || type.isEmpty()) && file.endsWith(".wav");
        if (mp3) return icy || length < 0 ? Kind.LIVE : Kind.MP3_FILE;
        if (wav && length >= 0) return Kind.WAV_FILE;
        return Kind.UNSUPPORTED;
    }

    public static Link check(String text) throws Refused {
        URI uri = parse(text);
        if (uri.getHost().toLowerCase(Locale.ROOT).contains("soundcloud.com")) throw new Refused("soundcloud");
        return check(uri, null, 0);
    }

    private static Link check(URI uri, String title, int depth) throws Refused {
        HttpURLConnection connection;
        try {
            connection = open(uri);
        } catch (IOException e) {
            throw new Refused("failed", e.getClass().getSimpleName());
        }
        try {
            URI landed = uriOf(connection, uri);
            boolean icy = connection.getHeaderField("icy-name") != null || connection.getHeaderField("icy-br") != null
                    || connection.getHeaderField("icy-metaint") != null;
            Kind kind = classify(connection.getContentType(), connection.getContentLengthLong(), icy,
                    landed.getPath());
            String name = title != null ? title : connection.getHeaderField("icy-name");
            if (name == null || name.isBlank()) name = nameOf(landed);
            return switch (kind) {
                case LIVE -> new Link(landed.toString(), name, true);
                case MP3_FILE, WAV_FILE -> {
                    if (connection.getContentLengthLong() > MOST_FILE_BYTES) throw new Refused("too_big");
                    yield new Link(landed.toString(), name, false);
                }
                case PLAYLIST -> {
                    if (depth > 0) throw new Refused("unsupported");
                    URI inside = firstLinkIn(connection);
                    if (inside == null) throw new Refused("unsupported");
                    yield check(inside, name, depth + 1);
                }
                case HLS -> throw new Refused("hls");
                case PAGE -> throw new Refused("page");
                case UNSUPPORTED -> throw new Refused("unsupported");
            };
        } finally {
            connection.disconnect();
        }
    }

    private static URI uriOf(HttpURLConnection connection, URI fallback) {
        try {
            return connection.getURL().toURI();
        } catch (URISyntaxException e) {
            return fallback;
        }
    }

    private static String nameOf(URI uri) {
        String path = uri.getPath() == null ? "" : uri.getPath();
        int slash = path.lastIndexOf('/');
        String last = slash >= 0 ? path.substring(slash + 1) : path;
        return last.isBlank() ? uri.getHost() : java.net.URLDecoder.decode(last, StandardCharsets.UTF_8);
    }

    private static URI firstLinkIn(HttpURLConnection connection) throws Refused {
        String text;
        try (InputStream in = connection.getInputStream()) {
            text = new String(in.readNBytes(MOST_PLAYLIST_BYTES), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new Refused("failed", e.getClass().getSimpleName());
        }
        return firstLinkIn(text);
    }

    public static URI firstLinkIn(String text) {
        for (String line : text.split("\\R")) {
            String one = line.strip();
            int equals = one.indexOf('=');
            if (one.regionMatches(true, 0, "File", 0, 4) && equals > 0) one = one.substring(equals + 1).strip();
            if (!isLink(one)) continue;
            try {
                return parse(one);
            } catch (Refused ignored) {
            }
        }
        return null;
    }

    public static byte[] download(String url) throws Refused, IOException {
        HttpURLConnection connection = open(parse(url));
        try (InputStream in = connection.getInputStream()) {
            byte[] bytes = in.readNBytes((int) MOST_FILE_BYTES + 1);
            if (bytes.length > MOST_FILE_BYTES) throw new Refused("too_big");
            return bytes;
        } finally {
            connection.disconnect();
        }
    }
}

package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.station.Links;
import dev.openchannel.station.Resampler;
import dev.openchannel.station.StationStore;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.net.InetAddress;
import java.util.List;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LinkTests {
    @GameTest(template = "empty")
    public static void onlyPublicWebLinksAreTried(GameTestHelper helper) {
        for (String bad : List.of("", "ftp://example.com/a.mp3", "file:///etc/passwd", "javascript:alert(1)",
                "http://user:pass@example.com/a.mp3", "example.com/a.mp3")) {
            boolean refused;
            try {
                Links.parse(bad);
                refused = false;
            } catch (Links.Refused e) {
                refused = e.reason().equals("bad");
            }
            check(helper, refused, "refused: '" + bad + "'");
        }
        try {
            check(helper, Links.parse("https://stream.example.com:8000/live.mp3").getPort() == 8000,
                    "a normal stream link is fine");
            for (String local : List.of("127.0.0.1", "10.1.2.3", "192.168.0.5", "172.16.4.4", "169.254.1.1",
                    "100.64.0.1", "0.0.0.0", "::1", "fd00::1", "fe80::1")) {
                check(helper, Links.isPrivate(InetAddress.getByName(local)), "this computer or the local network: "
                        + local);
            }
            check(helper, !Links.isPrivate(InetAddress.getByName("8.8.8.8")), "the internet is not");
        } catch (Exception e) {
            helper.fail(e.toString());
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void linksAreSortedIntoFilesStreamsAndRefusals(GameTestHelper helper) {
        check(helper, Links.classify("audio/mpeg", -1, true, "/live") == Links.Kind.LIVE, "an icecast stream is live");
        check(helper, Links.classify("audio/mpeg", -1, false, "/stream") == Links.Kind.LIVE,
                "mp3 with no length is live");
        check(helper, Links.classify("audio/mpeg", 4_000_000, false, "/song.mp3") == Links.Kind.MP3_FILE,
                "mp3 with a length is a file");
        check(helper, Links.classify("application/octet-stream", 100, false, "/a.MP3") == Links.Kind.MP3_FILE,
                "a plain download named .mp3 is a file");
        check(helper, Links.classify("audio/wav", 100, false, "/a") == Links.Kind.WAV_FILE, "wav with a length");
        check(helper, Links.classify("audio/x-scpls", 50, false, "/listen.pls") == Links.Kind.PLAYLIST, "pls");
        check(helper, Links.classify("application/vnd.apple.mpegurl", 50, false, "/x.m3u8") == Links.Kind.HLS, "hls");
        check(helper, Links.classify("text/html; charset=utf-8", 900, false, "/track") == Links.Kind.PAGE,
                "a web page");
        check(helper, Links.classify("audio/aac", -1, true, "/aac") == Links.Kind.UNSUPPORTED, "aac is not played");
        var inside = Links.firstLinkIn("[playlist]\nNumberOfEntries=1\nFile1=https://radio.example.com/stream\n");
        check(helper, inside != null && inside.toString().equals("https://radio.example.com/stream"),
                "the stream inside a .pls is found");
        var m3u = Links.firstLinkIn("#EXTM3U\n#EXTINF:-1,Radio\nhttp://radio.example.com:8000/mp3\n");
        check(helper, m3u != null && m3u.getPort() == 8000, "and inside an .m3u");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aStreamResamplesSmoothlyAcrossChunks(GameTestHelper helper) {
        short[] tone = new short[44_100];
        for (int i = 0; i < tone.length; i++) tone[i] = (short) (8000 * Math.sin(2 * Math.PI * 440 * i / 44_100.0));
        Resampler whole = new Resampler(44_100);
        short[] once = whole.feed(tone, 1);
        Resampler pieces = new Resampler(44_100);
        short[] joined = new short[0];
        for (int start = 0; start < tone.length; start += 1152) {
            short[] chunk = java.util.Arrays.copyOfRange(tone, start, Math.min(tone.length, start + 1152));
            short[] out = pieces.feed(chunk, 1);
            short[] grown = java.util.Arrays.copyOf(joined, joined.length + out.length);
            System.arraycopy(out, 0, grown, joined.length, out.length);
            joined = grown;
        }
        check(helper, Math.abs(once.length - 48_000) <= 2 && Math.abs(joined.length - once.length) <= 1,
                "a second in is a second out, whole or in pieces: " + once.length + " / " + joined.length);
        int worst = 0;
        for (int i = 1; i < joined.length; i++) worst = Math.max(worst, Math.abs(joined[i] - joined[i - 1]));
        check(helper, worst < 600, "with no clicks where the pieces meet: " + worst);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void linksAreSavedWithTheWorld(GameTestHelper helper) {
        StationStore store = new StationStore();
        store.addLink(new Links.Link("https://radio.example.com/stream", "Example FM", true));
        store.addLink(new Links.Link("https://files.example.com/song.mp3", "", false));
        StationStore back = StationStore.load(store.save(new CompoundTag(), null), null);
        check(helper, back.links().equals(store.links()), "both links come back: " + back.links());
        check(helper, back.isLive("https://radio.example.com/stream")
                && !back.isLive("https://files.example.com/song.mp3"), "and which is live");
        check(helper, back.link("https://files.example.com/song.mp3").title()
                .equals("https://files.example.com/song.mp3"), "a link with no title shows its address");
        check(helper, back.entries(List.of("a.mp3")).equals(List.of("a.mp3", "https://radio.example.com/stream",
                "https://files.example.com/song.mp3")), "the playlist is the folder, then the links");
        back.removeLink("https://radio.example.com/stream");
        check(helper, !back.knows("https://radio.example.com/stream"), "a removed link is gone");
        helper.succeed();
    }
}

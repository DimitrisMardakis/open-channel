package dev.openchannel.station;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.BandPlan;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public record StationPanel(StationView view, int page, String marked) implements CustomPacketPayload {
    public static final int PAGES = 3;
    public static final int NOW_PLAYING = 0;
    public static final int TRACKS = 1;
    public static final int FREQUENCIES = 2;
    private static final long DRIFT_MILLIS = 1500;
    private static final String KEY = "message.openchannel.station_panel_";

    public static final Type<StationPanel> TYPE = new Type<>(OpenChannel.id("station_panel"));
    public static final StreamCodec<ByteBuf, StationPanel> STREAM_CODEC = StreamCodec.composite(
            StationView.STREAM_CODEC, StationPanel::view,
            ByteBufCodecs.VAR_INT, StationPanel::page,
            ByteBufCodecs.stringUtf8(Station.SOURCE_LIMIT), StationPanel::marked,
            StationPanel::new);

    @Override
    public Type<StationPanel> type() {
        return TYPE;
    }

    public static void handle(StationPanel panel, IPayloadContext context) {
        if (context.player().level().getBlockEntity(panel.view().at()) instanceof StationBlockEntity station) {
            station.show(panel);
        }
    }

    public long positionAfter(long millis) {
        long at = view.positionMillis() + (view.running() ? Math.max(0, millis) : 0);
        if (view.lengthMillis() <= 0) return at;
        return view.mode() == PlayMode.LOOP_SAME ? at % view.lengthMillis() : Math.min(at, view.lengthMillis());
    }

    boolean stillShows(StationPanel fresh, long millis) {
        return new StationPanel(view.movedTo(0), page, marked)
                .equals(new StationPanel(fresh.view().movedTo(0), fresh.page(), fresh.marked()))
                && Math.abs(positionAfter(millis) - fresh.view().positionMillis()) < DRIFT_MILLIS;
    }

    public List<String> entries() {
        List<String> all = new ArrayList<>(view.files());
        for (Links.Link link : view.links()) all.add(link.url());
        return all;
    }

    public String title(String source) {
        for (Links.Link link : view.links()) if (link.url().equals(source)) return link.title();
        return StationClips.playable(source) ? source.substring(0, source.length() - 4) : source;
    }

    public boolean playing() {
        return view.on() && view.running() && !view.source().isBlank();
    }

    public boolean onAir() {
        return playing() && view.status() != StationView.Status.MISSING
                && view.status() != StationView.Status.NOT_CONNECTED && view.anyWorks();
    }

    @Nullable
    public Component problem() {
        if (!view.on() || view.status() == StationView.Status.NO_SOURCE) return null;
        if (view.outlets().isEmpty()) return Component.translatable(KEY + "no_cable");
        if (view.status() == StationView.Status.MISSING || view.status() == StationView.Status.NOT_CONNECTED) {
            return named(view.status());
        }
        boolean works = view.anyWorks();
        List<StationView.Outlet> wrong = view.outlets().stream().filter(outlet -> !outlet.works()
                && !(works && outlet.route() == Transmitter.Status.SWITCHED_OFF)).toList();
        if (wrong.isEmpty()) return null;
        return view.outlets().size() == 1 ? problem(wrong.getFirst())
                : Component.translatable(KEY + "some_wrong", wrong.size(), view.outlets().size());
    }

    @Nullable
    public static Component problem(StationView.Outlet outlet) {
        if (outlet.works()) return null;
        return outlet.problem() != null ? named(outlet.problem())
                : Component.translatable(KEY + "route_" + outlet.route().name().toLowerCase(Locale.ROOT));
    }

    private static Component named(StationView.Status status) {
        return Component.translatable(KEY + status.name().toLowerCase(Locale.ROOT));
    }

    public Component state() {
        Component problem = problem();
        if (problem != null) return problem;
        if (view.source().isBlank()) return Component.translatable(KEY + (entries().isEmpty() ? "empty" : "no_source"));
        if (!view.running()) return Component.translatable(KEY + "stopped");
        return view.outlets().size() == 1 ? Component.translatable(KEY + "on_air",
                BandPlan.DEFAULT.display(view.outlets().getFirst().frequency()))
                : Component.translatable(KEY + "on_air_several", view.outlets().size());
    }
}

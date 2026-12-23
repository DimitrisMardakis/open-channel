package dev.openchannel.draft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record DraftLive(int x, int z, String name, Kind kind, String detail, boolean active) {
    public static final int NAME_LIMIT = 32;
    public static final int DETAIL_LIMIT = 32;

    public enum Kind {
        ANTENNA,
        STATION,
        RADIO
    }

    public static final StreamCodec<ByteBuf, DraftLive> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DraftLive::x,
            ByteBufCodecs.VAR_INT, DraftLive::z,
            ByteBufCodecs.stringUtf8(NAME_LIMIT), DraftLive::name,
            ByteBufCodecs.VAR_INT, live -> live.kind().ordinal(),
            ByteBufCodecs.stringUtf8(DETAIL_LIMIT), DraftLive::detail,
            ByteBufCodecs.BOOL, DraftLive::active,
            (x, z, name, kind, detail, active) -> new DraftLive(x, z, name,
                    Kind.values()[Math.clamp(kind, 0, Kind.values().length - 1)], detail, active));

    public DraftLive {
        name = name == null ? "" : name.length() > NAME_LIMIT ? name.substring(0, NAME_LIMIT) : name;
        detail = detail == null ? "" : detail.length() > DETAIL_LIMIT ? detail.substring(0, DETAIL_LIMIT) : detail;
        kind = kind == null ? Kind.RADIO : kind;
    }

}

package dev.openchannel.rack;

import java.util.List;

public enum JackState {
    EMPTY,
    IDLE,
    ON,
    REFUSED;

    private static final int BITS = 2;
    private static final JackState[] ALL = values();

    public static int pack(List<JackState> jacks) {
        int packed = 0;
        for (int i = 0; i < jacks.size(); i++) packed |= jacks.get(i).ordinal() << (i * BITS);
        return packed;
    }

    public static JackState at(int packed, int jack) {
        return ALL[packed >>> (jack * BITS) & ALL.length - 1];
    }
}

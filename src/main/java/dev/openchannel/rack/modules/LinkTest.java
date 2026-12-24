package dev.openchannel.rack.modules;

import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.LinkCheck;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class LinkTest {
    List<LinkCheck.Found> found = List.of();
    int selected = -1;
    @Nullable BandPlan.Band scanned;
    @Nullable LinkCheck.Ping ping;
    @Nullable LinkCheck.Found pinged;
    @Nullable Frequency pingedOn;
    @Nullable LinkCheck.Trace trace;
    @Nullable Frequency tracedOn;
    int way;
    boolean aiming;
    double best = LinkCheck.LOST;
    @Nullable Component advice;
    @Nullable Component problem;
    @Nullable LinkTester.Mode problemIn;
    @Nullable Frequency problemOn;
    @Nullable LinkTester.Mode waitingFor;
    long readyAt;
    long giveUpAt;

    @Nullable
    Component problemAt(LinkTester.Mode mode, Frequency tuned) {
        return mode == problemIn && tuned.equals(problemOn) ? problem : null;
    }

    @Nullable
    public LinkCheck.Found target() {
        return selected < 0 || selected >= found.size() ? null : found.get(selected);
    }

    public List<LinkCheck.Found> found() {
        return found;
    }

    @Nullable
    public LinkCheck.Ping ping() {
        return ping;
    }

    @Nullable
    public LinkCheck.Trace trace() {
        return trace;
    }

    public boolean aiming() {
        return aiming;
    }
}

package dev.openchannel.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class OpenChannelClientConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue HUD_ENABLED;
    public static final ModConfigSpec.BooleanValue HUD_SIGNAL_IN_DB;
    public static final ModConfigSpec.IntValue HUD_OFFSET_X;
    public static final ModConfigSpec.IntValue HUD_OFFSET_Y;
    public static final ModConfigSpec.DoubleValue FEEDBACK_VOLUME;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("The radio display shown beside the hotbar while you hold a radio").push("hud");
        HUD_ENABLED = builder
                .comment("Show the display")
                .define("enabled", true);
        HUD_SIGNAL_IN_DB = builder
                .comment("Show the received signal as a number in dB instead of bars. It counts from the weakest",
                        "signal the radio can use: 0 is lost, 12 and up is clear")
                .define("signalInDb", false);
        HUD_OFFSET_X = builder
                .comment("Move it right (positive) or left (negative), in GUI pixels")
                .defineInRange("offsetX", 0, -2000, 2000);
        HUD_OFFSET_Y = builder
                .comment("Move it down (positive) or up (negative), in GUI pixels")
                .defineInRange("offsetY", 0, -2000, 2000);
        builder.pop();

        builder.comment("Radio sound, only for you").push("audio");
        FEEDBACK_VOLUME = builder
                .comment("How loud you hear the howl when somebody talks too close to a placed radio. 0 is silent,",
                        "1 is as loud as the server allows")
                .defineInRange("feedbackVolume", 1.0, 0.0, 1.0);
        builder.pop();

        SPEC = builder.build();
    }

    public static double feedbackVolume() {
        return SPEC.isLoaded() ? FEEDBACK_VOLUME.get() : 1.0;
    }

    private OpenChannelClientConfig() {}
}

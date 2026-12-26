package dev.openchannel.config;

import dev.openchannel.radio.Pickup;
import dev.openchannel.voice.Howl;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.Escape;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.TerrainProfile;
import dev.openchannel.signal.SignalModel;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class OpenChannelConfig {
    public static final ModConfigSpec SPEC;

    public static final double LOWEST_MEGAHERTZ = 0.53;

    public static final ModConfigSpec.DoubleValue FREQUENCY_MINIMUM;
    public static final ModConfigSpec.DoubleValue FREQUENCY_MAXIMUM;
    public static final ModConfigSpec.BooleanValue NAMED_BANDS_ONLY;
    public static final ModConfigSpec.IntValue HANDHELD_RANGE_BLOCKS;
    public static final ModConfigSpec.DoubleValue CLEAR_MARGIN_DB;
    public static final ModConfigSpec.DoubleValue OBSTRUCTION_RANGE_DB;
    public static final ModConfigSpec.DoubleValue SCATTER_FLOOR_DB;
    public static final ModConfigSpec.DoubleValue ESCAPE_BLOCKS;
    public static final ModConfigSpec.DoubleValue TUNNEL_LOSS_PER_BLOCK;
    public static final ModConfigSpec.IntValue ESCAPE_READS;
    public static final ModConfigSpec.IntValue ESCAPE_HOLD_TICKS;
    public static final ModConfigSpec.IntValue TRACE_BLOCKS;
    public static final ModConfigSpec.IntValue FAN_BLOCKS;
    public static final ModConfigSpec.DoubleValue LIGHT_LOSS_DB;
    public static final ModConfigSpec.DoubleValue WOOD_LOSS_DB;
    public static final ModConfigSpec.DoubleValue SOLID_LOSS_DB;
    public static final ModConfigSpec.DoubleValue METAL_LOSS_DB;
    public static final ModConfigSpec.DoubleValue WATER_LOSS_DB;
    public static final ModConfigSpec.IntValue TRACE_BUDGET;
    public static final ModConfigSpec.BooleanValue TERRAIN_ENABLED;
    public static final ModConfigSpec.DoubleValue WAVELENGTH_BLOCKS;
    public static final ModConfigSpec.DoubleValue WORLD_RADIUS_BLOCKS;
    public static final ModConfigSpec.BooleanValue REMEMBER_GROUND;
    public static final ModConfigSpec.BooleanValue ESTIMATE_UNGENERATED;
    public static final ModConfigSpec.IntValue TERRAIN_CELL_BLOCKS;
    public static final ModConfigSpec.IntValue FAR_EDGES;
    public static final ModConfigSpec.IntValue HEIGHT_READS_PER_LINK;
    public static final ModConfigSpec.BooleanValue GROUND_REFLECTION;
    public static final ModConfigSpec.BooleanValue BUILDING_REFLECTION;
    public static final ModConfigSpec.DoubleValue AUDIO_PITCH_EXAGGERATION;
    public static final ModConfigSpec.DoubleValue AM_HIGH_PASS_HZ;
    public static final ModConfigSpec.DoubleValue AM_LOW_PASS_HZ;
    public static final ModConfigSpec.DoubleValue FM_HIGH_PASS_HZ;
    public static final ModConfigSpec.DoubleValue FM_LOW_PASS_HZ;
    public static final ModConfigSpec.DoubleValue AM_NOISE_GAIN;
    public static final ModConfigSpec.DoubleValue AM_CRACKLE_RATE;
    public static final ModConfigSpec.DoubleValue FM_CUTOUT_FLOOR;
    public static final ModConfigSpec.DoubleValue FM_CUTOUT_CEIL;
    public static final ModConfigSpec.BooleanValue HEAR_YOURSELF;
    public static final ModConfigSpec.DoubleValue PICKUP_BLOCKS;
    public static final ModConfigSpec.BooleanValue PICKUP_VOICES;
    public static final ModConfigSpec.BooleanValue PICKUP_PLACED_RADIOS;
    public static final ModConfigSpec.DoubleValue WHISPER_SHARE;
    public static final ModConfigSpec.IntValue TALKING_MILLIS;
    public static final ModConfigSpec.DoubleValue FEEDBACK_STRENGTH;
    public static final ModConfigSpec.DoubleValue FEEDBACK_STARTS_AT;
    public static final ModConfigSpec.DoubleValue FEEDBACK_LOUDNESS;
    public static final ModConfigSpec.DoubleValue FEEDBACK_PITCH_HZ;
    public static final ModConfigSpec.DoubleValue FEEDBACK_RING_SECONDS;
    public static final ModConfigSpec.DoubleValue FEEDBACK_QUIETEST;
    public static final ModConfigSpec.DoubleValue MAINS_VOLTAGE;
    public static final ModConfigSpec.DoubleValue MAINS_FREQUENCY;
    public static final ModConfigSpec.DoubleValue JOULES_PER_FE;
    public static final ModConfigSpec.DoubleValue MAINFRAME_WATTS;
    public static final ModConfigSpec.DoubleValue MAINFRAME_WATTS_PER_RACK;
    public static final ModConfigSpec.DoubleValue ANTENNA_WATTS;
    public static final ModConfigSpec.BooleanValue ANTENNAS_NEED_POWER;
    public static final ModConfigSpec.BooleanValue LATTICE_NEEDS_SUPPORT;
    public static final ModConfigSpec.IntValue LATTICE_FREE_RISE;
    public static final ModConfigSpec.IntValue RACK_CAPACITY;
    public static final ModConfigSpec.IntValue PATCH_CABLE_BLOCKS;
    public static final int DEFAULT_PATCH_CABLE_BLOCKS = 16;
    public static final ModConfigSpec.IntValue STATION_TRANSMITTERS;
    public static final int DEFAULT_STATION_TRANSMITTERS = 4;
    public static final int MOST_STATION_TRANSMITTERS = 6;
    public static final ModConfigSpec.IntValue ANCHOR_THIN_CABLES;
    public static final ModConfigSpec.IntValue ANCHOR_SHIELDED_CABLES;
    public static final ModConfigSpec.IntValue ANCHOR_HARDLINE_CABLES;
    public static final int DEFAULT_ANCHOR_THIN_CABLES = 8;
    public static final int DEFAULT_ANCHOR_SHIELDED_CABLES = 5;
    public static final int DEFAULT_ANCHOR_HARDLINE_CABLES = 3;

    public static final double DEFAULT_MAINS_VOLTAGE = 120.0;
    public static final double DEFAULT_MAINS_FREQUENCY = 60.0;
    public static final double DEFAULT_JOULES_PER_FE = 1.0;
    public static final double DEFAULT_MAINFRAME_WATTS = 200.0;
    public static final double DEFAULT_MAINFRAME_WATTS_PER_RACK = 100.0;
    public static final double DEFAULT_ANTENNA_WATTS = 50.0;
    public static final double DEFAULT_AM_HIGH_PASS_HZ = 300.0;
    public static final double DEFAULT_AM_LOW_PASS_HZ = 3_000.0;
    public static final double DEFAULT_FM_HIGH_PASS_HZ = 80.0;
    public static final double DEFAULT_FM_LOW_PASS_HZ = 12_000.0;
    public static final double DEFAULT_AM_NOISE_GAIN = 0.30;
    public static final double DEFAULT_AM_CRACKLE_RATE = 0.0012;
    public static final double DEFAULT_FM_CUTOUT_FLOOR = 0.20;
    public static final double DEFAULT_FM_CUTOUT_CEIL = 0.45;
  
    public static final ModConfigSpec.DoubleValue TRANSMIT_POWER_DBM;
    public static final ModConfigSpec.DoubleValue RECEIVER_NOISE_FIGURE_DB;
    public static final ModConfigSpec.DoubleValue RECEIVER_SENSITIVITY_DBM;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("The band radios can tune to. Frequencies use two decimals (e.g. 98.35).").push("frequency");
        FREQUENCY_MINIMUM = builder
                .comment("Lowest frequency")
                .defineInRange("minimum", LOWEST_MEGAHERTZ, LOWEST_MEGAHERTZ, 9999.99);
        FREQUENCY_MAXIMUM = builder
                .comment("Highest frequency")
                .defineInRange("maximum", 162.02, LOWEST_MEGAHERTZ, 9999.99);
        NAMED_BANDS_ONLY = builder
                .comment("Only the AM (0.53 to 1.7), FM (88 to 108), aviation (118 to 136.97) and marine (156 to 162.02) bands can",
                        "be tuned. Off opens everything between minimum and maximum. From 3 to 20 MHz a tower then reaches",
                        "across the whole world. Does nothing if none of the bands is between minimum and maximum.")
                .define("namedBandsOnly", true);
        builder.pop();

        builder.push("handheld");
        HANDHELD_RANGE_BLOCKS = builder
                .comment("How far a handheld radio reaches on open ground without antennas, in blocks.",
                        "The signal fades into static on the way and drops out completely at this distance.")
                .defineInRange("rangeBlocks", 256, 8, 100_000);
        builder.pop();

        builder.comment("Signal simulation").push("signal");
        CLEAR_MARGIN_DB = builder
                .comment("How many dB of signal to spare a radio needs to sound perfectly clear. Below that it fades into",
                        "static. Every doubling of distance costs about 6 dB: 12 keeps a handheld clear up to a quarter",
                        "of its range, 6 up to half, 0 clear right up to the edge.")
                .defineInRange("clearMarginDb", SignalModel.DEFAULT_CLEAR_MARGIN_DB, 0.0, 60.0);
        OBSTRUCTION_RANGE_DB = builder
                .comment("How many dB of hills, walls and water in the way silence a radio that distance alone would",
                        "leave clear. Everything in the way is counted against this, not against the distance budget,",
                        "which is far smaller than real obstructions: bending over a 60-block hill costs about 27 dB,",
                        "while a handheld 100 blocks away has only 8 dB of distance margin left. Lower means terrain",
                        "and buildings matter more; 0 means anything in the way at all cuts the signal.")
                .defineInRange("obstructionRangeDb", SignalModel.DEFAULT_OBSTRUCTION_RANGE_DB, 0.0, 200.0);
        TRANSMIT_POWER_DBM = builder
                .defineInRange("transmitPowerDbm", SignalModel.DEFAULT_TRANSMIT_POWER_DBM, -80.0, 40.0);
        RECEIVER_NOISE_FIGURE_DB = builder
                .defineInRange("noiseFigureDb", SignalModel.DEFAULT_NOISE_FIGURE_DB, 0.0, 30.0);
        RECEIVER_SENSITIVITY_DBM = builder
                .defineInRange("sensitivityDbm", SignalModel.DEFAULT_SENSITIVITY_DBM, -150.0, -40.0);
        SCATTER_FLOOR_DB = builder
                .comment("Most the ground between two radios in the open can take away, in dB, however much of it",
                        "there is. The line between them is one path of many: a real signal also arrives around the",
                        "sides of a hill and scattered off the rest of the landscape, which fills the shadow behind",
                        "it. Without this, three ridges of twenty dB each add up to silence in a valley where a real",
                        "radio works. It never holds up what it costs a buried radio to get out of a cave or a",
                        "cellar, so underground is still silence. 0 turns it off: every dB of ground counts.")
                .defineInRange("scatterFloorDb", PathLossCache.Settings.DEFAULTS.scatterFloorDb(), 0.0, 200.0);

        BlockLoss.Materials materials = BlockLoss.Materials.DEFAULTS;
        builder.comment("Buildings, caves and anything else built of blocks around a radio. The line between two radios",
                "is followed through the real blocks near each end; every block of material it crosses costs dB.",
                "Thin blocks (doors, panes) count as a full panel where crossed. Materials come from the block tags",
                "openchannel:signal/light, wood, metal, mesh and ignore, then from the block's sound, and anything",
                "else solid counts as solid.").push("building");
        TRACE_BLOCKS = builder
                .comment("With terrain off: how far from each radio blocks are checked, in blocks. With terrain on,",
                        "blocks are checked wherever something rises into the line of sight. 0 turns building and",
                        "terrain loss off.")
                .defineInRange("traceBlocks", (int) PathLossCache.Settings.DEFAULTS.traceBlocks(), 0, 64);
        FAN_BLOCKS = builder
                .comment("Radio signals fill a zone around the straight line, not just the line. Within this many blocks",
                        "of each radio, a fan of 9 lines (the straight one, and lines up to a block to each side) is",
                        "followed and averaged, so a window beside you helps a little, a lone block casts only a small",
                        "shadow, and the signal changes gradually as you move. 0: just the straight line.")
                .defineInRange("fanBlocks", (int) PathLossCache.Settings.DEFAULTS.fanBlocks(), 0, 24);
        LIGHT_LOSS_DB = builder.comment("dB per block of glass, leaves, wool, ice")
                .defineInRange("lightLossDb", (double) materials.lightDb(), 0.0, 200.0);
        WOOD_LOSS_DB = builder.comment("dB per block of wood")
                .defineInRange("woodLossDb", (double) materials.woodDb(), 0.0, 200.0);
        SOLID_LOSS_DB = builder.comment("dB per block of stone, dirt and everything else solid")
                .defineInRange("solidLossDb", (double) materials.solidDb(), 0.0, 200.0);
        METAL_LOSS_DB = builder.comment("dB per block of metal: an enclosure of metal blocks shuts radio out")
                .defineInRange("metalLossDb", (double) materials.metalDb(), 0.0, 200.0);
        WATER_LOSS_DB = builder.comment("dB per block of water")
                .defineInRange("waterLossDb", (double) materials.waterDb(), 0.0, 200.0);
        builder.pop();

        builder.comment("Reflections").push("reflection");
        GROUND_REFLECTION = builder
                .comment("Ground bounce")
                .define("ground", true);
        BUILDING_REFLECTION = builder
                .comment("Wall bounce")
                .define("building", true);
        builder.pop();

        builder.comment("Hills, ridges and anything tall between two radios. Signals bend over the top of what is in the",
                "way, losing more the further it rises into the line of sight and the closer it stands to a radio.",
                "Each stretch of a link takes the easier way: through the blocks or over the top. A radio with",
                "something over its head (indoors, underground) has to get out through the blocks first.")
                .push("terrain");
        TERRAIN_ENABLED = builder
                .comment("Off: only blocks near the radios count, as building loss.")
                .define("enabled", true);
        WAVELENGTH_BLOCKS = builder
                .comment("Fallback wavelength")
                .defineInRange("wavelengthBlocks", PathLossCache.Settings.DEFAULTS.wavelengthBlocks(), 0.5, 30.0);
        WORLD_RADIUS_BLOCKS = builder
                .comment("Signals above 3 MHz treat the world as a planet this many blocks in radius, so the ground",
                        "curves away and even towers on mountains lose sight of each other. 0 keeps it flat.")
                .defineInRange("worldRadiusBlocks", TerrainProfile.WORLD_RADIUS_BLOCKS, 0.0, 1.0e9);
        REMEMBER_GROUND = builder
                .comment("Remember the height of the ground in chunks that are loaded, so a link longer than the",
                        "loaded area still meets the hills between its two ends. Without this, unloaded land counts",
                        "as open sky. Kept in data/openchannel/terrain in the world folder.")
                .define("rememberGround", true);
        ESTIMATE_UNGENERATED = builder
                .comment("For land that was never generated, ask the world generator how high the ground would be",
                        "(the same way villages are placed without generating chunks). Gives the real hills and",
                        "mountains, but no trees or buildings. Runs on a background thread.")
                .define("estimateUngenerated", true);
        TERRAIN_CELL_BLOCKS = builder
                .comment("How many blocks across one remembered square of ground is, a power of two. The highest",
                        "ground in the square is what blocks the signal. 8 costs a quarter of the memory, disk and",
                        "reads of 4 and loses little over long links; 4 is sharper near a radio. Changing this",
                        "throws away what was remembered with the old size.")
                .defineInRange("cellBlocks", PathLossCache.Settings.DEFAULTS.coarseCellBlocks(), 1, 16);
        FAR_EDGES = builder
                .comment("How many hills count on one link, away from the radios. Real radio is shadowed by the few",
                        "worst ridges on a path, not by every bump: over thousands of blocks, adding up every hill",
                        "would kill any link. The worst this many are counted.")
                .defineInRange("farEdges", PathLossCache.Settings.DEFAULTS.farEdges(), 1, 16);
        builder.pop();

        builder.comment("Audio pitch").push("audio");
        AUDIO_PITCH_EXAGGERATION = builder
                .comment("Pitch exaggeration")
                .defineInRange("pitchExaggeration", 100_000.0, 0.0, 10_000_000.0);
        AM_HIGH_PASS_HZ = builder
                .comment("The lowest voice frequency AM passes, in hertz. Lower lets more bass through and makes",
                        "AM fuller; higher makes the AM voice thinner and more tinny.")
                .defineInRange("amHighPassHz", DEFAULT_AM_HIGH_PASS_HZ, 0.0, 24_000.0);
        AM_LOW_PASS_HZ = builder
                .comment("The highest voice frequency AM passes, in hertz. Lower cuts more treble, so AM sounds",
                        "more muffled; higher makes it brighter.")
                .defineInRange("amLowPassHz", DEFAULT_AM_LOW_PASS_HZ, 0.0, 24_000.0);
        FM_HIGH_PASS_HZ = builder
                .comment("The lowest voice frequency FM passes, in hertz. Lower lets more bass through.")
                .defineInRange("fmHighPassHz", DEFAULT_FM_HIGH_PASS_HZ, 0.0, 24_000.0);
        FM_LOW_PASS_HZ = builder
                .comment("The highest voice frequency FM passes, in hertz. Lower cuts more treble.")
                .defineInRange("fmLowPassHz", DEFAULT_FM_LOW_PASS_HZ, 0.0, 24_000.0);
        AM_NOISE_GAIN = builder
                .comment("How much static AM adds to a voice: 0 is quiet apart from crackle, and higher makes the",
                        "hiss louder as the signal weakens.")
                .defineInRange("amNoiseGain", DEFAULT_AM_NOISE_GAIN, 0.0, 1.0);
        AM_CRACKLE_RATE = builder
                .comment("How often AM crackles on a weak signal: the chance of a crackle per sample, growing with",
                        "the weakness of the signal. 0 is a steady hiss with no crackle.")
                .defineInRange("amCrackleRate", DEFAULT_AM_CRACKLE_RATE, 0.0, 0.05);
        FM_CUTOUT_FLOOR = builder
                .comment("The quality at or below which FM cuts out to silence. Higher values cut out at better",
                        "signals, so the FM voice drops out sooner as it weakens.")
                .defineInRange("fmCutoutFloor", DEFAULT_FM_CUTOUT_FLOOR, 0.0, 0.95);
        FM_CUTOUT_CEIL = builder
                .comment("The quality at or above which FM is fully clear again. Higher values make the stutter",
                        "stretch over a longer part of the fade.")
                .defineInRange("fmCutoutCeil", DEFAULT_FM_CUTOUT_CEIL, 0.0, 0.95);
        builder.pop();

        builder.comment("What a handheld picks up around it while its holder talks").push("nearby");
        HEAR_YOURSELF = builder
                .comment("Hear your own voice from a placed radio you stand near")
                .define("hearYourself", Pickup.Settings.DEFAULTS.hearYourself());
        PICKUP_BLOCKS = builder
                .comment("How far a handheld picks up sound, in blocks. Sound gets quieter up to this distance.",
                        "0 turns off everything a handheld picks up, and the feedback too.")
                .defineInRange("pickupBlocks", Pickup.Settings.DEFAULTS.blocks(), 0.0, 48.0);
        PICKUP_VOICES = builder
                .comment("Pick up players talking nearby. Players in a closed voice chat group are never picked up.")
                .define("pickupVoices", Pickup.Settings.DEFAULTS.voices());
        PICKUP_PLACED_RADIOS = builder
                .comment("Pick up what placed radios nearby are playing, voices and stations")
                .define("pickupPlacedRadios", Pickup.Settings.DEFAULTS.placedRadios());
        WHISPER_SHARE = builder
                .comment("How much of pickupBlocks a whisper reaches. 1 is as far as a normal voice, 0 is never.")
                .defineInRange("whisperShare", Pickup.Settings.DEFAULTS.whisperShare(), 0.0, 1.0);
        TALKING_MILLIS = builder
                .comment("How long a handheld keeps listening after its holder's last sound, in milliseconds")
                .defineInRange("talkingMillis", Pickup.Settings.DEFAULTS.talkingMillis(), 50, 3_000);
        FEEDBACK_STRENGTH = builder
                .comment("How easily a voice echoes and howls when its holder talks near a placed radio that plays them.",
                        "Higher howls from further away, 0 turns it off.")
                .defineInRange("feedbackStrength", Pickup.Settings.DEFAULTS.feedbackStrength(), 0.0, 4.0);
        FEEDBACK_STARTS_AT = builder
                .comment("How loud the placed radio has to reach the handheld before it howls, from 0 to 1")
                .defineInRange("feedbackStartsAt", Pickup.Settings.DEFAULTS.feedbackStartsAt(), 0.0, 0.95);
        FEEDBACK_LOUDNESS = builder
                .comment("The loudest a howl gets. 1 is as loud as sound can be, so be careful with it.",
                        "Every player can turn it down further in the client config.")
                .defineInRange("feedbackLoudness", Howl.Settings.DEFAULTS.loudness(), 0.0, 1.0);
        FEEDBACK_PITCH_HZ = builder
                .comment("How high the howl is, in hertz. Every voice is a little higher or lower than this.")
                .defineInRange("feedbackPitchHz", Howl.Settings.DEFAULTS.pitchHz(), 100.0, 3_000.0);
        FEEDBACK_RING_SECONDS = builder
                .comment("How long it rings on after the voice stops, in seconds")
                .defineInRange("feedbackRingSeconds", Howl.Settings.DEFAULTS.ringSeconds(), 0.1, 5.0);
        FEEDBACK_QUIETEST = builder
                .comment("Sound quieter than this never rings, so a fan or a quiet room stays silent. 0 is no sound,",
                        "1 is as loud as sound can be, a normal voice is about 0.05.")
                .defineInRange("feedbackQuietest", Howl.Settings.DEFAULTS.quietest(), 0.0, 0.5);
        builder.pop();

        builder.comment("Limits that keep the simulation cheap on busy servers").push("performance");
        TRACE_BUDGET = builder
                .comment("Block and height reads per tick for building and terrain loss. When more links need checking,",
                        "the rest wait for the next ticks (people speaking go first) instead of slowing the server",
                        "down.")
                .defineInRange("traceBudget", PathLossCache.Settings.DEFAULTS.readBudget(), 100, 1_000_000);
        builder.comment("A radio under the ground (a cave, a cellar, a tunnel) cannot bend over a hill it is standing",
                "inside, and thirty blocks of stone is hopeless, so the way out is searched for: the cheapest path of",
                "blocks from the radio to the open air, the way you would walk out. Both ways are weighed and the",
                "better one counts, so an opening never makes a signal worse.").push("escape");
        ESCAPE_BLOCKS = builder
                .comment("How far from a buried radio to look for the way out, in blocks. 0 turns it off: a radio with",
                        "ground over its head then has to get out through the blocks.")
                .defineInRange("searchBlocks", Escape.Search.DEFAULTS.blocks(), 0.0, 64.0);
        TUNNEL_LOSS_PER_BLOCK = builder
                .comment("dB for each block of the way out, on top of what its material costs. A tunnel is a poor",
                        "waveguide: the deeper in a radio is, the less of it gets out, and deep underground nothing does.")
                .defineInRange("tunnelLossPerBlock", Escape.Search.DEFAULTS.tunnelLossPerBlock(), 0.0, 20.0);
        ESCAPE_READS = builder
                .comment("Blocks read in one go while feeling out a cave, at most. A cave bigger than this is felt out",
                        "over several ticks, answering more pessimistically until it is done.")
                .defineInRange("reads", Escape.Search.DEFAULTS.reads(), 0, 100_000);
        ESCAPE_HOLD_TICKS = builder
                .comment("How long a cave's ways out are kept before its blocks are read again, in ticks (20 = one",
                        "second). The whole cave is worked out at once and shared by every radio in it, so this is",
                        "how long it takes for a wall built across a cave mouth to be noticed.")
                .defineInRange("holdTicks", Escape.Search.DEFAULTS.holdTicks(), 1, 24_000);
        builder.pop();

        HEIGHT_READS_PER_LINK = builder
                .comment("Most ground heights read for the stretch of a link away from both radios. A link longer than",
                        "this many cells is sampled more thinly, so even a link across the whole world costs a few",
                        "hundred reads; thin sampling can step over a narrow ridge.")
                .defineInRange("heightReadsPerLink", PathLossCache.Settings.DEFAULTS.maxFarSamples(), 32, 8192);
        builder.pop();
        builder.pop();

        builder.comment("Antenna masts and the racks a mainframe can serve").push("hardware");
        LATTICE_NEEDS_SUPPORT = builder
                .comment("Whether a lattice tower needs solid blocks beside it to count above latticeFreeRise. Off, the whole",
                        "tower counts. Can be changed in game with /openchannel support on or off.")
                .define("latticeNeedsSupport", true);
        LATTICE_FREE_RISE = builder
                .comment("How far a lattice tower may rise above the last block it is braced to and still count as",
                        "mast, in blocks. Braced means a solid block beside it: a taller unbraced tower does not count.")
                .defineInRange("latticeFreeRise", AntennaMast.FREE_RISE, 1, AntennaMast.MOST_BLOCKS);
        RACK_CAPACITY = builder
                .comment("How many equipment racks one mainframe serves, counting racks joined to it by patch cable or",
                        "wired to it over Power Grid cable. Racks beyond this are neither counted nor powered.")
                .defineInRange("rackCapacity", MainframeBlock.MOST_RACKS, 1, 256);
        PATCH_CABLE_BLOCKS = builder
                .comment("How far a patch cable reaches, in blocks, in a straight line between the blocks it joins.",
                        "Cables already plugged in are left alone.")
                .defineInRange("patchCableBlocks", DEFAULT_PATCH_CABLE_BLOCKS, 1, 256);
        STATION_TRANSMITTERS = builder
                .comment("How many transmitters one radio station plays on at once, through splitters, and how many one",
                        "receiver repeats on. The nearest ones play and any more are left out. A station's screen says so.",
                        "Every transmitter costs the server a little each tick.")
                .defineInRange("stationTransmitters", DEFAULT_STATION_TRANSMITTERS, 1, MOST_STATION_TRANSMITTERS);
        ANCHOR_THIN_CABLES = builder
                .comment("How many patch cables or thin coax cables one cable anchor holds. Different cables share the",
                        "room: half the thin cables leaves room for half the hardline ones. If you lower a limit, cables",
                        "already on an anchor stay there and keep working. The anchor only takes no more until there is room.")
                .defineInRange("anchorThinCables", DEFAULT_ANCHOR_THIN_CABLES, 1, 64);
        ANCHOR_SHIELDED_CABLES = builder
                .comment("How many shielded coax cables one cable anchor holds.")
                .defineInRange("anchorShieldedCables", DEFAULT_ANCHOR_SHIELDED_CABLES, 1, 64);
        ANCHOR_HARDLINE_CABLES = builder
                .comment("How many hardline coax cables one cable anchor holds.")
                .defineInRange("anchorHardlineCables", DEFAULT_ANCHOR_HARDLINE_CABLES, 1, 64);
        builder.pop();

        builder.comment("Mains power, not used at the moment. Mainframes, racks and antennas always run.").push("power");
        MAINS_VOLTAGE = builder
                .comment("RMS voltage of the mains supply, in volts")
                .defineInRange("voltage", DEFAULT_MAINS_VOLTAGE, 1.0, 1_000_000.0);
        MAINS_FREQUENCY = builder
                .comment("Mains frequency, in hertz")
                .defineInRange("frequency", DEFAULT_MAINS_FREQUENCY, 1.0, 1_000.0);
        JOULES_PER_FE = builder
                .comment("Energy in one FE, in joules. At 1, a device drawing 20 W takes 1 FE a tick.")
                .defineInRange("joulesPerFe", DEFAULT_JOULES_PER_FE, 0.001, 1_000_000.0);
        MAINFRAME_WATTS = builder
                .comment("What a mainframe draws on its own, in watts")
                .defineInRange("mainframeWatts", DEFAULT_MAINFRAME_WATTS, 0.0, 1_000_000.0);
        MAINFRAME_WATTS_PER_RACK = builder
                .comment("What each equipment rack draws, in watts. Racks placed against each other draw as one group,",
                        "through the mainframe when the group touches one.")
                .defineInRange("mainframeWattsPerRack", DEFAULT_MAINFRAME_WATTS_PER_RACK, 0.0, 1_000_000.0);
        ANTENNA_WATTS = builder
                .comment("What an antenna with one block of mast draws, in watts. The draw grows with the square of the",
                        "mast: 3 blocks draw 9 times this, 5 blocks 25 times. Antennas on a site draw through its",
                        "mainframe, which pays for all of them.")
                .defineInRange("antennaWatts", DEFAULT_ANTENNA_WATTS, 0.0, 1_000_000.0);
        ANTENNAS_NEED_POWER = builder
                .comment("Whether antennas need mains power and draw power from their site or own feed. Turn off",
                        "to keep antennas running without power while mainframes and racks still need it.")
                .define("antennasNeedPower", true);
        builder.pop();

        SPEC = builder.build();
    }

    private OpenChannelConfig() {}

    public static final FrequencyBand DEFAULT_BAND =
            new FrequencyBand(Frequency.ofHundredths(53), Frequency.ofHundredths(16202)).only(BandPlan.DEFAULT);

    public static FrequencyBand bandOrDefault() {
        return SPEC.isLoaded() ? band() : DEFAULT_BAND;
    }

    public static SignalModel signalModel() {
        SignalModel legacy = SignalModel.forRange(HANDHELD_RANGE_BLOCKS.get(), CLEAR_MARGIN_DB.get(),
                OBSTRUCTION_RANGE_DB.get());
        return SignalModel.physical(legacy.transmitPowerDb(), CLEAR_MARGIN_DB.get(), OBSTRUCTION_RANGE_DB.get(),
                BandPlan.DEFAULT, new SignalModel.Receiver(TRANSMIT_POWER_DBM.get(), RECEIVER_NOISE_FIGURE_DB.get(),
                        RECEIVER_SENSITIVITY_DBM.get()));
    }

    public static BlockLoss.Materials blockMaterials() {
        return new BlockLoss.Materials(LIGHT_LOSS_DB.get().floatValue(), WOOD_LOSS_DB.get().floatValue(),
                SOLID_LOSS_DB.get().floatValue(), METAL_LOSS_DB.get().floatValue(), WATER_LOSS_DB.get().floatValue());
    }

    public static PathLossCache.Settings pathLossSettings() {
        PathLossCache.Settings defaults = PathLossCache.Settings.DEFAULTS;
        double wavelength = TERRAIN_ENABLED.get() ? WAVELENGTH_BLOCKS.get() : 0;
        return new PathLossCache.Settings(TRACE_BLOCKS.get(), FAN_BLOCKS.get(), wavelength, terrainCellBlocks(),
                FAR_EDGES.get(), HEIGHT_READS_PER_LINK.get(), TRACE_BUDGET.get(), defaults.maxAgeTicks(),
                defaults.moveBlocks(),
                new Escape.Search(ESCAPE_BLOCKS.get(), TUNNEL_LOSS_PER_BLOCK.get(), ESCAPE_READS.get(),
                        ESCAPE_HOLD_TICKS.get()),
                SCATTER_FLOOR_DB.get(), defaults.moveShare(), defaults.moveCapBlocks(), defaults.ageCapTicks(),
                defaults.idleShare(), defaults.mastsPerRadio(), GROUND_REFLECTION.get(), BUILDING_REFLECTION.get(),
                WORLD_RADIUS_BLOCKS.get() > 0 ? WORLD_RADIUS_BLOCKS.get() : Double.POSITIVE_INFINITY);
    }

    public static int terrainCellBlocks() {
        return Integer.highestOneBit(TERRAIN_CELL_BLOCKS.get());
    }

    private record Tunable(double minimum, double maximum, boolean named, FrequencyBand band) {}

    private static volatile Tunable tunable = new Tunable(0, 0, false, DEFAULT_BAND);

    public static FrequencyBand band() {
        double minimum = FREQUENCY_MINIMUM.get(), maximum = FREQUENCY_MAXIMUM.get();
        boolean named = NAMED_BANDS_ONLY.get();
        Tunable now = tunable;
        if (now.minimum() != minimum || now.maximum() != maximum || now.named() != named) {
            FrequencyBand whole = wholeBand();
            now = new Tunable(minimum, maximum, named, named ? whole.only(BandPlan.DEFAULT) : whole);
            tunable = now;
        }
        return now.band();
    }

    private static FrequencyBand wholeBand() {
        Frequency a = Frequency.ofHundredths((int) Math.round(FREQUENCY_MINIMUM.get() * 100));
        Frequency b = Frequency.ofHundredths((int) Math.round(FREQUENCY_MAXIMUM.get() * 100));
        if (a.compareTo(b) > 0) {
            OpenChannel.LOGGER.warn("frequency.minimum ({}) is above frequency.maximum ({}); swapping them", a, b);
            return new FrequencyBand(b, a);
        }
        return new FrequencyBand(a, b);
    }

    public static double audioPitchExaggeration() {
        return SPEC.isLoaded() ? AUDIO_PITCH_EXAGGERATION.get() : 100_000.0;
    }

    public static double amHighPassHz() {
        return SPEC.isLoaded() ? AM_HIGH_PASS_HZ.get() : DEFAULT_AM_HIGH_PASS_HZ;
    }

    public static double amLowPassHz() {
        return SPEC.isLoaded() ? AM_LOW_PASS_HZ.get() : DEFAULT_AM_LOW_PASS_HZ;
    }

    public static double fmHighPassHz() {
        return SPEC.isLoaded() ? FM_HIGH_PASS_HZ.get() : DEFAULT_FM_HIGH_PASS_HZ;
    }

    public static double fmLowPassHz() {
        return SPEC.isLoaded() ? FM_LOW_PASS_HZ.get() : DEFAULT_FM_LOW_PASS_HZ;
    }

    public static double amNoiseGain() {
        return SPEC.isLoaded() ? AM_NOISE_GAIN.get() : DEFAULT_AM_NOISE_GAIN;
    }

    public static double amCrackleRate() {
        return SPEC.isLoaded() ? AM_CRACKLE_RATE.get() : DEFAULT_AM_CRACKLE_RATE;
    }

    public static double fmCutoutFloor() {
        return SPEC.isLoaded() ? FM_CUTOUT_FLOOR.get() : DEFAULT_FM_CUTOUT_FLOOR;
    }

    public static double fmCutoutCeil() {
        return SPEC.isLoaded() ? FM_CUTOUT_CEIL.get() : DEFAULT_FM_CUTOUT_CEIL;
    }

    public static Pickup.Settings pickup() {
        if (!SPEC.isLoaded()) return Pickup.Settings.DEFAULTS;
        return new Pickup.Settings(HEAR_YOURSELF.get(), PICKUP_BLOCKS.get(), PICKUP_VOICES.get(),
                PICKUP_PLACED_RADIOS.get(), WHISPER_SHARE.get(), TALKING_MILLIS.get(), FEEDBACK_STRENGTH.get(),
                FEEDBACK_STARTS_AT.get());
    }

    public static Howl.Settings howl() {
        if (!SPEC.isLoaded()) return Howl.Settings.DEFAULTS;
        return new Howl.Settings(FEEDBACK_LOUDNESS.get(), FEEDBACK_PITCH_HZ.get(), FEEDBACK_RING_SECONDS.get(),
                FEEDBACK_QUIETEST.get());
    }

    public static double mainsVoltage() {
        return SPEC.isLoaded() ? MAINS_VOLTAGE.get() : DEFAULT_MAINS_VOLTAGE;
    }

    public static double mainsFrequency() {
        return SPEC.isLoaded() ? MAINS_FREQUENCY.get() : DEFAULT_MAINS_FREQUENCY;
    }

    public static double joulesPerFe() {
        return SPEC.isLoaded() ? JOULES_PER_FE.get() : DEFAULT_JOULES_PER_FE;
    }

    public static double mainframeWatts(int racks) {
        return (SPEC.isLoaded() ? MAINFRAME_WATTS.get() : DEFAULT_MAINFRAME_WATTS) + rackWatts(racks);
    }

    public static double antennaWatts(int mastBlocks) {
        int mast = Math.max(1, mastBlocks);
        return (SPEC.isLoaded() ? ANTENNA_WATTS.get() : DEFAULT_ANTENNA_WATTS) * mast * mast;
    }

    public static boolean antennasNeedPower() {
        return !SPEC.isLoaded() || ANTENNAS_NEED_POWER.get();
    }

    public static int latticeFreeRise() {
        if (!SPEC.isLoaded()) return AntennaMast.FREE_RISE;
        return LATTICE_NEEDS_SUPPORT.get() ? LATTICE_FREE_RISE.get() : AntennaMast.MOST_BLOCKS;
    }

    public static int rackCapacity() {
        return SPEC.isLoaded() ? RACK_CAPACITY.get() : MainframeBlock.MOST_RACKS;
    }

    public static int patchCableBlocks() {
        return SPEC.isLoaded() ? PATCH_CABLE_BLOCKS.get() : DEFAULT_PATCH_CABLE_BLOCKS;
    }

    public static int stationTransmitters() {
        return SPEC.isLoaded() ? STATION_TRANSMITTERS.get() : DEFAULT_STATION_TRANSMITTERS;
    }

    public static int anchorCables(Feeder coax) {
        boolean loaded = SPEC.isLoaded();
        return switch (coax) {
            case NONE, THIN -> loaded ? ANCHOR_THIN_CABLES.get() : DEFAULT_ANCHOR_THIN_CABLES;
            case SHIELDED -> loaded ? ANCHOR_SHIELDED_CABLES.get() : DEFAULT_ANCHOR_SHIELDED_CABLES;
            case HARDLINE -> loaded ? ANCHOR_HARDLINE_CABLES.get() : DEFAULT_ANCHOR_HARDLINE_CABLES;
        };
    }

    public static double rackWatts(int racks) {
        return (SPEC.isLoaded() ? MAINFRAME_WATTS_PER_RACK.get() : DEFAULT_MAINFRAME_WATTS_PER_RACK) * racks;
    }
}

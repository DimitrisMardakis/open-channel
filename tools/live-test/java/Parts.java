package dev.openchannel.livetest;

import dev.openchannel.block.PanelBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.draft.DraftAntenna;
import dev.openchannel.draft.DraftPayloads;
import dev.openchannel.draft.DraftPin;
import dev.openchannel.draft.DraftingTableBlockEntity;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.modules.LinkTester;
import dev.openchannel.rack.modules.Scrambler;
import dev.openchannel.radio.LinkCheck;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static dev.openchannel.livetest.LiveTest.*;

final class Parts {
    private Parts() {}

    static void play(String part) throws Exception {
        switch (part) {
            case "voice" -> voice();
            case "chain" -> chain();
            case "casts" -> casts();
            case "am" -> am();
            case "sound" -> sound();
            case "load" -> load();
            case "radio" -> radio();
            default -> throw new IllegalArgumentException(part);
        }
    }

    private static void radio() {
        BlockPos at = new BlockPos(4, Rig.GROUND + 3, 4);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            run(() -> level().setBlockAndUpdate(at, dev.openchannel.registry.ModBlocks.RADIO.get().defaultBlockState()
                    .setValue(dev.openchannel.block.RadioBlock.FACING, facing)));
            for (Direction face : Direction.values()) {
                Vec3 aim = at.getCenter().add(0, face.getAxis().isVertical() ? 0 : -0.25, 0);
                eye = aim.add(Vec3.atLowerCornerOf(face.getNormal()).scale(1.6));
                look = aim;
                LiveTest.follow();
                for (int i = 0; i < 100 && MC.submit(() -> MC.level.getBlockEntity(at) == null).join(); i++) sleep(100);
                ticks(8);
                String seen = MC.submit(() -> {
                    MC.player.getInventory().selected = 8;
                    if (!(MC.hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(at)) return "" + MC.hitResult;
                    MC.gameMode.useItemOn(MC.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                    return "" + hit.getDirection();
                }).join();
                ticks(8);
                check("a radio facing " + facing + ", looked at and clicked from " + face, seen.equals("" + face), "hit side: " + seen);
                if (facing == Direction.NORTH) shot("from_" + face);
            }
        }
    }

    private static DummyRadio dummy(String name, double x, double z, int hundredths) {
        return ask(() -> new DummyRadio(level(), name, x, Rig.GROUND, z, hundredths));
    }

    private static Rig rig(String name, int x, int z, int height, Rig.Top top) {
        return ask(() -> new Rig(level(), name, x, z, height, top));
    }

    private static void repeater(Rig rig, int hears, int sends) {
        run(() -> {
            rig.put(rig.rack(0), 0, ModItems.RECEIVER.get(), hears);
            rig.put(rig.rack(0), 2, ModItems.TRANSMITTER.get(), sends);
            rig.put(rig.rack(1), 0, ModItems.DUPLEXER.get(), 0);
        });
        ticks(30);
        run(() -> {
            rig.cable(rig.port(rig.rack(0), 0, "RF"), rig.port(rig.rack(1), 0, "RX"));
            rig.cable(rig.port(rig.rack(0), 2, "RF"), rig.port(rig.rack(1), 0, "TX"));
            rig.cable(rig.port(rig.rack(1), 0, "Antenna"), rig.line("RF"));
            rig.cable(rig.port(rig.rack(0), 0, "Audio"), rig.port(rig.rack(0), 2, "Audio"));
        });
    }

    private static void studio(Rig rig, String file, int hundredths) {
        run(() -> {
            rig.put(rig.rack(0), 0, ModItems.TRANSMITTER.get(), hundredths);
            rig.station(rig.name, file, hundredths, 0);
        });
        ticks(30);
        run(() -> {
            rig.cable(rig.plug(0), rig.port(rig.rack(0), 0, "Audio"));
            rig.cable(rig.port(rig.rack(0), 0, "RF"), rig.line("RF"));
        });
    }

    private static void code(int code) {
        run(() -> DummyRadio.lock(me(), code));
    }

    private static void voice() {
        Rig cast = rig("Dipole", 0, 3000, 30, Rig.Top.DIPOLE), one = rig("Repeater", 0, 6000, 30, Rig.Top.DIPOLE);
        Rig apart = rig("Apart", 0, 9000, 30, Rig.Top.DIPOLE), locked = rig("Locked", 0, 12000, 30, Rig.Top.DIPOLE);
        studio(cast, "tone_900.wav", 9830);
        repeater(one, 9830, 9890);
        BlockPos far = apart.foot.offset(9, 1, 5);
        run(() -> {
            apart.station("Apart", "tone_1300.wav", 9830, 0);
            locked.station("Locked", "tone_1100.wav", 9830, 0);
            apart.put(far, 0, ModItems.TRANSMITTER.get(), 9830);
            locked.put(locked.rack(0), 0, ModItems.TRANSMITTER.get(), 9830);
            locked.put(locked.rack(0), 2, ModItems.SCRAMBLER.get(), 0);
            Scrambler.setCode(locked.place(locked.rack(0)), 2, new ScrambleCode(4711));
        });
        ticks(30);
        run(() -> {
            apart.cable(apart.port(far, 0, "RF"), apart.line("RF"));
            apart.cable(apart.plug(0), apart.port(far, 0, "Audio"));
            locked.cable(locked.plug(0), locked.port(locked.rack(0), 2, "B"));
            locked.cable(locked.port(locked.rack(0), 2, "A"), locked.port(locked.rack(0), 0, "Audio"));
            locked.cable(locked.port(locked.rack(0), 0, "RF"), locked.line("RF"));
        });

        DummyRadio anna = dummy("Anna", 100, 0, 9830);
        stand(0, 0);
        silent("nobody talks: nothing to hear");
        anna.tone(700);
        hears("a voice from handheld to handheld, 100 blocks", 700);
        sample("handheld_100_blocks_fm", anna, 700);
        run(() -> anna.tune(9850));
        silent("the sender is one channel higher: nothing to hear");
        run(() -> anna.tune(9830));

        run(() -> anna.code(1234));
        code(1234);
        hears("scrambler, the same code on both ends", 700);
        sample("scrambler_same_code", anna, 700);
        code(1235);
        garble("scrambler, one wheel wrong", 700);
        sample("scrambler_wrong_code", anna, 700);
        code(0);
        garble("scrambler, no code on my end", 700);
        run(() -> anna.code(0));
        code(1234);
        hears("scrambler, a sender without a code is still heard", 700);
        code(0);
        anna.hush();

        stand(0, 2600);
        hears("FM station with a dipole, 400 blocks", 900);
        run(() -> cast.top(Rig.Top.BARE));
        silent("FM station with the dipole taken off");
        run(() -> cast.top(Rig.Top.DIPOLE));
        hears("FM station with the dipole back on", 900);

        run(() -> anna.move(-60, Rig.GROUND, 6000));
        stand(60, 6000);
        tune(9890);
        anna.tone(700);
        hears("one-tower repeater, 3 channels apart", 700);
        run(() -> {
            one.tune(one.rack(0), 2, 9870);
        });
        tune(9870);
        silent("one-tower repeater, 2 channels apart: the receiver is deaf");
        measured("what the landline rack says then", ask(() -> one.display(one.line(), 0)));
        run(() -> one.tune(one.rack(0), 2, 9890));
        tune(9890);
        hears("one-tower repeater, back to 3 channels", 700);
        anna.hush();

        tune(9830);
        stand(0, 9150);
        hears("a transmitter in a rack that is only joined by patch cable", 1300);
        stand(0, 12150);
        garble("a station behind a Scrambler module, no code on my radio", 1100);
        code(4711);
        hears("a station behind a Scrambler module, with its code", 1100);
    }

    private static void chain() {
        Rig first = rig("First", 0, 0, 30, Rig.Top.DIPOLE), second = rig("Second", 1200, 0, 30, Rig.Top.DIPOLE);
        Rig third = rig("Third", 2400, 0, 30, Rig.Top.DIPOLE);
        repeater(first, 9110, 9310);
        repeater(second, 9310, 9510);
        repeater(third, 9510, 9710);
        DummyRadio anna = dummy("Anna", -60, 0, 9110), carl = dummy("Carl", 2350, 30, 9710);
        stand(2460, 0);
        tune(9710);
        anna.tone(700);
        hears("a voice through three repeaters, 2520 blocks away", 700);
        sample("three_repeaters", anna, 700);
        var end = ask(() -> voiceHeard(anna.id()).getOrDefault(me().getUUID(), Map.of()).get(9710));
        check("three repeaters keep 98% each", end != null && end.quality() > 0.9, String.valueOf(end));
        run(() -> second.power(second.rack(0), 2, false));
        if (end == null) {
            measured("why", String.join("; ", db(ping(first, second, 9310)), db(ping(second, third, 9510)),
                    ask(() -> voiceHeard(anna.id())).toString(), ask(() -> first.display(first.line(), 0)),
                    ask(() -> second.display(second.line(), 0)), ask(() -> third.display(third.line(), 0))));
        }
        silent("the middle transmitter switched off");
        run(() -> second.power(second.rack(0), 2, true));
        hears("and on again", 700);
        run(() -> anna.code(2222));
        garble("a scrambled voice through three repeaters, no code", 700);
        code(2222);
        hears("a scrambled voice through three repeaters, right code", 700);
        run(() -> anna.code(0));
        code(0);

        run(second::letGo);
        long stop = System.currentTimeMillis() + 40_000;
        while (ask(() -> level().isLoaded(second.foot)) && System.currentTimeMillis() < stop) sleep(250);
        boolean loaded = ask(() -> level().isLoaded(second.foot));
        check("the middle tower's land is unloaded", !loaded, "loaded: " + loaded);
        sleep(3000);
        hears("three repeaters while the middle one is unloaded", 700);
        check("and it is still unloaded", !ask(() -> level().isLoaded(second.foot)), "after listening");

        run(() -> anna.move(-400, Rig.GROUND, 0));
        measured("a handheld 400 blocks from the first repeater", heardAt(anna, 9710));
        run(() -> anna.move(-60, Rig.GROUND, 0));
        run(carl::leave);
        for (int i = 0; i < 3; i++) stationless(anna);
    }

    private static void stationless(DummyRadio anna) {
        sleep(500);
        anna.hush();
        silent("silence when the sender lets go");
        anna.tone(700);
        hears("and heard again", 700);
    }

    private static String heardAt(DummyRadio from, int hundredths) {
        sleep(3000);
        var there = ask(() -> voiceHeard(from.id()).getOrDefault(me().getUUID(), Map.of()).get(hundredths));
        return there == null ? "not heard" : there.toString();
    }

    private static void casts() throws Exception {
        Rig both = rig("Both", 0, 0, 30, Rig.Top.DIPOLE), three = rig("Three", 0, 3000, 30, Rig.Top.DIPOLE);
        Rig split = rig("Split", 0, 6000, 30, Rig.Top.DIPOLE), gain = rig("Gain", 0, 9000, 30, Rig.Top.DIPOLE);
        studio(gain, "tone_900.wav", 9800);
        run(() -> {
            both.station("Both", "tone_700.wav", 9830, 0);
            three.station("One", "tone_700.wav", 9830, 0);
            three.station("Two", "tone_1100.wav", 10110, 1);
            three.station("Am", "tone_1700.wav", 100, 2);
            both.put(both.rack(0), 0, ModItems.TRANSMITTER.get(), 9830);
            both.put(both.rack(0), 2, ModItems.TRANSMITTER.get(), 100);
            both.put(both.rack(1), 0, ModItems.FULL_BLOCK_RACK.get(), 0);
            both.put(both.rack(2), 0, ModItems.DIPLEXER.get(), 0);
            three.put(three.rack(0), 0, ModItems.TRANSMITTER.get(), 9830);
            three.put(three.rack(0), 2, ModItems.TRANSMITTER.get(), 10110);
            three.put(three.rack(1), 0, ModItems.TRANSMITTER.get(), 100);
            three.put(three.rack(2), 0, ModItems.COMBINER.get(), 0);
            three.put(three.rack(3), 0, ModItems.DIPLEXER.get(), 0);
            split.secondTower();
            split.put(split.rack(0), 0, ModItems.RECEIVER.get(), 9110);
            split.put(split.rack(0), 2, ModItems.TRANSMITTER.get(), 9510);
            split.put(split.rack(1), 0, ModItems.TRANSMITTER.get(), 10310);
            split.put(split.rack(2), 0, ModItems.FULL_BLOCK_RACK.get(), 0);
            split.put(split.rack(3), 0, ModItems.DUPLEXER.get(), 0);
        });
        ticks(30);
        run(() -> {
            both.cable(both.plug(0), both.port(both.rack(1), 0, "In"));
            both.cable(both.port(both.rack(1), 0, "Out 1"), both.port(both.rack(0), 0, "Audio"));
            both.cable(both.port(both.rack(1), 0, "Out 2"), both.port(both.rack(0), 2, "Audio"));
            both.cable(both.port(both.rack(0), 0, "RF"), both.port(both.rack(2), 0, "A"));
            both.cable(both.port(both.rack(0), 2, "RF"), both.port(both.rack(2), 0, "B"));
            both.cable(both.port(both.rack(2), 0, "Common"), both.line("RF"));

            three.cable(three.plug(0), three.port(three.rack(0), 0, "Audio"));
            three.cable(three.plug(1), three.port(three.rack(0), 2, "Audio"));
            three.cable(three.plug(2), three.port(three.rack(1), 0, "Audio"));
            three.cable(three.port(three.rack(0), 0, "RF"), three.port(three.rack(2), 0, "In 1"));
            three.cable(three.port(three.rack(0), 2, "RF"), three.port(three.rack(2), 0, "In 2"));
            three.cable(three.port(three.rack(2), 0, "Antenna"), three.port(three.rack(3), 0, "A"));
            three.cable(three.port(three.rack(1), 0, "RF"), three.port(three.rack(3), 0, "B"));
            three.cable(three.port(three.rack(3), 0, "Common"), three.line("RF"));

            split.cable(split.port(split.rack(0), 0, "RF"), split.port(split.rack(3), 0, "RX"));
            split.cable(split.port(split.rack(0), 2, "RF"), split.port(split.rack(3), 0, "TX"));
            split.cable(split.port(split.rack(3), 0, "Antenna"), split.line("RF"));
            split.cable(split.port(split.rack(0), 0, "Audio"), split.port(split.rack(2), 0, "In"));
            split.cable(split.port(split.rack(2), 0, "Out 1"), split.port(split.rack(0), 2, "Audio"));
            split.cable(split.port(split.rack(2), 0, "Out 2"), split.port(split.rack(1), 0, "Audio"));
            split.cable(split.port(split.rack(1), 0, "RF"), split.port(split.rack(5), 0, "RF"));
        });
        stand(200, 0);
        hears("simulcast, one station on FM", 700);
        tune(100);
        hears("simulcast, the same station on AM", 700);
        run(() -> both.power(both.rack(0), 0, false));
        hears("simulcast, AM goes on when FM is switched off", 700);
        tune(9830);
        silent("simulcast, FM is off");

        stand(200, 3000);
        hears("three stations on one tower, the first on FM", 700);
        tune(10110);
        hears("three stations on one tower, the second on FM", 1100);
        tune(100);
        hears("three stations on one tower, the third on AM", 1700);

        DummyRadio anna = dummy("Anna", -60, 6000, 9110);
        stand(80, 6000);
        anna.tone(900);
        tune(9510);
        hears("a repeater on two transmitters, the first tower", 900);
        tune(10310);
        hears("a repeater on two transmitters, the second tower", 900);
        run(() -> split.power(split.rack(0), 2, false));
        hears("the second goes on when the first is switched off", 900);
        tune(9510);
        silent("and the first is quiet");
        anna.hush();

        DummyRadio probe = dummy("Probe", 500, 9000, 9800);
        stand(490, 9000);
        tune(9800);
        Map<Rig.Top, Float> spare = new TreeMap<>();
        for (Rig.Top top : List.of(Rig.Top.DIPOLE, Rig.Top.TWO_SECTIONS, Rig.Top.THREE_SECTIONS)) {
            run(() -> gain.top(top));
            hears("a station on " + top.name().toLowerCase(Locale.ROOT).replace('_', ' ') + ", 490 blocks", 900);
            sleep(2500);
            Strength there = ask(() -> stationsHeard().getOrDefault(probe.id(), Map.of()).get(9800));
            spare.put(top, there == null ? Float.NaN : there.spareDb());
        }
        float two = spare.get(Rig.Top.TWO_SECTIONS) - spare.get(Rig.Top.DIPOLE);
        float all = spare.get(Rig.Top.THREE_SECTIONS) - spare.get(Rig.Top.DIPOLE);
        check("collinear sections add signal on the ground at 500 blocks", two > 1 && all > two, String.format(Locale.ROOT,
                "dipole %.1f dB to spare, two sections %+.1f, three %+.1f", spare.get(Rig.Top.DIPOLE), two, all));

        table();
    }

    private static void table() throws Exception {
        BlockPos at = new BlockPos(490, Rig.GROUND, 9003);
        run(() -> level().setBlockAndUpdate(at, ModBlocks.DRAFTING_TABLE.get().defaultBlockState()));
        DummyRadio bob = dummy("Bob", 491, 9004, 9800);
        keepScreens = true;
        run(() -> DraftPayloads.open(me(), (DraftingTableBlockEntity) level().getBlockEntity(at)));
        sleep(1500);
        AtomicReference<List<DraftPin>> seen = new AtomicReference<>(List.of());
        var before = DraftPayloads.planShown;
        DraftPayloads.planShown = plan -> {
            seen.set(plan.pins());
            before.accept(plan);
        };
        DraftPin pin = new DraftPin(UUID.randomUUID(), "Bob's hill", 540, 9030, DraftAntenna.DIPOLE,
                dev.openchannel.radio.Frequency.ofHundredths(9800), 30, 0, Feeder.HARDLINE);
        run(() -> bob.player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new DraftPayloads.Put(at, pin))));
        sleep(1500);
        check("a pin another player puts on the drafting table shows up on my open map",
                seen.get().stream().anyMatch(one -> one.name().equals("Bob's hill")), "pins sent to me: " + seen.get().size()
                        + ", window open: " + (MC.screen == null ? "none" : MC.screen.getClass().getSimpleName()));
        shot("two_players_one_table");
        run(() -> bob.player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new DraftPayloads.Remove(at, pin.id()))));
        sleep(1000);
        check("and goes away when they take it off", seen.get().isEmpty(), "pins left: " + seen.get().size());
        DraftPayloads.planShown = before;
        MC.submit(() -> MC.setScreen(null)).join();
        keepScreens = false;
    }

    private static String line(Map<Integer, Strength> heard) {
        List<String> out = new ArrayList<>();
        new TreeMap<>(heard).forEach((at, one) -> out.add(String.format(Locale.ROOT, "%d: %.1f", at, one.spareDb())));
        return out.isEmpty() ? "nowhere" : String.join(", ", out);
    }

    private static int last(Map<Integer, Strength> heard) {
        return heard.keySet().stream().mapToInt(Integer::intValue).max().orElse(0);
    }

    private static void am() {
        int[] distances = {50, 100, 200, 300, 400, 500, 600, 700, 800, 1000, 1250, 1500, 2000, 2500, 3000, 3500, 4000, 5000, 6000};
        int[] heights = {25, 50, 100}, sizes = {99, 100, 101}, ranges = {53, 102, 170}, mhz = {9830};
        for (int i = 0; i < 3; i++) studio(rig("Tall" + heights[i], 0, 60 * i, heights[i], Rig.Top.BARE), "tone_700.wav", sizes[i]);
        for (int i = 0; i < 3; i++) studio(rig("Range" + ranges[i], 0, -60 - 60 * i, 50, Rig.Top.BARE), "tone_700.wav", ranges[i]);
        studio(rig("Fm", 0, -300, 50, Rig.Top.DIPOLE), "tone_900.wav", mhz[0]);
        int[] carried = {53, 99, 100, 101, 102, 170, 9830};
        List<DummyRadio> probes = new ArrayList<>();
        for (int distance : distances) {
            DummyRadio probe = dummy("P" + distance, distance, 0, carried[0]);
            run(() -> {
                for (int i = 1; i < carried.length; i++) probe.player.getInventory().setItem(i, DummyRadio.radio(carried[i]));
            });
            probes.add(probe);
        }
        sleep(15_000);
        Map<Integer, Map<Integer, Strength>> curves = new TreeMap<>();
        ask(() -> stationsHeard()).forEach((holder, heard) -> {
            for (int i = 0; i < probes.size(); i++) {
                if (!probes.get(i).id().equals(holder)) continue;
                int distance = distances[i];
                heard.forEach((frequency, one) -> curves.computeIfAbsent(frequency, key -> new TreeMap<>()).put(distance, one));
            }
        });
        for (int i = 0; i < 3; i++) measured(heights[i] + " blocks tall on " + sizes[i] * 10 + " kHz, dB to spare by distance",
                line(curves.getOrDefault(sizes[i], Map.of())));
        boolean best50 = curves.getOrDefault(100, Map.of()).entrySet().stream().allMatch(one ->
                one.getValue().spareDb() > at(curves, 99, one.getKey(), -99) && one.getValue().spareDb() > at(curves, 101, one.getKey(), -99));
        float low = at(curves, 99, 400), best = at(curves, 100, 400), high = at(curves, 101, 400);
        check("50 blocks is the best height at 1000 kHz at every distance", best50 && best > low && best > high,
                String.format(Locale.ROOT, "at 400 blocks: 25 tall %.1f, 50 tall %.1f, 100 tall %.1f", low, best, high));
        for (int frequency : ranges) measured("AM range of a 50 block tower to a handheld on " + frequency * 10 + " kHz",
                "last heard at " + last(curves.getOrDefault(frequency, Map.of())) + " blocks (" + line(curves.getOrDefault(frequency, Map.of())) + ")");
        measured("FM range of a 50 block tower to a handheld on 98.3 MHz", "last heard at "
                + last(curves.getOrDefault(9830, Map.of())) + " blocks (" + line(curves.getOrDefault(9830, Map.of())) + ")");
        tune(102);
        int edge = curves.getOrDefault(102, Map.of()).entrySet().stream().filter(one -> one.getValue().spareDb() >= 6)
                .mapToInt(Map.Entry::getKey).max().orElse(50);
        stand(edge, 0);
        hears("AM where 6 dB is left, " + edge + " blocks", 700);
        Ear.Heard weak = listen(3000);
        Ear.save(weak.longest(), Path.of("results", "am_edge_of_range.wav"));
        int past = last(curves.getOrDefault(102, Map.of())) * 3 / 2;
        stand(past, 0);
        silent("AM well past the last distance, " + past + " blocks");
        run(() -> probes.forEach(DummyRadio::leave));

        towers();
        hands();
    }

    private static float at(Map<Integer, Map<Integer, Strength>> curves, int frequency, int distance) {
        Strength one = curves.getOrDefault(frequency, Map.of()).get(distance);
        return one == null ? Float.NaN : one.spareDb();
    }

    private static float at(Map<Integer, Map<Integer, Strength>> curves, int frequency, int distance, float otherwise) {
        float there = at(curves, frequency, distance);
        return Float.isNaN(there) ? otherwise : there;
    }

    private static String db(LinkCheck.Ping ping) {
        return Double.isFinite(ping.there()) ? String.format(Locale.ROOT, "%.1f dB (%s)", ping.there(), ping.answer()) : ping.answer().toString();
    }

    private static void towers() {
        Rig sender = rig("AmSends", 0, 20_000, 50, Rig.Top.BARE);
        studio(sender, "tone_700.wav", 100);
        List<Rig> ends = new ArrayList<>();
        List<DummyRadio> probes = new ArrayList<>();
        int[] far = {1000, 2000, 3000, 4000};
        for (int x : far) {
            Rig end = rig("Am" + x, x, 20_000, 50, Rig.Top.BARE);
            run(() -> end.put(end.rack(0), 0, ModItems.RECEIVER.get(), 100));
            ticks(30);
            run(() -> {
                end.cable(end.port(end.rack(0), 0, "RF"), end.line("RF"));
                end.answers("Am" + x);
            });
            ends.add(end);
            probes.add(dummy("Q" + x, x, 20_020, 100));
        }
        Rig gone = rig("Gone", 6000, 24_300, 30, Rig.Top.DIPOLE);
        rig("InTheWay", 2000, 24_300, 30, Rig.Top.DIPOLE);
        rig("TallInTheWay", 4000, 24_300, 45, Rig.Top.DIPOLE);
        ticks(40);
        run(gone::letGo);
        List<Rig> here = new ArrayList<>(), there = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            here.add(rig("FmHere" + i, 2000 * i, 24_000, 30, Rig.Top.DIPOLE));
            there.add(rig("FmThere" + i, 2000 * i, 24_600, 30, Rig.Top.DIPOLE));
        }
        for (Rig one : here) studio(one, "tone_700.wav", 9110);
        for (Rig one : there) {
            run(() -> one.put(one.rack(0), 0, ModItems.RECEIVER.get(), 9110));
            ticks(30);
            run(() -> {
                one.cable(one.port(one.rack(0), 0, "RF"), one.line("RF"));
                one.answers(one.name);
            });
        }
        sleep(8000);
        List<String> pings = new ArrayList<>();
        var heard = ask(() -> stationsHeard());
        for (int i = 0; i < far.length; i++) {
            Strength hand = heard.getOrDefault(probes.get(i).id(), Map.of()).get(100);
            pings.add(far[i] + " blocks: to a tower " + db(ping(sender, ends.get(i), 100)) + ", to a handheld "
                    + (hand == null ? "lost" : String.format(Locale.ROOT, "%.1f dB", hand.spareDb())));
        }
        measured("AM 1000 kHz, tower to tower against tower to handheld", String.join("; ", pings));
        LinkCheck.Ping free = ping(here.get(0), there.get(0), 9110), same = ping(here.get(1), there.get(1), 9110),
                tall = ping(here.get(2), there.get(2), 9110);
        boolean loaded = ask(() -> level().isLoaded(gone.foot));
        LinkCheck.Ping away = ping(here.get(3), there.get(3), 9110);
        check("a third tower halfway in unloaded land does not weaken an FM link", !loaded && Math.abs(free.there() - away.there()) < 1,
                "without it " + db(free) + ", with one just as tall " + db(away) + ", loaded: " + loaded);
        check("a third tower halfway in loaded land does not weaken an FM link", Math.abs(free.there() - same.there()) < 1
                && Math.abs(free.there() - tall.there()) < 1, "without it " + db(free) + ", with one just as tall " + db(same)
                + ", with one 15 blocks taller " + db(tall));
    }

    private static void hands() {
        int[] near = {2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 50, 100, 130, 160, 180, 200, 220, 240, 260, 280, 300, 350};
        int[] bands = {53, 100, 170, 9830};
        DummyRadio talker = dummy("Talker", 0, 30_000, bands[0]);
        List<DummyRadio> probes = new ArrayList<>();
        for (int distance : near) probes.add(dummy("H" + distance, distance, 30_000, bands[0]));
        run(() -> {
            List<DummyRadio> all = new ArrayList<>(probes);
            all.add(talker);
            for (DummyRadio one : all) for (int i = 1; i < bands.length; i++) one.player.getInventory().setItem(i, DummyRadio.radio(bands[i]));
        });
        talker.tone(700);
        sleep(8000);
        for (int band : bands) {
            run(() -> talker.player.getInventory().clearContent());
            run(() -> talker.player.getInventory().setItem(0, DummyRadio.radio(band)));
            sleep(4000);
            var heard = ask(() -> voiceHeard(talker.id()));
            Map<Integer, Strength> curve = new TreeMap<>();
            for (int i = 0; i < near.length; i++) {
                Strength one = heard.getOrDefault(probes.get(i).id(), Map.of()).get(band);
                if (one != null) curve.put(near[i], one);
            }
            measured("handheld to handheld on " + (band < 1000 ? band * 10 + " kHz" : band / 100.0 + " MHz"),
                    "last heard at " + last(curve) + " blocks (" + line(curve) + ")");
        }
        talker.hush();
    }

    private static Vec3 face(BlockPos rack, double u, double v) {
        return RackFace.point(rack, Direction.NORTH, u, v, 0);
    }

    private static void lookAt(BlockPos rack, double v, double away) {
        look = face(rack, 8, v);
        eye = look.add(0, 0.05, -away);
        LiveTest.follow();
        for (int i = 0; i < 150 && MC.submit(() -> MC.level.getBlockEntity(rack) == null).join(); i++) sleep(100);
        ticks(10);
        sleep(700);
    }

    private static final List<String> MARKS = new ArrayList<>();

    static long written() {
        try {
            return Files.size(Path.of("game_sound.wav"));
        } catch (IOException e) {
            return 0;
        }
    }

    private static void recorded(String name, double pitch, long from) {
        sleep(1200);
        long to = written();
        try (var sound = new java.io.RandomAccessFile("game_sound.wav", "r")) {
            Files.createDirectories(Path.of("results"));
            byte[] head = new byte[200], heard = new byte[(int) (to - from)];
            sound.readFully(head);
            sound.seek(from);
            sound.readFully(heard);
            Files.write(Path.of("results", "head.raw"), head);
            Files.write(Path.of("results", "heard_" + MARKS.size() + ".raw"), heard);
            MARKS.add(name + ";" + pitch + ";" + from);
            Files.write(Path.of("results", "marks.txt"), MARKS);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void go(Rig rig, DummyRadio hand, String control, int steps) {
        run(() -> rig.turn(rig.rack(0), 0, control, steps, hand.player));
        ticks(3);
    }

    private static String waitFor(Rig rig) {
        String shown = "";
        for (int i = 0; i < 100; i++) {
            shown = ask(() -> rig.display(rig.rack(0), 0));
            if (!shown.contains("Measuring")) return shown;
            sleep(150);
        }
        return shown;
    }

    private static Rig target(String name, int x, int z, int hundredths) {
        Rig end = rig(name, x, z, 30, Rig.Top.DIPOLE);
        repeater(end, hundredths + 400, hundredths);
        run(() -> end.answers(name));
        return end;
    }

    private static void sound() {
        Rig mine = rig("Home", 0, 0, 30, Rig.Top.DIPOLE);
        int[] far = {150, 800, 1400, 3000};
        List<Rig> ends = new ArrayList<>();
        for (int i = 0; i < far.length; i++) ends.add(target("T" + far[i], 0, far[i], 9000 + 100 * i));
        Rig turned = rig("Turned", 400, 0, 30, Rig.Top.PANEL_NORTH), goal = target("Goal", 820, 500, 10000);
        for (Rig one : List.of(mine, turned)) {
            run(() -> one.put(one.rack(0), 0, ModItems.LINK_TESTER.get(), 9000));
            ticks(30);
            run(() -> one.cable(one.port(one.rack(0), 0, "Test"), one.line("Test")));
        }
        DummyRadio hand = dummy("Hand", 2, -2, 12_000);
        lookAt(mine.rack(0), 4, 0.75);
        go(mine, hand, "Go", 1);
        sleep(1500);
        String list = waitFor(mine);
        check("SCAN lists the towers at 150, 800 and 1400 blocks", list.contains("T150") && list.contains("T800")
                && list.contains("T1400"), list);
        shot("scan_far_towers");

        List<Double> pitches = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            int distance = far[i];
            Rig end = ends.get(i);
            run(() -> mode(mine, hand, LinkTester.Mode.SCAN));
            select(mine, hand, "T" + distance);
            run(() -> mode(mine, hand, LinkTester.Mode.PING));
            ticks(25);
            go(mine, hand, "Go", 1);
            sleep(500);
            String shown = waitFor(mine);
            check("PING at " + distance + " blocks", shown.contains("T" + distance) && shown.contains("dB"), shown);
            shot("ping_" + distance);

            run(() -> mode(mine, hand, LinkTester.Mode.AIM));
            ticks(25);
            long from = written();
            go(mine, hand, "Go", 1);
            sleep(3200);
            double worst = ask(() -> mine.place(mine.rack(0)).linkTest(0).ping() == null ? LinkCheck.LOST
                    : mine.place(mine.rack(0)).linkTest(0).ping().worst());
            double pitch = LinkTester.beep(worst);
            pitches.add(pitch);
            recorded(String.format(Locale.ROOT, "AIM beep at %d blocks, %.1f dB", distance, worst), pitch, from);
            go(mine, hand, "Go", 1);
        }
        check("the AIM beep gets lower with the distance", pitches.get(0) >= pitches.get(1) && pitches.get(1) > pitches.get(2),
                "pitch " + pitches);

        Rig near = ends.get(0);
        run(() -> mode(mine, hand, LinkTester.Mode.SCAN));
        select(mine, hand, "T150");
        run(() -> mode(mine, hand, LinkTester.Mode.PING));
        lookAt(near.line(), 8, 1.1);
        sleep(3500);
        boolean dark = !lit(near);
        shot("ping_lamp_dark");
        long from = written();
        go(mine, hand, "Go", 1);
        sleep(600);
        boolean lit = lit(near);
        shot("ping_lamp_lit");
        recorded("PING beep on the other rack", 1.5, from);
        check("the PING lamp on the other rack lights up on my screen", dark && lit, "dark before: " + dark + ", lit after: " + lit);
        from = written();
        go(mine, hand, "Go", 1);
        recorded("a second PING while the lamp is lit makes no beep", 0, from);
        sleep(3500);
        check("and goes dark again", !lit(near), "lit: " + lit(near));

        aiming(turned, goal, hand);
    }

    private static void select(Rig rig, DummyRadio hand, String name) {
        for (int i = 0; i < 8; i++) {
            LinkCheck.Found found = ask(() -> rig.place(rig.rack(0)).linkTest(0).target());
            if (found != null && found.name().equals(name)) return;
            go(rig, hand, "Select", 1);
        }
        throw new IllegalStateException("no " + name + " in the list");
    }

    private static void mode(Rig rig, DummyRadio hand, LinkTester.Mode mode) {
        for (int i = 0; i < 6; i++) {
            LinkTester.Mode now = LinkTester.modeOf(rig.place(rig.rack(0)).moduleAt(0));
            if (now == mode) return;
            rig.turn(rig.rack(0), 0, "Mode", mode.ordinal() > now.ordinal() ? 1 : -1, hand.player);
        }
        throw new IllegalStateException("MODE does not reach " + mode);
    }

    private static boolean lit(Rig rig) {
        return MC.submit(() -> {
            RackBlockEntity there = (RackBlockEntity) MC.level.getBlockEntity(rig.line());
            var lamps = ModItems.LANDLINE_RACK.get().behaviour().lamps();
            for (var lamp : lamps) {
                if (lamp.name().equals("Ping")) return lamp.glow().of(there.moduleAt(0), there.statusOf(0)) != null;
            }
            throw new IllegalStateException("no PING lamp");
        }).join();
    }

    private static void aiming(Rig rig, Rig goal, DummyRadio hand) {
        run(() -> hand.move(402, Rig.GROUND, -2));
        lookAt(rig.rack(0), 4, 0.75);
        go(rig, hand, "Go", 1);
        sleep(1500);
        String list = waitFor(rig);
        if (!list.contains("Goal")) {
            run(() -> rig.set(rig.panel(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
            measured("SCAN with the panel's back to the tower", list);
            run(() -> panel(rig, Direction.SOUTH));
            ticks(20);
            go(rig, hand, "Go", 1);
            sleep(1500);
            waitFor(rig);
        }
        select(rig, hand, "Goal");
        run(() -> panel(rig, Direction.NORTH));
        run(() -> mode(rig, hand, LinkTester.Mode.AIM));
        ticks(25);
        go(rig, hand, "Go", 1);
        sleep(2500);
        String wrong = ask(() -> rig.display(rig.rack(0), 0));
        shot("panel_wrong_side");
        check("AIM says which side a panel should face", wrong.toLowerCase(Locale.ROOT).contains("south"), wrong);

        run(() -> panel(rig, Direction.SOUTH));
        sleep(2500);
        String side = ask(() -> rig.display(rig.rack(0), 0));
        double before = worst(rig);
        shot("panel_right_side");
        check("on the right side it says how often to click", side.contains("use "), side);
        List<String> way = new ArrayList<>();
        boolean right = false;
        String says = side;
        for (int i = 0; i < 10 && !right; i++) {
            boolean swing = says.replace("sneak and use", "").contains("use ");
            run(() -> {
                BlockPos at = panelAt(rig, Direction.SOUTH);
                hand.player.setShiftKeyDown(!swing);
                level().getBlockState(at).useWithoutItem(level(), hand.player, new BlockHitResult(Vec3.atCenterOf(at), Direction.SOUTH, at, false));
            });
            sleep(1600);
            says = ask(() -> rig.display(rig.rack(0), 0));
            way.add(String.format(Locale.ROOT, "%s %.1f dB", swing ? "click" : "sneak click", worst(rig)));
            right = !says.contains("use ") && worst(rig) > 0;
        }
        String last = ask(() -> rig.display(rig.rack(0), 0));
        shot("panel_lined_up");
        check("following the clicks lines the panel up and makes the signal stronger", right && worst(rig) > before,
                String.format(Locale.ROOT, "%.1f dB before, then %s. It says: %s", before, way, last));
    }

    private static double worst(Rig rig) {
        return ask(() -> {
            LinkCheck.Ping ping = rig.place(rig.rack(0)).linkTest(0).ping();
            return ping == null ? LinkCheck.LOST : ping.worst();
        });
    }

    private static BlockPos panelAt(Rig rig, Direction side) {
        return rig.foot.above(rig.height).relative(side);
    }

    private static void panel(Rig rig, Direction side) {
        for (Direction one : List.of(Direction.NORTH, Direction.SOUTH)) {
            rig.set(panelAt(rig, one), one == side ? ModBlocks.SECTOR_PANEL.get().defaultBlockState().setValue(PanelBlock.FACING, side)
                    : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
    }

    private static String whoseTime(long millis) {
        Thread thread = server().getRunningThread();
        Map<String, Integer> places = new java.util.HashMap<>();
        int all = 0, mod = 0;
        long stop = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < stop) {
            StackTraceElement[] stack = thread.getStackTrace();
            all++;
            for (int i = stack.length - 1; i >= 0; i--) {
                String name = stack[i].getClassName();
                if (!name.startsWith("dev.openchannel.") || name.startsWith("dev.openchannel.livetest")) continue;
                mod++;
                String way = "";
                int found = 0;
                for (int k = i; k >= 0 && found < 3; k--) {
                    String at = stack[k].getClassName();
                    if (!at.startsWith("dev.openchannel.")) continue;
                    String here = at.substring(at.lastIndexOf('.') + 1) + "." + stack[k].getMethodName();
                    way += (found++ == 0 ? "" : " > ") + here;
                }
                places.merge(way, 1, Integer::sum);
                break;
            }
            sleep(1);
        }
        double each = 50.0 / Math.max(1, all);
        return String.format(Locale.ROOT, "Open Channel's own part about %.1f ms", mod * each) + places.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(4)
                .map(one -> String.format(Locale.ROOT, ", %.1f %s", one.getValue() * each, one.getKey())).reduce("", String::concat);
    }

    private static double[] tickTimes(String name) {
        sleep(6000);
        long packets = DummyRadio.PACKETS.get(), nanos = DummyRadio.NANOS.get(), started = System.nanoTime();
        String share = whoseTime(5500);
        double seconds = (System.nanoTime() - started) / 1e9;
        long sent = DummyRadio.PACKETS.get() - packets;
        double[] times = Arrays.stream(server().getTickTimesNanos()).mapToDouble(one -> one / 1e6).sorted().toArray();
        double mean = Arrays.stream(times).average().orElse(0), slow = times[94], worst = times[99];
        measured("load: " + name, String.format(Locale.ROOT, "%.2f ms a tick, slowest 5%% over %.2f, worst %.2f%s", mean, slow, worst,
                sent == 0 ? "" : String.format(Locale.ROOT, "; %.0f voice packets a second, %.0f microseconds each", sent / seconds,
                        (DummyRadio.NANOS.get() - nanos) / 1e3 / sent)) + "; " + share);
        return new double[]{mean, slow, worst};
    }

    private static void load() {
        stand(0, -40);
        tickTimes("empty flat world");
        for (int i = 0; i < 40; i++) {
            Rig rig = rig("R" + i, 200 * (i % 8), 200 * (i / 8), 28, Rig.Top.DIPOLE);
            repeater(rig, 8810 + 40 * (i % 20), 9810 + 40 * (i % 20));
        }
        double[] towers = tickTimes("40 repeater towers");
        List<DummyRadio> crowd = new ArrayList<>();
        for (int i = 0; i < 60; i++) crowd.add(dummy("L" + i, 200 * (i % 8) + 15 + i % 7, 200 * (i / 8 % 5) + 12, 8810 + 40 * (i % 20)));
        run(() -> crowd.forEach(one -> one.power(false)));
        tickTimes("and 60 players, radios off");
        run(() -> crowd.forEach(one -> one.power(true)));
        double[] quiet = tickTimes("radios on, nobody talks");
        run(() -> crowd.forEach(one -> one.power(false)));
        tickTimes("radios off again");
        run(() -> crowd.forEach(one -> one.power(true)));
        tickTimes("radios on again");
        for (int i = 0; i < crowd.size(); i++) crowd.get(i).tone(500 + 20 * i);
        double[] talking = tickTimes("all 60 talk at once");
        long stop = System.currentTimeMillis() + 60_000;
        Thread walk = new Thread(() -> {
            for (int step = 0; System.currentTimeMillis() < stop; step++) {
                int now = step;
                run(() -> crowd.forEach(one -> one.move(one.player.getX() + (now / 40 % 2 == 0 ? 0.25 : -0.25), Rig.GROUND, one.player.getZ())));
                ticks(1);
            }
        }, "dummy-walk");
        walk.setDaemon(true);
        walk.start();
        double[] walking = tickTimes("all 60 talk while they walk");
        check("the whole load fits in a tick (50 ms), also the slowest 5%", walking[1] < 50 && talking[1] < 50 && quiet[1] < 50,
                String.format(Locale.ROOT, "slowest 5%% over %.1f ms quiet, %.1f talking, %.1f walking", quiet[1], talking[1], walking[1]));
        check("no voice packet was refused", DummyRadio.REFUSED.get() == 0, DummyRadio.REFUSED.get() + " refused, " + DummyRadio.PACKETS.get() + " sent");
        measured("towers alone", String.format(Locale.ROOT, "%.2f ms", towers[0]));
    }
}

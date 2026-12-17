package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBlockEntity;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMode;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FrequencyListTests {
    private static final Frequency A = Frequency.ofHundredths(9835);
    private static final Frequency B = Frequency.ofHundredths(10110);
    private static final Frequency C = Frequency.ofHundredths(8870);
    private static final BlockPos FOOT = new BlockPos(1, 2, 1);

    private static Antenna antenna(Set<Frequency> allowed, Set<Frequency> blocked, boolean everything) {
        return new Antenna(UUID.randomUUID(), Level.OVERWORLD, "", AntennaMode.RELAYING, Vec3.ZERO,
                new Vec3(0, 16, 0), 16, allowed, blocked, everything, Feeder.NONE, null, false, List.of());
    }

    @GameTest(template = "empty")
    public static void aBlockedEntryWinsAndTheToggleDecidesTheRest(GameTestHelper helper) {
        Antenna open = antenna(Set.of(A), Set.of(B), true);
        check(helper, open.passes(A) && open.passes(C), "passing everything, allowed and unlisted both go");
        check(helper, !open.passes(B), "but a blocked one does not");

        Antenna listed = antenna(Set.of(A), Set.of(B), false);
        check(helper, listed.passes(A), "passing by list, an allowed one goes");
        check(helper, !listed.passes(B) && !listed.passes(C), "and blocked and unlisted ones do not");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theListKeepsItsRulesWhenEdited(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA.get());
        AntennaBlockEntity antenna = (AntennaBlockEntity) helper.getBlockEntity(FOOT);

        check(helper, antenna.put(null, A) == AntennaBlockEntity.Put.DONE, "a new entry goes in");
        check(helper, antenna.frequencies().contains(A), "allowed to begin with");
        check(helper, antenna.put(null, A) == AntennaBlockEntity.Put.ALREADY_LISTED, "a second copy is refused");

        antenna.setBlocked(A, true);
        check(helper, antenna.blocked().equals(Set.of(A)) && antenna.frequencies().isEmpty(), "and can be blocked");
        check(helper, antenna.put(A, B) == AntennaBlockEntity.Put.DONE, "retyped");
        check(helper, antenna.blocked().equals(Set.of(B)), "a retyped entry keeps being blocked: " + antenna.blocked());

        antenna.put(null, C);
        check(helper, antenna.put(C, B) == AntennaBlockEntity.Put.ALREADY_LISTED,
                "retyping onto another entry is refused");
        antenna.removeEntry(B);
        check(helper, antenna.blocked().isEmpty() && antenna.frequencies().equals(Set.of(C)),
                "and a deleted one is gone");

        for (int i = 0; antenna.frequencies().size() + antenna.blocked().size() < AntennaBlockEntity.MOST_ENTRIES; i++) {
            antenna.put(null, Frequency.ofHundredths(7600 + i * 10));
        }
        check(helper, antenna.put(null, A) == AntennaBlockEntity.Put.FULL, "the list holds no more than "
                + AntennaBlockEntity.MOST_ENTRIES);
        check(helper, antenna.put(C, A) == AntennaBlockEntity.Put.DONE, "though a full list can still be retyped");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void blockedEntriesAreSavedAndOldSavesKeepTheirList(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA.get());
        AntennaBlockEntity antenna = (AntennaBlockEntity) helper.getBlockEntity(FOOT);
        antenna.put(null, A);
        antenna.put(null, B);
        antenna.setBlocked(B, true);
        CompoundTag saved = antenna.saveWithoutMetadata(helper.getLevel().registryAccess());
        antenna.removeEntry(A);
        antenna.removeEntry(B);
        antenna.loadWithComponents(saved, helper.getLevel().registryAccess());
        check(helper, antenna.frequencies().equals(Set.of(A)) && antenna.blocked().equals(Set.of(B)),
                "a controller keeps both lists: " + antenna.frequencies() + " / " + antenna.blocked());

        CompoundTag old = saved.copy();
        old.remove("blocked");
        antenna.loadWithComponents(old, helper.getLevel().registryAccess());
        check(helper, antenna.frequencies().contains(A) && antenna.blocked().isEmpty(),
                "one saved before blocking existed keeps its list, with nothing blocked");

        AntennaStore store = new AntennaStore();
        BlockPos at = new BlockPos(50, 64, 50);
        store.remember(at, "", AntennaMode.RELAYING, null, 16, Feeder.NONE, null, false, List.of(), Set.of(A),
                Set.of(B), true);
        AntennaStore back = AntennaStore.load(store.save(new CompoundTag(), null), null);
        check(helper, back.save(new CompoundTag(), null).equals(store.save(new CompoundTag(), null)),
                "and the network's copy survives a save too");
        helper.succeed();
    }
}

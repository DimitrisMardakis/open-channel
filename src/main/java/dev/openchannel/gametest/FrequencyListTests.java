package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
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

    private static Antenna antenna(Set<Frequency> allowed, Set<Frequency> blocked, boolean everything) {
        return new Antenna(UUID.randomUUID(), Level.OVERWORLD, "", AntennaMode.RELAYING, Vec3.ZERO,
                new Vec3(0, 16, 0), 16, allowed, blocked, everything, Feeder.NONE, null, false, List.of(),
                AntennaMatch.NONE, false, false);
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
}

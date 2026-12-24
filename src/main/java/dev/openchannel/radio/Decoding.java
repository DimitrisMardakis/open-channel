package dev.openchannel.radio;

import dev.openchannel.rack.circuit.ModuleNode;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class Decoding {
    public static final long PIECE_MILLIS = 160;
    public static final long KEEP_MILLIS = 1_000;
    private static final int PRUNE_ABOVE = 64;

    public record Place(ResourceKey<Level> dimension, ModuleNode.Id module) {}

    private record Search(ScrambleCode code, float share, long until) {}

    private static final Map<Place, Search> SEARCHES = new ConcurrentHashMap<>();

    private Decoding() {}

    public static void found(Place place, ScrambleCode code, float share, long now) {
        if (SEARCHES.size() > PRUNE_ABOVE) SEARCHES.values().removeIf(search -> now >= search.until());
        SEARCHES.put(place, new Search(code, share, now + KEEP_MILLIS));
    }

    public static void stop(Place place) {
        SEARCHES.remove(place);
    }

    public static float shareOf(Collection<Place> places, @Nullable ScrambleCode code, long now) {
        float most = 0f;
        for (Place place : places) {
            Search search = SEARCHES.get(place);
            if (search != null && now < search.until() && search.code().equals(code)) most = Math.max(most, search.share());
        }
        return most;
    }

    public static boolean letsThrough(Collection<Place> places, @Nullable ScrambleCode code, long now) {
        return !places.isEmpty() && clear(shareOf(places, code, now), now);
    }

    public static boolean clear(float share, long now) {
        long mixed = Math.floorDiv(now, PIECE_MILLIS) * 0x9E3779B97F4A7C15L;
        mixed = (mixed ^ (mixed >>> 30)) * 0xBF58476D1CE4E5B9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94D049BB133111EBL;
        return ((mixed ^ (mixed >>> 31)) >>> 40) / (float) (1 << 24) < share;
    }
}

package dev.openchannel.station;

import java.util.List;
import java.util.random.RandomGenerator;

public final class Playlist {
    private Playlist() {}

    public static String step(List<String> files, String current, boolean forward) {
        if (files.isEmpty()) return current;
        int at = files.indexOf(current);
        int n = files.size();
        if (at < 0) return forward ? files.getFirst() : files.getLast();
        return files.get(Math.floorMod(at + (forward ? 1 : -1), n));
    }

    public static String random(List<String> files, String current, RandomGenerator random) {
        if (files.isEmpty()) return current;
        if (files.size() == 1) return files.getFirst();
        int at = files.indexOf(current);
        if (at < 0) return files.get(random.nextInt(files.size()));
        int pick = random.nextInt(files.size() - 1);
        return files.get(pick >= at ? pick + 1 : pick);
    }

    public static String next(List<String> files, String current, PlayMode mode, RandomGenerator random) {
        return mode == PlayMode.RANDOM ? random(files, current, random) : step(files, current, true);
    }

    public static String afterEnd(List<String> files, String current, PlayMode mode, RandomGenerator random) {
        return mode == PlayMode.LOOP_SAME ? current : next(files, current, mode, random);
    }
}

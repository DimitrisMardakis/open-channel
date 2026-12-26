package dev.openchannel.radio;

import java.util.ArrayList;
import java.util.List;

public record ScrambleStep(ScrambleCode code, boolean locks) {
    public static ScrambleStep open(ScrambleCode code) {
        return new ScrambleStep(code, false);
    }

    public static ScrambleStep lock(ScrambleCode code) {
        return new ScrambleStep(code, true);
    }

    public static ScrambleCode through(List<ScrambleStep> steps, ScrambleCode sound) {
        List<ScrambleCode> keys = new ArrayList<>();
        for (ScrambleStep step : steps) {
            if (!step.locks()) {
                keys.add(step.code());
                continue;
            }
            sound = step.code().lock(keys.isEmpty() ? sound : ScrambleCode.unlockAll(keys, sound));
            keys.clear();
        }
        return keys.isEmpty() ? sound : ScrambleCode.unlockAll(keys, sound);
    }
}

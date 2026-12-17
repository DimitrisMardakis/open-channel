package dev.openchannel.gametest;

import net.minecraft.gametest.framework.GameTestHelper;

final class Checks {
    private Checks() {}

    static void check(GameTestHelper helper, boolean condition, String what) {
        if (!condition) helper.fail("Expected: " + what);
    }
}

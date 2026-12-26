package dev.openchannel.gametest;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import dev.openchannel.OpenChannel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CommandTests {
    private CommandTests() {}

    @GameTest(template = "empty")
    public static void diagnosticsAreRegistered(GameTestHelper helper) {
        CommandDispatcher<CommandSourceStack> dispatcher = helper.getLevel().getServer().getCommands().getDispatcher();
        CommandNode<CommandSourceStack> root = dispatcher.getRoot().getChild("openchannel");
        CommandNode<CommandSourceStack> voice = root == null ? null : root.getChild("voice");
        CommandNode<CommandSourceStack> tone = root == null ? null : root.getChild("tone");
        CommandNode<CommandSourceStack> tonePlayer = tone == null ? null : tone.getChild("player");
        check(helper, root != null, "openchannel command is registered");
        CommandNode<CommandSourceStack> support = root == null ? null : root.getChild("support");
        check(helper, support != null && support.getChild("on") != null && support.getChild("off") != null,
                "support can be turned on and off");
        check(helper, voice != null, "voice command is registered");
        check(helper, voice != null && voice.getChild("player") != null, "voice takes a player");
        check(helper, tone != null, "tone command is registered");
        check(helper, tonePlayer != null, "tone takes a player");
        check(helper, tonePlayer != null && tonePlayer.getChild("am") != null, "tone supports am");
        check(helper, tonePlayer != null && tonePlayer.getChild("fm") != null, "tone supports fm");
        helper.succeed();
    }
}

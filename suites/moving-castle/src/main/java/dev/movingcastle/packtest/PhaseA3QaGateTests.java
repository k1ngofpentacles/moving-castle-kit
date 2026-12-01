package dev.movingcastle.packtest;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import dev.movingcastle.thaumicconcilium.TCCommands;
import dev.movingcastle.thaumicconcilium.TCConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Launch audit concilium-A3: the {@code /thaumicconcilium qa} commands are gated behind {@code developer.qaCommands}. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseA3QaGateTests {
    private static final String BATCH = "concilium_a3_qagate";

    private PhaseA3QaGateTests() {
    }

    private static List<String> names(ParseResults<CommandSourceStack> parse) {
        List<String> out = new ArrayList<>();
        parse.getContext().getNodes().forEach(n -> out.add(n.getNode().getName()));
        return out;
    }

    private static long logSize() throws java.io.IOException {
        Path log = FMLPaths.GAMEDIR.get().resolve("qa_verdicts.log");
        return Files.exists(log) ? Files.size(log) : -1L;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void qa_commands_default_off(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (TCConfig.QA_COMMANDS.getDefault()) {
            problems.add("developer.qaCommands defaults to true");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void qa_commands_absent_when_disabled(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        try {
            CommandDispatcher<CommandSourceStack> d = new CommandDispatcher<>();
            TCCommands.register(d, false);
            CommandSourceStack src = helper.getLevel().getServer().createCommandSourceStack();
            long before = logSize();
            ParseResults<CommandSourceStack> research = d.parse("thaumicconcilium qa research", src);
            ParseResults<CommandSourceStack> verdict = d.parse("thaumicconcilium qa verdict x pass", src);
            ParseResults<CommandSourceStack> stage = d.parse("thaumicconcilium qa stage foo", src);
            for (ParseResults<CommandSourceStack> p : List.of(research, verdict, stage)) {
                if (p.getReader().canRead() || !p.getExceptions().isEmpty()) {
                    problems.add("stub did not parse: " + p.getReader().getString());
                }
            }
            if (!names(stage).contains("rest") || names(stage).contains("stage")) {
                problems.add("qa stage foo did not resolve to the stub: " + names(stage));
            }
            if (d.execute(research) != 0) {
                problems.add("qa research did not refuse");
            }
            if (d.execute(verdict) != 0) {
                problems.add("qa verdict did not refuse");
            }
            if (logSize() != before) {
                problems.add("qa_verdicts.log changed");
            }
        } catch (Exception e) {
            problems.add("exception: " + e);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void qa_commands_present_when_enabled(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        CommandDispatcher<CommandSourceStack> d = new CommandDispatcher<>();
        TCCommands.register(d, true);
        CommandSourceStack src = helper.getLevel().getServer().createCommandSourceStack();
        ParseResults<CommandSourceStack> research = d.parse("thaumicconcilium qa research", src);
        if (research.getReader().canRead() || !research.getExceptions().isEmpty()
                || !"research".equals(names(research).get(names(research).size() - 1))) {
            problems.add("qa research did not parse to the research literal: " + names(research));
        }
        ParseResults<CommandSourceStack> stage = d.parse("thaumicconcilium qa stage foo", src);
        List<String> sn = names(stage);
        if (stage.getReader().canRead() || !stage.getExceptions().isEmpty() || !sn.contains("stage") || !"key".equals(sn.get(sn.size() - 1))) {
            problems.add("qa stage foo did not reach the key argument: " + sn);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void qa_commands_on_in_gametest_server(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!TCCommands.qaEnabled()) {
            problems.add("qaEnabled() is false on the GameTest server");
        }
        var server = helper.getLevel().getServer();
        ParseResults<CommandSourceStack> research = server.getCommands().getDispatcher()
                .parse("thaumicconcilium qa research", server.createCommandSourceStack());
        List<String> n = names(research);
        if (research.getReader().canRead() || !research.getExceptions().isEmpty() || !"research".equals(n.get(n.size() - 1))) {
            problems.add("live dispatcher did not parse qa research to the literal: " + n);
        }
        TestSupport.done(helper, problems);
    }
}

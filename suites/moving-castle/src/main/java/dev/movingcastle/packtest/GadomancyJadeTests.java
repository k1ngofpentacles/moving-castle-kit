package dev.movingcastle.packtest;

import dev.movingcastle.gadomancy.claw.InfusionClawEntity;
import dev.movingcastle.gadomancy.compat.JadeLines;
import dev.movingcastle.gadomancy.jar.GadoJarBlock;
import dev.movingcastle.gadomancy.jar.GadoJarEntity;
import dev.movingcastle.gadomancy.jar.JarNames;
import dev.movingcastle.gadomancy.registry.GBlocks;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * G6-1: the Jade lines. The helpers are Jade-free (this class imports no Jade); the plugin class is only checked by name, and only
 * when Jade is in the run.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyJadeTests {
    private static final String BATCH = "gadomancy_jade";

    private GadomancyJadeTests() {
    }

    private static GadoJarEntity jarAt(ServerLevel level, BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState().setValue(GadoJarBlock.FACING, Direction.EAST), 3);
        return level.getBlockEntity(pos) instanceof GadoJarEntity jar ? jar : null;
    }

    private static String text(Component c) {
        return c.getString();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void claw_owner_line_and_round_trip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlock(pos, GBlocks.INFUSION_CLAW.get().defaultBlockState(), 3);
        InfusionClawEntity claw = (InfusionClawEntity) level.getBlockEntity(pos);
        CompoundTag none = new CompoundTag();
        JadeLines.writeClaw(none, claw);
        if (JadeLines.readOwner(none) != null || !none.isEmpty()) {
            problems.add("an ownerless claw wrote server data: " + none);
        }
        claw.setOwnerRaw(UUID.nameUUIDFromBytes("jade-owner".getBytes(StandardCharsets.UTF_8)), "jade_owner");
        CompoundTag tag = new CompoundTag();
        JadeLines.writeClaw(tag, claw);
        if (!"jade_owner".equals(JadeLines.readOwner(tag))) {
            problems.add("owner round trip gave " + JadeLines.readOwner(tag));
        }
        Component line = JadeLines.ownerLine("jade_owner");
        if (!(line.getContents() instanceof TranslatableContents tc) || !JadeLines.OWNER_KEY.equals(tc.getKey()) || !text(line).endsWith(" jade_owner")) {
            problems.add("the owner line was " + line);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void mirrored_jar_network_line_and_round_trip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        UUID id = UUID.randomUUID();
        String expected = JarNames.generateName(id);
        // the standing mirrored jar and the sticky mirrored jar, each with a network; the plain sticky jar without
        record Case(String name, Block block, boolean network) {
        }
        int x = 2;
        for (Case c : List.of(new Case("standing mirrored", GBlocks.MIRRORED_JAR.get(), true),
                new Case("sticky mirrored", GBlocks.STICKY_JAR_MIRRORED.get(), true),
                new Case("sticky plain", GBlocks.STICKY_JAR_NORMAL.get(), false))) {
            GadoJarEntity jar = jarAt(level, helper.absolutePos(new BlockPos(x, 2, 3)), c.block());
            x += 2;
            if (jar == null) {
                problems.add(c.name() + ": no jar entity");
                continue;
            }
            if (c.network()) {
                jar.setNetworkId(id);
            }
            CompoundTag tag = new CompoundTag();
            JadeLines.writeJar(tag, jar);
            UUID read = JadeLines.readNetwork(tag);
            if (c.network() ? !id.equals(read) : (read != null || !tag.isEmpty())) {
                problems.add(c.name() + ": network round trip gave " + read);
            }
            if (c.network()) {
                Component line = JadeLines.networkLine(read);
                if (!(line.getContents() instanceof TranslatableContents tc) || !JadeLines.NETWORK_KEY.equals(tc.getKey())
                        || tc.getArgs().length != 1 || !expected.equals(String.valueOf(tc.getArgs()[0]))) {
                    problems.add(c.name() + ": the network line was " + line);
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void lang_keys_resolve(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        try (InputStream in = JadeLines.class.getResourceAsStream("/assets/gadomancy/lang/en_us.json")) {
            com.google.gson.JsonObject json = com.google.gson.JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String key : List.of(JadeLines.OWNER_KEY, JadeLines.NETWORK_KEY, "config.jade.plugin_gadomancy.infusion_claw",
                    "config.jade.plugin_gadomancy.mirrored_jar")) {
                if (!json.has(key) || json.get(key).getAsString().isEmpty()) {
                    problems.add("missing lang key " + key);
                }
            }
        } catch (Exception e) {
            problems.add("could not read en_us.json: " + e);
        }
        TestSupport.done(helper, problems);
    }

    /** With Jade in the run, the plugin class loads by name and carries the annotation; without Jade the check is skipped. */
    @GameTest(batch = BATCH, template = "empty")
    public static void plugin_class_loads_only_with_jade(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (ModList.get().isLoaded("jade")) {
            try {
                Class<?> plugin = Class.forName("dev.movingcastle.gadomancy.compat.jade.GadomancyJadePlugin");
                boolean annotated = false;
                for (java.lang.annotation.Annotation a : plugin.getAnnotations()) {
                    annotated |= a.annotationType().getName().equals("snownee.jade.api.WailaPlugin");
                }
                if (!annotated) {
                    problems.add("the plugin class has no WailaPlugin annotation");
                }
            } catch (Throwable t) {
                problems.add("the plugin class did not load with Jade present: " + t);
            }
        }
        TestSupport.done(helper, problems);
    }
}

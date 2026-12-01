package com.example.packtest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.ParseResults;
import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * The QA quest specs ({@code tools/qa-quests/specs/*.json}) are sound. Both tests have the batch prefix {@code qa_}
 * ({@code run.py --batch qa_}) and do nothing unless run.py was started with {@code --qa}, which passes the specs folder
 * ({@code packtest.qaspecs}) and writes the generated datapack into the world first.
 *
 * <ul>
 * <li>{@link #qa_specs_valid}: every item and icon exists, every GameTest a check names exists, every kit, build and
 * reward command parses on this server, and every staging function ({@code qa_staging:<spec>/<check>} and its
 * {@code /site}) was loaded by the server (a function with a command that does not parse is dropped by Minecraft, which
 * logs the error).</li>
 * <li>{@link #qa_ftbquests_chapters}: when FTB Quests is loaded here (add {@code "ftbquests"} to {@code packTest.extraMods}
 * with its jar in modsDir), the number of QA chapters it parsed; skipped with a line when it is not loaded.</li>
 * </ul>
 * Items of mods this server does not load are skipped. Lines starting {@code Pack test: QA} are printed by run.py.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class QaSpecTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String DATAPACK = "qa_staging";

    private QaSpecTests() {
    }

    @GameTest(template = "empty", batch = "qa_specs")
    public static void qa_specs_valid(GameTestHelper helper) {
        String dirProperty = System.getProperty("packtest.qaspecs", "").trim();
        if (dirProperty.isEmpty()) {
            LOG.info("Pack test: QA specs: skipped (run.py --qa was not given)");
            helper.succeed();
            return;
        }
        List<String> problems = new ArrayList<>();
        Path dir = Path.of(dirProperty).normalize();
        boolean functionsExpected = "true".equalsIgnoreCase(System.getProperty("packtest.qa", ""));
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes("packtest-qa".getBytes()), "packtest-qa"));
        CommandSourceStack source = player.createCommandSourceStack().withPermission(2);
        Set<String> tests = new HashSet<>(PackFilter.allTestNames());   // all of them, also under run.py --batch
        int specs = 0;
        int checks = 0;
        int functions = 0;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                specs++;
                String name = file.getFileName().toString();
                JsonObject spec = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                String specId = spec.get("id").getAsString();
                item(spec, "icon", name, problems);
                kit(helper, source, spec.has("kit") ? spec.getAsJsonObject("kit") : new JsonObject(), name + " kit", problems);
                for (JsonElement c : spec.getAsJsonArray("checks")) {
                    checks++;
                    JsonObject check = c.getAsJsonObject();
                    String checkId = check.get("id").getAsString();
                    String where = name + " " + checkId;
                    item(check, "icon", where, problems);
                    if (check.has("kit")) {
                        kit(helper, source, check.getAsJsonObject("kit"), where + " kit", problems);
                    }
                    for (String key : new String[] {"build", "commands"}) {
                        if (check.has(key)) {
                            for (JsonElement e : check.getAsJsonArray(key)) {
                                parses(helper, source, e.getAsString(), where + ": " + key + " command", problems);
                            }
                        }
                    }
                    if (check.has("tests")) {
                        for (JsonElement t : check.getAsJsonArray("tests")) {
                            if (!tests.contains(t.getAsString())) {
                                problems.add(where + ": no GameTest " + t.getAsString());
                            }
                        }
                    }
                    if (functionsExpected) {
                        boolean here = check.has("site") && "here".equals(check.get("site").getAsString());
                        for (String path : here ? new String[] {specId + "/" + checkId}
                                : new String[] {specId + "/" + checkId, specId + "/" + checkId + "/site", specId + "/" + checkId + "/player"}) {
                            functions++;
                            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(DATAPACK, path);
                            if (helper.getLevel().getServer().getFunctions().get(id).isEmpty()) {
                                problems.add(where + ": staging function " + id + " was not loaded (a command in it does not parse, "
                                        + "or the qa_staging datapack is not in the world; see the ERROR lines of the log)");
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            problems.add("reading " + dir + ": " + e);
        }
        player.discard();
        problems.forEach(p -> LOG.error("Pack test: {}", p));
        LOG.info("Pack test: QA specs: {} specs, {} checks, {} staging functions checked; {} problems", specs, checks, functions, problems.size());
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(problems.size() + " QA spec problems (see log)");
        }
    }

    /**
     * Runs the staging of the sample check {@code example/item_frame} as a fake player (the click), then runs its scheduled step as the server (see the comments below):
     * the player must end up on the pad with the kit, the build must stand and the stage tag
     * must be gone. Guards against scheduled steps that run as the server (where {@code @s} matches nobody).
     */
    @GameTest(template = "empty", batch = "qa_staging_run", timeoutTicks = 1200)
    public static void qa_staging_runs_as_player(GameTestHelper helper) {
        if (!"true".equalsIgnoreCase(System.getProperty("packtest.qa", ""))) {
            helper.succeed();
            return;
        }
        var server = helper.getLevel().getServer();
        Path player = server.getWorldPath(LevelResource.DATAPACK_DIR)
                .resolve(DATAPACK + "/data/" + DATAPACK + "/function/example/item_frame/player.mcfunction");
        int[] centre = new int[3];
        try {
            Matcher m = Pattern.compile("(?m)^tp @s (-?\\d+) (-?\\d+) (-?\\d+)").matcher(Files.readString(player));
            if (!m.find()) {
                helper.fail("no tp line in " + player);
                return;
            }
            for (int i = 0; i < 3; i++) {
                centre[i] = Integer.parseInt(m.group(i + 1));
            }
        } catch (Exception e) {
            helper.fail("cannot read " + player + ": " + e);
            return;
        }
        ServerPlayer fake = TestSupport.player(helper, "qa_stager");
        var start = helper.absolutePos(new net.minecraft.core.BlockPos(0, 1, 0));   // inside the test box: its chunk is loaded and tracked, so @e sees the player
        fake.setPos(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
        helper.getLevel().addFreshEntity(fake);
        CommandSourceStack source = fake.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        // NeoForge FakePlayer ignores every teleport, so the position is asserted only when a probe shows this player can move.
        double y0 = fake.getY();
        server.getCommands().performPrefixedCommand(source, "tp @s ~ ~1 ~");
        boolean canTeleport = fake.getY() != y0;
        fake.setPos(fake.getX(), y0, fake.getZ());
        if (!canTeleport) {
            LOG.info("Pack test: QA staging run: a fake player cannot be teleported, so its position is not asserted (item, build and tag are)");
        }
        server.getCommands().performPrefixedCommand(source, "function " + DATAPACK + ":example/item_frame");
        // The click function schedules <check>/site. The scheduler would run it as the server a few ticks later; the test cancels
        // that timer (the count shows it was set), waits until the pad's four corner chunks are loaded (what the function's own
        // "execute unless loaded" retry waits for), then runs the step itself with the same server source. The fake player is in
        // the player list only for that call (@a reads the list, and a listed fake player crashes the server's next time sync).
        CommandSourceStack asServer = server.createCommandSourceStack().withSuppressedOutput();
        int cancelled = 0;
        try {
            cancelled = server.getCommands().getDispatcher().execute("schedule clear " + DATAPACK + ":example/item_frame/site", asServer);
        } catch (Exception e) {
            helper.fail("the click function did not schedule its site step: " + e.getMessage());
            return;
        }
        if (cancelled < 1) {
            helper.fail("the click function scheduled nothing (schedule clear removed " + cancelled + ")");
            return;
        }
        Item exampleItem = TestSupport.itemOrNull("examplemod:example_item");
        boolean[] staged = new boolean[1];
        helper.succeedWhen(() -> {
            if (!staged[0]) {
                for (int dx = -12; dx <= 12; dx += 24) {
                    for (int dz = -12; dz <= 12; dz += 24) {
                        helper.assertTrue(isLoaded(server, asServer, centre[0] + dx, centre[1], centre[2] + dz),
                                "the pad chunks are not loaded yet");
                    }
                }
                staged[0] = true;
                listed(server, fake, true);
                try {
                    server.getCommands().performPrefixedCommand(asServer, "function " + DATAPACK + ":example/item_frame/site");
                } finally {
                    listed(server, fake, false);
                }
            }
            if (canTeleport && (Math.abs(fake.getX() - centre[0]) > 1 || Math.abs(fake.getY() - centre[1]) > 1 || Math.abs(fake.getZ() - centre[2]) > 1)) {
                helper.assertTrue(false, "the player is at " + fake.position() + ", not on the pad centre " + centre[0] + " " + centre[1] + " " + centre[2]);
            }
            boolean carries = false;
            for (int i = 0; i < fake.getInventory().getContainerSize(); i++) {
                carries |= exampleItem != null && fake.getInventory().getItem(i).is(exampleItem);
            }
            helper.assertTrue(carries, "the player does not carry examplemod:example_item");
            var box = new AABB(centre[0] - 6, centre[1] - 1, centre[2] - 6, centre[0] + 6, centre[1] + 5, centre[2] + 6);
            boolean frame = helper.getLevel().getEntitiesOfClass(ItemFrame.class, box).stream().anyMatch(f -> f.getItem().is(exampleItem));
            helper.assertTrue(frame, "no item frame holding the item near the pad");
            helper.assertTrue(!fake.getTags().contains("qa_stage"), "the qa_stage tag is still on the player");
            LOG.info("Pack test: QA staging run: player at {}, item carried, frame built, tag removed", fake.position());
        });
    }

    /** The command condition the staging function waits for: {@code execute if loaded x y z}. */
    private static boolean isLoaded(net.minecraft.server.MinecraftServer server, CommandSourceStack source, int x, int y, int z) {
        try {
            return server.getCommands().getDispatcher().execute("execute if loaded " + x + " " + y + " " + z, source) > 0;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return false;
        }
    }

    /** Puts a fake player into (or takes it out of) the server player list, which {@code @a} reads; the list is private. */
    @SuppressWarnings("unchecked")
    private static void listed(net.minecraft.server.MinecraftServer server, ServerPlayer player, boolean in) {
        try {
            var field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
            field.setAccessible(true);
            var list = (List<ServerPlayer>) field.get(server.getPlayerList());
            if (in) {
                list.add(player);
            } else {
                list.remove(player);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("PlayerList.players: " + e, e);
        }
    }

    /** Counts the QA chapters FTB Quests parsed from the run's config folder; skipped when FTB Quests is not loaded. */
    @GameTest(template = "empty", batch = "qa_ftbquests")
    public static void qa_ftbquests_chapters(GameTestHelper helper) {
        if (System.getProperty("packtest.qaspecs", "").trim().isEmpty()) {
            helper.succeed();
            return;
        }
        if (!ModList.get().isLoaded("ftbquests")) {
            LOG.info("Pack test: QA FTB Quests: skipped, FTB Quests is not loaded in this run (add its jar to modsDir and \"ftbquests\" to packTest.extraMods)");
            helper.succeed();
            return;
        }
        try {
            Class<?> file = Class.forName("dev.ftb.mods.ftbquests.quest.ServerQuestFile");
            Object instance = file.getField("INSTANCE").get(null);
            if (instance == null) {
                LOG.error("Pack test: QA FTB Quests: loaded, but it has no quest file on this server");
                helper.fail("FTB Quests has no quest file");
                return;
            }
            List<?> chapters = (List<?>) file.getMethod("getAllChapters").invoke(instance);
            long qa = chapters.stream().filter(c -> {
                try {
                    return ((String) c.getClass().getMethod("getRawTitle").invoke(c)).contains("QA: ");
                } catch (ReflectiveOperationException e) {
                    return false;
                }
            }).count();
            LOG.info("Pack test: QA FTB Quests: loaded {} QA chapters of {} chapters", qa, chapters.size());
            if (qa == 0) {
                helper.fail("FTB Quests parsed no QA chapter");
                return;
            }
        } catch (ReflectiveOperationException | ClassCastException e) {
            LOG.error("Pack test: QA FTB Quests: could not read the quest file: {}", e.toString());
            helper.fail("FTB Quests API not as expected: " + e);
            return;
        }
        helper.succeed();
    }

    private static void kit(GameTestHelper helper, CommandSourceStack source, JsonObject kit, String where, List<String> problems) {
        if (kit.has("items")) {
            for (JsonElement e : kit.getAsJsonArray("items")) {
                check(e.getAsString().split(" ")[0].split("\\[")[0], where, problems);
            }
        }
        if (kit.has("commands")) {
            for (JsonElement e : kit.getAsJsonArray("commands")) {
                parses(helper, source, e.getAsString(), where + " command", problems);
            }
        }
    }

    private static void parses(GameTestHelper helper, CommandSourceStack source, String command, String where, List<String> problems) {
        String cmd = command.strip().replaceFirst("^/", "");
        ParseResults<CommandSourceStack> parse = helper.getLevel().getServer().getCommands().getDispatcher().parse(cmd, source);
        var context = parse.getContext();
        while (context.getChild() != null) {   // aliases and /execute redirect to their command
            context = context.getChild();
        }
        if (!parse.getExceptions().isEmpty() || parse.getReader().canRead() || context.getCommand() == null) {
            problems.add(where + " doesn't parse: /" + cmd);
        }
    }

    private static void item(JsonObject obj, String key, String where, List<String> problems) {
        if (obj.has(key)) {
            check(obj.get(key).getAsString(), where, problems);
        }
    }

    private static void check(String id, String where, List<String> problems) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) {
            problems.add(where + ": bad item id " + id);
            return;
        }
        if (!ModList.get().isLoaded(rl.getNamespace()) && !rl.getNamespace().equals("minecraft")) {
            return;   // a mod this test server does not load
        }
        if (!BuiltInRegistries.ITEM.containsKey(rl)) {
            problems.add(where + ": no item " + id);
        }
    }
}

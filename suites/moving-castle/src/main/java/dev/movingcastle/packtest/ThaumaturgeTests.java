package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.api.research.ResearchRequirement;
import com.leclowndu93150.thaumaturge.content.research.note.ResearchNoteData;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.entity.mob.NetherExplorer;
import dev.movingcastle.thaumicconcilium.entity.mob.SmartTaintSpiders;
import dev.movingcastle.thaumicconcilium.entity.mob.ThaumaturgeEntity;
import dev.movingcastle.thaumicconcilium.entity.mob.ThaumaturgeTrades;
import dev.movingcastle.thaumicconcilium.item.ResearchHint;
import dev.movingcastle.thaumicconcilium.menu.ThaumaturgeMenu;
import dev.movingcastle.thaumicconcilium.registry.TCDataComponents;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.spell.Taint;
import dev.movingcastle.thaumicconcilium.world.TCSpawns;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** Behaviour tests for phase 4: Thaumaturges, their trades and hints, the corpses, the membrane, smart taint spiders. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class ThaumaturgeTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static int players;

    private ThaumaturgeTests() {
    }

    /** A fresh survival player, with no research unless {@code research}. */
    private static ServerPlayer player(GameTestHelper helper, boolean research) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes(("phase4-" + players).getBytes()), "phase4_" + players++));
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        if (research) {
            com.leclowndu93150.thaumaturge.content.research.ResearchGrants.grantAll(player);
        }
        return player;
    }

    private static void finish(GameTestHelper helper, String what, int tested, List<String> problems) {
        problems.forEach(p -> LOG.error("Pack test: {}", p));
        LOG.info("Pack test: {} {} tested, {} problems", tested, what, problems.size());
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(problems.size() + " " + what + " problems (see log)");
        }
    }

    /** Each hinted entry's first stage takes exactly its own hint note (and not another's). */
    @GameTest(template = "empty")
    public static void hint_gates(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var entries = helper.getLevel().registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        List<ResourceLocation> gated = List.of(ResearchHint.REFLECTION, ResearchHint.THICK_TAINT, ResearchHint.WINDINGS,
                ResearchHint.POSITIVE_BURST, ResearchHint.IMPULSE, ResearchHint.VIS_CONDUCTOR, ResearchHint.DEST_CRYSTAL);
        for (ResourceLocation id : gated) {
            IResearchEntry entry = entries.get(id);
            if (entry == null) {
                problems.add(id + ": entry missing");
                continue;
            }
            List<ResearchRequirement> obtain = entry.stages().get(0).obtain();
            if (obtain.size() != 1) {
                problems.add(id + ": first stage has " + obtain.size() + " obtain requirements, expected the hint");
                continue;
            }
            ResearchRequirement req = obtain.get(0);
            if (!req.matches(ResearchHint.stack(id))) {
                problems.add(id + ": its own hint note doesn't satisfy the gate");
            }
            ResourceLocation other = id.equals(ResearchHint.IMPULSE) ? ResearchHint.REFLECTION : ResearchHint.IMPULSE;
            if (req.matches(ResearchHint.stack(other))) {
                problems.add(id + ": the " + other.getPath() + " hint also satisfies it");
            }
            if (req.matches(new ItemStack(TCItems.RESEARCH_HINT.get()))) {
                problems.add(id + ": a blank hint note satisfies it");
            }
        }
        finish(helper, "hint gates", gated.size(), problems);
    }

    /** The trade table: offers pay out sometimes and only real items; a finished note buys a hint, an unfinished one nothing. */
    @GameTest(template = "empty")
    public static void thaumaturge_trades(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var registries = helper.getLevel().registryAccess();
        RandomSource random = RandomSource.create(42);
        int paid = 0;
        int items = 0;
        for (int i = 0; i < 400; i++) {
            List<ItemStack> out = ThaumaturgeTrades.haggle(new ItemStack(Items.ENCHANTED_BOOK), random, registries, new boolean[1]);
            if (!out.isEmpty()) {
                paid++;
            }
            for (ItemStack s : out) {
                items++;
                if (s.isEmpty()) {
                    problems.add("an empty payout");
                }
                if (s.is(TTItems.ESSENTIA_CRYSTAL.get()) && !s.has(TTDataComponents.CRYSTAL_ASPECT.get())) {
                    problems.add("an essentia crystal without an aspect");
                }
            }
        }
        // Original odds for an enchanted book (value 5): after the weighted pick every later entry gets a roll too,
        // so it nearly always pays something.
        if (paid < 200) {
            problems.add("an enchanted book paid out " + paid + "/400 times");
        }
        if (!ThaumaturgeTrades.haggle(new ItemStack(Items.DIRT), random, registries, new boolean[1]).isEmpty()) {
            problems.add("dirt bought something");
        }
        ItemStack done = new ItemStack(TTItems.RESEARCH_NOTE.get());
        done.set(TTDataComponents.RESEARCH_NOTE.get(), new ResearchNoteData(ResearchHint.IMPULSE, 0, 0, true, 0, List.of()));
        for (int i = 0; i < 20; i++) {
            boolean[] hinted = new boolean[1];
            List<ItemStack> out = ThaumaturgeTrades.haggle(done, random, registries, hinted);
            ResourceLocation hint = out.size() == 1 ? out.get(0).get(TCDataComponents.HINT.get()) : null;
            if (!hinted[0] || hint == null || !ResearchHint.exists(registries, hint)) {
                problems.add("a finished note bought " + out + " (hint " + hint + ")");
                break;
            }
        }
        ItemStack undone = new ItemStack(TTItems.RESEARCH_NOTE.get());
        undone.set(TTDataComponents.RESEARCH_NOTE.get(), new ResearchNoteData(ResearchHint.IMPULSE, 0, 0, false, 0, List.of()));
        if (!ThaumaturgeTrades.haggle(undone, random, registries, new boolean[1]).isEmpty()) {
            problems.add("an unfinished note bought something");
        }
        LOG.info("Pack test: enchanted book paid {}/400 times, {} items", paid, items);
        finish(helper, "trade rolls", 400 + 22, problems);
    }

    /** Through the menu: the dice button spends one offered item and shelves the payout; a dud offer can't be traded. */
    @GameTest(template = "empty")
    public static void thaumaturge_menu(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, true);
        ThaumaturgeEntity t = helper.spawn(TCEntities.THAUMATURGE.get(), new BlockPos(1, 1, 1));
        player.moveTo(t.getX(), t.getY(), t.getZ());
        ThaumaturgeMenu menu = new ThaumaturgeMenu(0, player.getInventory(), t);
        menu.getSlot(0).set(new ItemStack(Items.DIRT));
        if (menu.canTrade()) {
            problems.add("dirt can be traded");
        }
        boolean paid = false;
        for (int i = 0; i < 40 && !paid; i++) {
            for (int s = 1; s <= 4; s++) {
                menu.getSlot(s).set(ItemStack.EMPTY);
            }
            menu.getSlot(0).set(new ItemStack(Items.EXPERIENCE_BOTTLE, 2));
            if (!menu.canTrade()) {
                problems.add("a bottle o' enchanting can't be traded");
                break;
            }
            menu.clickMenuButton(player, ThaumaturgeMenu.TRADE_BUTTON);
            if (menu.getSlot(0).getItem().getCount() != 1) {
                problems.add("a trade took " + (2 - menu.getSlot(0).getItem().getCount()) + " bottles, expected 1");
                break;
            }
            for (int s = 1; s <= 4; s++) {
                paid |= !menu.getSlot(s).getItem().isEmpty();
            }
        }
        if (!paid) {
            problems.add("40 bottles o' enchanting bought nothing");
        }
        if (!menu.stillValid(player)) {
            problems.add("the menu closed next to a calm Thaumaturge");
        }
        // Hitting it: it and its neighbours turn on the player, and the table closes.
        ThaumaturgeEntity neighbour = helper.spawn(TCEntities.THAUMATURGE.get(), new BlockPos(1, 1, 1));
        t.hurt(helper.getLevel().damageSources().playerAttack(player), 1.0F);
        if (t.anger() <= 0 || neighbour.anger() <= 0 || neighbour.getTarget() != player) {
            problems.add("hitting one didn't anger it and its neighbour (" + t.anger() + ", " + neighbour.anger() + ")");
        }
        if (menu.stillValid(player)) {
            problems.add("the table stays open with an angry Thaumaturge");
        }
        finish(helper, "trade menu checks", 4, problems);
    }

    /** Membrane + one item -> that item, fire-resistant and marked; never twice, never two items. */
    @GameTest(template = "empty")
    public static void nether_membrane_recipe(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var level = helper.getLevel();
        var holder = level.getRecipeManager().byKey(ThaumicConcilium.id("nether_membrane")).orElse(null);
        if (holder == null || !(holder.value() instanceof CraftingRecipe recipe)) {
            helper.fail("the nether_membrane recipe isn't loaded");
            return;
        }
        ItemStack membrane = new ItemStack(TCItems.NETHER_MEMBRANE.get());
        CraftingInput one = CraftingInput.of(2, 1, List.of(membrane.copy(), new ItemStack(Items.DIAMOND_SWORD)));
        if (!recipe.matches(one, level)) {
            problems.add("membrane + sword doesn't match");
        } else {
            ItemStack out = recipe.assemble(one, level.registryAccess());
            if (!out.is(Items.DIAMOND_SWORD) || !out.has(DataComponents.FIRE_RESISTANT) || !out.has(TCDataComponents.MEMBRANE.get())) {
                problems.add("membrane + sword gave " + out + " " + out.getComponents());
            }
            if (recipe.matches(CraftingInput.of(2, 1, List.of(membrane.copy(), out)), level)) {
                problems.add("a wrapped sword can be wrapped again");
            }
        }
        if (recipe.matches(CraftingInput.of(3, 1, List.of(membrane.copy(), new ItemStack(Items.STICK), new ItemStack(Items.STICK))), level)) {
            problems.add("membrane + two items matches");
        }
        if (recipe.matches(CraftingInput.of(2, 1, List.of(membrane.copy(), new ItemStack(Items.WATER_BUCKET))), level)) {
            problems.add("a bucket (leaves an item behind) can be wrapped");
        }
        if (!new ItemStack(TCItems.NETHER_MEMBRANE.get()).has(DataComponents.FIRE_RESISTANT)) {
            problems.add("the membrane itself burns");
        }
        finish(helper, "membrane checks", 5, problems);
    }

    /** Touching a Nether Explorer: membrane into the inventory, the research learned, the body gone. */
    @GameTest(template = "empty")
    public static void nether_explorer(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, false);
        NetherExplorer explorer = helper.spawn(TCEntities.NETHER_EXPLORER.get(), new BlockPos(1, 1, 1));
        explorer.interact(player, InteractionHand.MAIN_HAND);
        if (!explorer.isRemoved()) {
            problems.add("the explorer is still there");
        }
        if (!player.getInventory().contains(new ItemStack(TCItems.NETHER_MEMBRANE.get()))) {
            problems.add("no membrane in the inventory");
        }
        if (!PlayerResearchAccess.of(player).hasCompleted(NetherExplorer.RESEARCH)) {
            problems.add("the Nether Membrane research isn't complete");
        }
        // Hit instead: the membrane drops as an item.
        NetherExplorer hit = helper.spawn(TCEntities.NETHER_EXPLORER.get(), new BlockPos(1, 1, 1));
        hit.hurt(helper.getLevel().damageSources().playerAttack(player), 1.0F);
        boolean dropped = !helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                hit.getBoundingBox().inflate(3.0), e -> e.getItem().is(TCItems.NETHER_MEMBRANE.get())).isEmpty();
        if (!hit.isRemoved() || !dropped) {
            problems.add("hitting an explorer: removed " + hit.isRemoved() + ", membrane dropped " + dropped);
        }
        NetherExplorer swimmer = helper.spawn(TCEntities.NETHER_EXPLORER.get(), new BlockPos(1, 1, 1));
        if (swimmer.hurt(helper.getLevel().damageSources().lava(), 4.0F) || swimmer.isRemoved()) {
            problems.add("lava disturbs a Nether Explorer");
        }
        finish(helper, "explorer checks", 4, problems);
    }

    /** A smart taint spider is tainted and hunts nothing on its own; it keeps no drops. */
    @GameTest(template = "empty")
    public static void smart_taint_spider(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Spider spider = SmartTaintSpiders.spawn(helper.getLevel(), Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))), 0.0F);
        if (spider == null) {
            helper.fail("no spider spawned");
            return;
        }
        if (!Taint.isTainted(spider) || !SmartTaintSpiders.isSmart(spider)) {
            problems.add("tainted " + Taint.isTainted(spider) + ", smart " + SmartTaintSpiders.isSmart(spider));
        }
        if (spider.targetSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof NearestAttackableTargetGoal<?>)) {
            problems.add("it still seeks targets on its own");
        }
        if (SmartTaintSpiders.isPlainTaintSpider(spider)) {
            problems.add("it counts as a plain taint spider");
        }
        finish(helper, "smart spider checks", 3, problems);
    }

    /** The haunt tag resolves to real structures (villages at least), so Thaumaturges can spawn somewhere. */
    @GameTest(template = "empty")
    public static void thaumaturge_haunts(GameTestHelper helper) {
        var tag = helper.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).getTag(TCSpawns.HAUNTS);
        int size = tag.map(t -> t.size()).orElse(0);
        LOG.info("Pack test: {} structures in the Thaumaturge haunts", size);
        // Periodic natural spawns never bring Thaumaturges (only a haunt's chunk generation does).
        BlockPos floor = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.getLevel().setBlockAndUpdate(floor.below(), net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState());
        boolean natural = net.minecraft.world.entity.SpawnPlacements.checkSpawnRules(TCEntities.THAUMATURGE.get(), helper.getLevel(),
                net.minecraft.world.entity.MobSpawnType.NATURAL, floor, helper.getLevel().random);
        boolean egg = net.minecraft.world.entity.SpawnPlacements.checkSpawnRules(TCEntities.THAUMATURGE.get(), helper.getLevel(),
                net.minecraft.world.entity.MobSpawnType.SPAWN_EGG, floor, helper.getLevel().random);
        if (size < 6) {
            helper.fail("the haunt tag holds " + size + " structures");
        } else if (natural || !egg) {
            helper.fail("Thaumaturge spawn rules: periodic natural spawn allowed " + natural + ", spawn egg allowed " + egg);
        } else {
            helper.succeed();
        }
    }
}

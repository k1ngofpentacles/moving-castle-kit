package dev.movingcastle.packtest;

import com.breakinblocks.neovitae.api.soul.AnimaTicket;
import com.breakinblocks.neovitae.api.soul.IAnima;
import com.breakinblocks.neovitae.common.datacomponent.Binding;
import com.breakinblocks.neovitae.common.datacomponent.NVDataComponents;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import dev.movingcastle.thaumicconcilium.entity.mob.VengefulGolem;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletApi;
import dev.movingcastle.thaumicconcilium.item.DrainageSyringe;
import dev.movingcastle.thaumicconcilium.lithograph.PartyStats;
import dev.movingcastle.thaumicconcilium.registry.TCDataComponents;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.world.Enslave;
import dev.visfox.forbiddenreforged.integration.neovitae.NvLp;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * Phase 10-5: Earmuffs (R6 A), the Blood Bracelet (Neo Vitae), the Drainage Syringe (Horizons + Botania + Neo Vitae, Q6 B) and the blood
 * glyph of the Astral Monitor and party HUD. Each test skips cleanly (and passes) when its mods are absent. Neo Vitae and Botania types sit in the
 * nested {@link Nv} and {@link BotaniaAccess} so this class loads without them. Batch {@code phase10_blood}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase10BloodTests {
    private static final String BATCH = "phase10_blood";

    private Phase10BloodTests() {
    }

    private static boolean has(String mod) {
        return ModList.get().isLoaded(mod);
    }

    private static boolean syringeMods() {
        return has("thaumichorizons") && has("botania") && has("neovitae");
    }

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (var primal : TTAspects.PRIMALS) {
            sum += WandVisHelper.getVis(wand, primal);
        }
        return sum;
    }

    /** Neo Vitae helpers, loaded only when a test has checked for the mod. */
    private static final class Nv {
        static void set(UUID owner, int amount) {
            net_(owner).set(AnimaTicket.create(amount), Integer.MAX_VALUE);
        }

        static IAnima net_(UUID owner) {
            return NvLp.network(owner);
        }

        static int lp(UUID owner) {
            return net_(owner).getCurrentEV();
        }

        static void bind(ItemStack stack, UUID owner) {
            stack.set(NVDataComponents.BINDING.get(), new Binding(owner, "owner"));
        }

        static ItemStack orb(String tier, UUID owner) {
            ItemStack orb = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("neovitae:blood_orb_" + tier)));
            bind(orb, owner);
            return orb;
        }
    }

    private static void wear(ServerPlayer player, ItemStack bracelet) {
        CuriosApi.getCuriosInventory(player).flatMap(inv -> inv.getStacksHandler("bracelet"))
                .ifPresent(h -> h.getStacks().setStackInSlot(0, bracelet));
    }

    private static ItemStack bloodBracelet(ServerPlayer owner) {
        ItemStack bracelet = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "blood_bracelet")));
        Nv.bind(bracelet, owner.getUUID());
        return bracelet;
    }

    /** One pass of the rod's own update at a tick the staff acts on. */
    private static void tickRod(ItemStack bracelet, ServerPlayer player) {
        player.tickCount = 25;
        WandVisHelper.getParts(bracelet).rod().onUpdate().onUpdate(bracelet, player);
    }

    // ------------------------------------------------------------------ Earmuffs

    @GameTest(template = "big", batch = BATCH)
    public static void earmuffs_in_tag_and_muffle_the_golem(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ItemStack muffs = new ItemStack(TCItems.EARMUFFS.get());
        if (!muffs.is(VengefulGolem.MUFFLES_BELLS)) {
            problems.add("the earmuffs are not in thaumicconcilium:muffles_bells");
        }
        if (new ItemStack(Items.LEATHER_HELMET).is(VengefulGolem.MUFFLES_BELLS)) {
            problems.add("a leather helmet muffles the bell");
        }
        ServerPlayer p = TestSupport.player(helper, "p105muff");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        VengefulGolem g = TCEntitiesGolem.make(level, at);
        p.moveTo(at.x + 5.0, at.y, at.z);
        p.setItemSlot(EquipmentSlot.HEAD, muffs);
        if (!VengefulGolem.muffed(p)) {
            problems.add("muffed() is false with earmuffs on");
        }
        int enslavedWith = 0;
        for (long seed = 0; seed < 60; seed++) {
            Enslave.set(p, false);
            g.getRandom().setSeed(seed);
            g.performRangedAttack(p, 1.0F);
            if (Enslave.isEnslaved(p)) {
                enslavedWith++;
            }
        }
        if (enslavedWith != 0) {
            problems.add("the golem enslaved a player wearing earmuffs " + enslavedWith + " times in 60 tries");
        }
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        int enslavedWithout = 0;
        for (long seed = 0; seed < 60; seed++) {
            Enslave.set(p, false);
            g.getRandom().setSeed(seed);
            g.performRangedAttack(p, 1.0F);
            if (Enslave.isEnslaved(p)) {
                enslavedWithout++;
            }
        }
        if (enslavedWithout == 0) {
            problems.add("the golem never enslaved a player in a leather helmet in 60 tries");
        }
        Enslave.set(p, false);
        TestSupport.done(helper, problems);
    }

    /** The golem factory (kept out of the test body so the class reads like its siblings). */
    private static final class TCEntitiesGolem {
        static VengefulGolem make(ServerLevel level, Vec3 at) {
            VengefulGolem g = dev.movingcastle.thaumicconcilium.registry.TCEntities.VENGEFUL_GOLEM.get().create(level);
            g.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            return g;
        }
    }

    // ------------------------------------------------------------------ Blood Bracelet

    @GameTest(template = "empty", batch = BATCH)
    public static void blood_bracelet_exists_only_with_neovitae(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        boolean registered = BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "blood_bracelet"));
        if (registered != has("neovitae")) {
            problems.add("blood bracelet registered=" + registered + " with neovitae loaded=" + has("neovitae"));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void blood_bracelet_refills_worn_not_carried(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!has("neovitae")) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer p = TestSupport.player(helper, "p105worn");
        p.setHealth(20.0F);
        // carried in the main inventory only: nothing
        ItemStack carried = bloodBracelet(p);
        Nv.set(p.getUUID(), 100000);
        p.getInventory().setItem(0, carried);
        int before = totalVis(carried);
        tickRod(carried, p);
        if (totalVis(carried) != before || Nv.lp(p.getUUID()) != 100000) {
            problems.add("a carried (not worn) bracelet refilled: vis +" + (totalVis(carried) - before) + ", LP " + Nv.lp(p.getUUID()));
        }
        p.getInventory().clearContent();
        // worn: one vis of each primal, 4 LP per centivis with the alchemical cap
        ItemStack worn = bloodBracelet(p);
        wear(p, worn);
        before = totalVis(worn);
        tickRod(worn, p);
        int gained = totalVis(worn) - before;
        int paid = 100000 - Nv.lp(p.getUUID());
        if (gained != 600) {
            problems.add("worn bracelet gained " + gained + " centivis, expected 600");
        }
        if (paid != 6 * 100 * 4) {
            problems.add("worn bracelet paid " + paid + " LP, expected " + (6 * 100 * 4) + " (4 per centivis with the alchemical cap)");
        }
        if (WandVisHelper.getMaxVis(worn) != 5000) {
            problems.add("the bracelet holds " + WandVisHelper.getMaxVis(worn) + " centivis, expected 5000 (50 vis)");
        }
        // not on the staff's period: nothing
        p.tickCount = 26;
        int mid = totalVis(worn);
        WandVisHelper.getParts(worn).rod().onUpdate().onUpdate(worn, p);
        if (totalVis(worn) != mid) {
            problems.add("the bracelet refilled off the 25-tick period");
        }
        wear(p, ItemStack.EMPTY);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void blood_bracelet_health_fallback_kills_at_three(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!has("neovitae")) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer p = TestSupport.player(helper, "p105hurt");
        ItemStack worn = bloodBracelet(p);
        wear(p, worn);
        Nv.set(p.getUUID(), 0);
        p.setHealth(20.0F);
        int before = totalVis(worn);
        tickRod(worn, p);
        if (totalVis(worn) - before != 100 || Math.abs(p.getHealth() - 17.0F) > 0.01F) {
            problems.add("health fallback: vis +" + (totalVis(worn) - before) + ", health " + p.getHealth() + " (expected +100 and 17)");
        }
        // At 3 health or fewer the staff rod still pays (with the wearer's life): it paid vis. A fake player is invulnerable, so the
        // death itself cannot be observed here; the vanilla wand rod (which never kills) is tested by FmBloodMagicTests.
        p.setHealth(3.0F);
        int atThree = totalVis(worn);
        tickRod(worn, p);
        if (totalVis(worn) - atThree != 100) {
            problems.add("at 3 health the bracelet paid " + (totalVis(worn) - atThree) + " centivis, expected 100 (it kills the wearer for it)");
        }
        // The kill is the damage source's job: a plain heal above 3 pays 3 health, not death.
        p.setHealth(4.0F);
        tickRod(worn, p);
        if (Math.abs(p.getHealth() - 1.0F) > 0.01F) {
            problems.add("at 4 health the bracelet should take 3 and leave 1, left " + p.getHealth());
        }
        wear(p, ItemStack.EMPTY);
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ Drainage Syringe

    @GameTest(template = "empty", batch = BATCH)
    public static void syringe_exists_only_with_all_three_mods(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        boolean registered = TCItems.DRAINAGE_SYRINGE != null;
        if (registered != syringeMods()) {
            problems.add("syringe registered=" + registered + " but horizons/botania/neovitae loaded=" + syringeMods());
        }
        if (registered) {
            ItemStack stack = new ItemStack(TCItems.DRAINAGE_SYRINGE.get());
            DrainageSyringe.State s = DrainageSyringe.state(stack);
            if (s.type() != 0 || s.amount() != 0 || s.open()) {
                problems.add("an absent component is not type 0, amount 0, closed: " + s);
            }
            if (stack.getUseAnimation() != net.minecraft.world.item.UseAnim.BOW || stack.getUseDuration(null) != 72000) {
                problems.add("syringe use animation/duration: " + stack.getUseAnimation() + " " + stack.getUseDuration(null));
            }
        }
        TestSupport.done(helper, problems);
    }

    /** A player facing east with the syringe in hand, and {@code target} 2 blocks east. */
    private static ServerPlayer holder(GameTestHelper helper, String name, ItemStack syringe, Vec3 at) {
        ServerPlayer p = TestSupport.player(helper, name);
        p.moveTo(at.x, at.y, at.z, -90.0F, 0.0F);
        p.setItemInHand(InteractionHand.MAIN_HAND, syringe);
        return p;
    }

    private static void drawOnce(ServerPlayer p, ItemStack syringe) {
        p.setItemInHand(InteractionHand.MAIN_HAND, syringe);
        syringe.getItem().onUseTick(p.level(), p, syringe, 72000);   // 72000 % 40 == 0: a draw tick
    }

    @GameTest(template = "big", batch = BATCH)
    public static void syringe_draws_from_mobs(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!syringeMods()) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 4.5));
        ItemStack syringe = new ItemStack(TCItems.DRAINAGE_SYRINGE.get());
        ServerPlayer p = holder(helper, "p105draw", syringe, at);
        Mob zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(3, 1, 4));
        zombie.moveTo(at.x + 2.0, at.y, at.z, 0.0F, 0.0F);
        // type 0 (vis): +10, the zombie loses maxHealth / 10
        float max = zombie.getMaxHealth();
        zombie.invulnerableTime = 0;
        drawOnce(p, syringe);
        DrainageSyringe.State s = DrainageSyringe.state(syringe);
        // the hit is maxHealth / 10 before the zombie's armour (2 points: 4 per cent off)
        float lost = max - zombie.getHealth();
        if (s.amount() != 10 || lost <= 0.0F || lost > max / 10.0F + 0.01F) {
            problems.add("vis draw: amount " + s.amount() + ", zombie lost " + lost + " (want 10 and at most " + max / 10.0F + ")");
        }
        // mana and blood: the original's steps
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(1, 0, false));
        zombie.setHealth(max);
        zombie.invulnerableTime = 0;
        drawOnce(p, syringe);
        if (DrainageSyringe.state(syringe).amount() != 5000) {
            problems.add("mana draw gave " + DrainageSyringe.state(syringe).amount() + ", want 5000");
        }
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(2, 0, false));
        zombie.setHealth(max);
        zombie.invulnerableTime = 0;
        drawOnce(p, syringe);
        if (DrainageSyringe.state(syringe).amount() != 20000) {
            problems.add("blood draw gave " + DrainageSyringe.state(syringe).amount() + ", want 20000");
        }
        // capped
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(2, 490000, false));
        zombie.setHealth(max);
        zombie.invulnerableTime = 0;
        drawOnce(p, syringe);
        if (DrainageSyringe.state(syringe).amount() != 500000) {
            problems.add("blood draw is not capped at 500000: " + DrainageSyringe.state(syringe).amount());
        }
        // refuses at half health or less
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(0, 0, false));
        zombie.setHealth(max / 2.0F);
        zombie.invulnerableTime = 0;
        drawOnce(p, syringe);
        if (DrainageSyringe.state(syringe).amount() != 0 || zombie.getHealth() != max / 2.0F) {
            problems.add("drew from a mob at half health: amount " + DrainageSyringe.state(syringe).amount() + ", health " + zombie.getHealth());
        }
        zombie.discard();
        // refuses golems
        Mob golem = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(3, 1, 4));
        golem.moveTo(at.x + 2.0, at.y, at.z, 0.0F, 0.0F);
        golem.invulnerableTime = 0;
        drawOnce(p, syringe);
        if (DrainageSyringe.state(syringe).amount() != 0 || golem.getHealth() != golem.getMaxHealth()) {
            problems.add("drew from a golem: amount " + DrainageSyringe.state(syringe).amount() + ", health " + golem.getHealth());
        }
        golem.discard();
        // nothing in reach: nothing
        drawOnce(p, syringe);
        if (DrainageSyringe.state(syringe).amount() != 0) {
            problems.add("drew with nothing in reach");
        }
        TestSupport.done(helper, problems);
    }

    /** A drawn-from player loses 5000 centivis of each primal, a million mana and a million LP (fake players cannot be hurt, so the loss helpers run directly). */
    @GameTest(template = "empty", batch = BATCH)
    public static void syringe_drains_players_of_each_type(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!syringeMods()) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer victim = TestSupport.player(helper, "p105victim");
        ItemStack syringe = new ItemStack(TCItems.DRAINAGE_SYRINGE.get());
        // vis: 5000 centivis of each primal from an inventory wand (a silverwood iron wand holds 25 vis = 2500, so use the whole of it twice)
        ItemStack wand = TestSupport.fullWand();
        ItemStack second = TestSupport.fullWand();
        victim.getInventory().setItem(20, wand);   // not on the hotbar: the original walks the whole inventory
        victim.getInventory().setItem(21, second);
        int before = totalVis(wand) + totalVis(second);
        DrainageSyringe.consumeVisFromInventory(victim, DrainageSyringe.PLAYER_VIS_CENTIVIS);
        int taken = before - totalVis(wand) - totalVis(second);
        int perPrimalMax = WandVisHelper.getMaxVis(wand) + WandVisHelper.getMaxVis(second);
        int want = 6 * Math.min(DrainageSyringe.PLAYER_VIS_CENTIVIS, perPrimalMax);
        if (taken != want) {
            problems.add("vis drain took " + taken + " centivis, want " + want);
        }
        // mana
        ItemStack tablet = BotaniaAccess.fullTablet();
        victim.getInventory().setItem(22, tablet);
        int mana0 = BotaniaAccess.mana(tablet);
        dev.movingcastle.thaumicconcilium.integration.botania.BotaniaMana.take(victim, syringe, DrainageSyringe.PLAYER_MANA);
        int mana1 = BotaniaAccess.mana(tablet);
        if (mana1 >= mana0 || mana0 - mana1 > DrainageSyringe.PLAYER_MANA) {
            problems.add("mana drain: " + mana0 + " -> " + mana1);
        }
        // blood
        Nv.set(victim.getUUID(), 300000);
        dev.movingcastle.thaumicconcilium.integration.neovitae.NeoVitaeBlood.drainPlayer(victim, DrainageSyringe.PLAYER_LP);
        if (Nv.lp(victim.getUUID()) != 0) {
            problems.add("LP drain left " + Nv.lp(victim.getUUID()));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void open_syringe_returns_to_the_user(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!syringeMods()) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer p = TestSupport.player(helper, "p105open");
        ItemStack syringe = new ItemStack(TCItems.DRAINAGE_SYRINGE.get());
        p.setItemInHand(InteractionHand.MAIN_HAND, syringe);
        // blood: LP is capped at the ceiling of the orb the user carries (weak: 5000)
        p.getInventory().setItem(5, Nv.orb("weak", p.getUUID()));
        Nv.set(p.getUUID(), 0);
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(2, 40000, true));
        for (int i = 0; i < 4; i++) {
            syringe.getItem().onUseTick(p.level(), p, syringe, 72000);
        }
        if (Nv.lp(p.getUUID()) != 5000) {
            problems.add("LP return was not capped at the weak orb's 5000: " + Nv.lp(p.getUUID()));
        }
        if (DrainageSyringe.state(syringe).amount() != 0) {
            problems.add("blood amount after four returns: " + DrainageSyringe.state(syringe).amount() + ", want 0");
        }
        // mana into the user's mana items
        ItemStack tablet = BotaniaAccess.fullTablet();
        p.getInventory().setItem(6, tablet);
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(1, 5000, true));
        dev.movingcastle.thaumicconcilium.integration.botania.BotaniaMana.take(p, syringe, 10000);   // make room
        int manaBefore = BotaniaAccess.mana(tablet);
        syringe.getItem().onUseTick(p.level(), p, syringe, 72000);
        if (BotaniaAccess.mana(tablet) - manaBefore != 5000 || DrainageSyringe.state(syringe).amount() != 0) {
            problems.add("mana return: tablet " + manaBefore + " -> " + BotaniaAccess.mana(tablet) + ", amount "
                    + DrainageSyringe.state(syringe).amount());
        }
        // vis into a hotbar wand with room
        ItemStack wand = TestSupport.fullWand();
        for (var primal : TTAspects.PRIMALS) {
            WandVisHelper.addRealVis(wand, primal, -2000, true);
        }
        p.getInventory().setItem(1, wand);
        int visBefore = totalVis(wand);
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(0, 10, true));
        syringe.getItem().onUseTick(p.level(), p, syringe, 72000);
        if (totalVis(wand) - visBefore != 1000 || DrainageSyringe.state(syringe).amount() != 0) {
            problems.add("vis return: wand +" + (totalVis(wand) - visBefore) + " centivis (want 1000), amount " + DrainageSyringe.state(syringe).amount());
        }
        // off the period: nothing
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(0, 10, true));
        syringe.getItem().onUseTick(p.level(), p, syringe, 71999);
        if (DrainageSyringe.state(syringe).amount() != 10) {
            problems.add("an open syringe returned off its 20-tick period");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void syringe_type_cycles_only_when_empty(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!syringeMods()) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer p = TestSupport.player(helper, "p105cycle");
        ItemStack syringe = new ItemStack(TCItems.DRAINAGE_SYRINGE.get());
        p.setShiftKeyDown(true);
        for (int expect : new int[] {1, 2, 0}) {
            syringe.getItem().onEntitySwing(syringe, p, InteractionHand.MAIN_HAND);
            if (DrainageSyringe.state(syringe).type() != expect) {
                problems.add("empty syringe: type is " + DrainageSyringe.state(syringe).type() + ", want " + expect);
            }
        }
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(0, 10, false));
        syringe.getItem().onEntitySwing(syringe, p, InteractionHand.MAIN_HAND);
        if (DrainageSyringe.state(syringe).type() != 0) {
            problems.add("a syringe holding vis changed type");
        }
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(0, 0, false));
        p.setShiftKeyDown(false);
        syringe.getItem().onEntitySwing(syringe, p, InteractionHand.MAIN_HAND);
        if (DrainageSyringe.state(syringe).type() != 0) {
            problems.add("a swing without Shift changed the type");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ party HUD blood

    @GameTest(template = "empty", batch = BATCH)
    public static void party_stats_blood_frames(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!has("neovitae")) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer p = TestSupport.player(helper, "p105party");
        if (PartyStats.of(p).blood() != -1) {
            problems.add("no orb: blood frame is " + PartyStats.of(p).blood() + ", want -1 (hidden)");
        }
        p.getInventory().setItem(3, Nv.orb("weak", p.getUUID()));   // ceiling 5000
        Nv.set(p.getUUID(), 0);
        if (PartyStats.of(p).blood() != 0) {
            problems.add("empty network: blood frame is " + PartyStats.of(p).blood() + ", want 0");
        }
        Nv.set(p.getUUID(), 2500);
        if (PartyStats.of(p).blood() != 4) {
            problems.add("half network: blood frame is " + PartyStats.of(p).blood() + ", want 4");
        }
        Nv.set(p.getUUID(), 5000);
        if (PartyStats.of(p).blood() != 9) {
            problems.add("full network: blood frame is " + PartyStats.of(p).blood() + ", want 9");
        }
        TestSupport.done(helper, problems);
    }

    /** The ceiling is the best orb ever had: dropping the orb keeps the glyph and the syringe's LP cap. */
    @GameTest(template = "empty", batch = BATCH)
    public static void blood_ceiling_remembers_the_best_orb(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!has("neovitae") || !syringeMods()) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer p = TestSupport.player(helper, "p105ceil");
        if (dev.movingcastle.thaumicconcilium.world.BloodCeiling.get(p) != 0) {
            problems.add("a new player has a blood ceiling");
        }
        p.getInventory().setItem(3, Nv.orb("apprentice", p.getUUID()));   // 25000
        Nv.set(p.getUUID(), 25000);
        if (PartyStats.of(p).blood() != 9) {
            problems.add("with the orb: blood frame " + PartyStats.of(p).blood() + ", want 9");
        }
        p.getInventory().clearContent();   // the orb is gone
        if (PartyStats.of(p).blood() != 9) {
            problems.add("orb dropped: blood frame " + PartyStats.of(p).blood() + ", want 9 (the record stays)");
        }
        // a lesser orb later never lowers it
        p.getInventory().setItem(3, Nv.orb("weak", p.getUUID()));
        p.getInventory().clearContent();
        if (dev.movingcastle.thaumicconcilium.world.BloodCeiling.get(p) != 25000) {
            problems.add("ceiling is " + dev.movingcastle.thaumicconcilium.world.BloodCeiling.get(p) + ", want 25000");
        }
        // the syringe's give-back caps at the remembered 25000 with no orb carried
        ItemStack syringe = new ItemStack(TCItems.DRAINAGE_SYRINGE.get());
        p.setItemInHand(InteractionHand.MAIN_HAND, syringe);
        Nv.set(p.getUUID(), 0);
        syringe.set(TCDataComponents.SYRINGE.get(), new DrainageSyringe.State(2, 40000, true));
        for (int i = 0; i < 3; i++) {
            syringe.getItem().onUseTick(p.level(), p, syringe, 72000);
        }
        if (Nv.lp(p.getUUID()) != 25000) {
            problems.add("LP return with the orb dropped: " + Nv.lp(p.getUUID()) + ", want 25000 (20000 + 5000, capped)");
        }
        // it survives a save (the codec) and death (copyOnDeath is on the attachment type)
        var tag = p.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        if (!tag.toString().contains("blood_ceiling")) {
            problems.add("the ceiling is not serialised with the player");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ data

    @GameTest(template = "empty", batch = BATCH)
    public static void new_data_files_resolve(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var recipes = level.getServer().getRecipeManager();
        record Want(String recipe, boolean present) {
        }
        List<Want> wants = List.of(
                new Want("earmuffs", true),
                new Want("infusion/blood_bracelet", has("neovitae")),
                new Want("infusion/drainage_syringe", syringeMods()));
        for (Want w : wants) {
            boolean found = recipes.byKey(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", w.recipe())).isPresent();
            if (found != w.present()) {
                problems.add("recipe " + w.recipe() + ": present=" + found + ", expected " + w.present());
            }
        }
        if (!BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "earmuffs"))) {
            problems.add("earmuffs item missing");
        }
        TestSupport.done(helper, problems);
    }
}

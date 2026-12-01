package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.golems.GolemDispatch;
import com.leclowndu93150.thaumaturge.api.golems.seals.SealPos;
import com.leclowndu93150.thaumaturge.api.golems.tasks.Task;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.leclowndu93150.thaumaturge.content.golem.seals.SealEntity;
import com.leclowndu93150.thaumaturge.content.golem.seals.SealHandler;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.entity.GolemBydlo;
import dev.movingcastle.thaumicconcilium.golem.AssistantBehavior;
import dev.movingcastle.thaumicconcilium.golem.BydloCommands;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.registry.TCSeals;
import dev.movingcastle.thaumichorizons.registry.THDataComponents;
import dev.movingcastle.thaumichorizons.registry.THItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 8, cycle 1: the Assistant seal (filter, jarring rule, Order and Entropy) and the Golem Bydlo (stats, riding, Excavation
 * respecting BreakEvent, the punch). Seals and entities are removed at the end of each test.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase8GolemTests {
    private static final ResourceLocation ASSISTANT = ThaumicConcilium.id("assistant");
    private static final String BATCH = "phase8_golems";

    private Phase8GolemTests() {
    }

    // ---------------------------------------------------------------- helpers
    private static SealEntity place(ServerLevel level, BlockPos pos, ServerPlayer owner) {
        SealPos at = new SealPos(pos, Direction.UP);
        if (!SealHandler.place(level, at, ASSISTANT, TCSeals.ASSISTANT.get(), owner)) {
            throw new IllegalStateException("could not place the Assistant seal at " + pos);
        }
        return SealHandler.getSealEntity(level, at);
    }

    private static ItemStack bloodSample(EntityType<?> type) {
        ItemStack sample = new ItemStack(THItems.BLOOD_SAMPLE.get());
        CompoundTag tag = new CompoundTag();
        tag.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
        tag.putString("th_name", type.getDescription().getString());
        sample.set(THDataComponents.CRITTER.get(), CustomData.of(tag));
        return sample;
    }

    private static <T extends Entity> T spawn(ServerLevel level, EntityType<T> type, BlockPos pos) {
        T e = type.create(level);
        e.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
        level.addFreshEntity(e);
        return e;
    }

    private static Spell spell(String... parts) {
        List<SpellNode> kids = new ArrayList<>();
        for (String part : parts) {
            String[] ns = part.contains(":") ? part.split(":") : new String[] {"thaumaturge", part};
            kids.add(new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(ns[0], ns[1])),
                    Optional.empty(), Map.of(), List.of()));
        }
        return new Spell(CastStyle.INSTANT, new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY,
                ResourceLocation.fromNamespaceAndPath("thaumaturge", "origin")), Optional.empty(), Map.of(), kids));
    }

    private static EntityThaumaturgeGolem golemWithJar(ServerLevel level, BlockPos pos, double damage) {
        EntityThaumaturgeGolem golem = TTEntities.THAUMATURGE_GOLEM.get().create(level);
        golem.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
        golem.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(damage);
        level.addFreshEntity(golem);
        golem.hands().hold(new ItemStack(TTItems.JAR_NORMAL.get()));
        return golem;
    }

    /**
     * A real ServerPlayer with a connection that goes nowhere: FakePlayers refuse to ride, and the GameTest mock player's
     * join trips over Modonomicon's payload registration. Not added to the level or the player list.
     */
    private static ServerPlayer rider(GameTestHelper helper, String name) {
        ServerLevel level = helper.getLevel();
        com.mojang.authlib.GameProfile profile = new com.mojang.authlib.GameProfile(
                java.util.UUID.nameUUIDFromBytes(("p8-" + name).getBytes()), name);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, net.minecraft.server.level.ClientInformation.createDefault());
        new net.minecraft.server.network.ServerGamePacketListenerImpl(level.getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), player,
                net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false));
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        return player;
    }

    private static int jarCount(EntityThaumaturgeGolem golem) {
        int n = 0;
        for (ItemStack s : golem.hands().contents()) {
            if (s.is(TTItems.JAR_NORMAL.get())) {
                n += s.getCount();
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- the Assistant seal
    @GameTest(template = "empty", batch = BATCH)
    public static void assistant_registered_with_recipe_and_research(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var type = GolemDispatch.sealType(ASSISTANT).orElse(null);
        if (type == null) {
            problems.add("thaumicconcilium:assistant is not in Thaumaturge's seal registry");
        } else {
            if (type.filter().isEmpty() || type.filter().get().slots() != AssistantBehavior.FILTER_SLOTS) {
                problems.add("the Assistant filter should have 9 slots: " + type.filter());
            }
            if (!type.hasArea()) {
                problems.add("the Assistant seal should be an area seal");
            }
            if (type.placer() != TCItems.SEAL_ASSISTANT.get()) {
                problems.add("placer item is not seal_assistant: " + type.placer());
            }
            if (!type.settings().contains(AssistantBehavior.ORDER) || !type.settings().contains(AssistantBehavior.ENTROPY)) {
                problems.add("Order and Entropy settings are missing: " + type.settings());
            }
        }
        if (helper.getLevel().getServer().getRecipeManager().byKey(ThaumicConcilium.id("infusion/seal_assistant")).isEmpty()) {
            problems.add("the infusion recipe thaumicconcilium:infusion/seal_assistant is missing");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void assistant_hunt_filter(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p8flt");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        SealEntity seal = place(level, pos, p);
        var cow = spawn(level, EntityType.COW, pos.above());
        var calf = spawn(level, EntityType.COW, pos.above());
        calf.setAge(-24000);
        var zombie = spawn(level, EntityType.ZOMBIE, pos.above());
        var wolf = spawn(level, EntityType.WOLF, pos.above());
        wolf.tame(p);
        var pig = spawn(level, EntityType.PIG, pos.above());
        var wither = spawn(level, EntityType.WITHER, pos.above());
        var golem = spawn(level, TTEntities.THAUMATURGE_GOLEM.get(), pos.above());
        var iron = spawn(level, EntityType.IRON_GOLEM, pos.above());
        int tested = 0;
        // default: passive adults only
        tested += expect(problems, "default: adult cow", AssistantBehavior.wants(seal, cow), true);
        tested += expect(problems, "default: calf", AssistantBehavior.wants(seal, calf), false);
        tested += expect(problems, "default: zombie", AssistantBehavior.wants(seal, zombie), false);
        tested += expect(problems, "default: tamed wolf of the owner", AssistantBehavior.wants(seal, wolf), false);
        tested += expect(problems, "default: iron golem", AssistantBehavior.wants(seal, iron), false);
        tested += expect(problems, "jar rules: fake player", AssistantBehavior.jarrable(p), false);
        tested += expect(problems, "jar rules: wither (boss)", AssistantBehavior.jarrable(wither), false);
        tested += expect(problems, "jar rules: Thaumaturge golem", AssistantBehavior.jarrable(golem), false);
        tested += expect(problems, "jar rules: cow", AssistantBehavior.jarrable(cow), true);
        // a blood sample whitelists a species, a hostile one too, but a boss stays refused
        seal.filter().orElseThrow().setStack(0, bloodSample(EntityType.PIG));
        tested += expect(problems, "pig sample: pig", AssistantBehavior.wants(seal, pig), true);
        tested += expect(problems, "pig sample: cow", AssistantBehavior.wants(seal, cow), false);
        seal.filter().orElseThrow().setStack(1, bloodSample(EntityType.ZOMBIE));
        tested += expect(problems, "zombie sample: zombie (no Entropy needed)", AssistantBehavior.wants(seal, zombie), true);
        seal.filter().orElseThrow().setStack(2, bloodSample(EntityType.WITHER));
        tested += expect(problems, "wither sample: wither (bosses are never jarred)", AssistantBehavior.wants(seal, wither), false);
        tested += expect(problems, "wanted species", AssistantBehavior.wanted(seal).size() == 3, true);
        // a sample with no id (invalid) is skipped, no exception
        seal.filter().orElseThrow().setStack(3, new ItemStack(THItems.BLOOD_SAMPLE.get()));
        tested += expect(problems, "invalid sample ignored", AssistantBehavior.wanted(seal).size() == 3, true);
        if (tested < 15) {
            problems.add("only " + tested + " checks ran");
        }
        for (Entity e : List.of(cow, calf, zombie, wolf, pig, wither, golem, iron)) {
            e.discard();
        }
        SealHandler.removeSealEntity(level, seal.pos(), true);
        TestSupport.done(helper, problems);
    }

    private static int expect(List<String> problems, String what, boolean actual, boolean wanted) {
        if (actual != wanted) {
            problems.add(what + ": expected " + wanted + ", got " + actual);
        }
        return 1;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void assistant_order_and_entropy_settings(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p8set");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        SealEntity seal = place(level, pos, p);
        var zombie = spawn(level, EntityType.ZOMBIE, pos.above());
        var cow = spawn(level, EntityType.COW, pos.above());
        var golem = golemWithJar(level, pos.above(), 12.0);   // cow health 10, zombie 20
        Task onCow = Task.onEntity(seal.pos(), cow);
        Task onZombie = Task.onEntity(seal.pos(), zombie);
        expect(problems, "Entropy off: zombie wanted", AssistantBehavior.wants(seal, zombie), false);
        seal.setSetting(AssistantBehavior.ENTROPY, true);
        expect(problems, "Entropy on: zombie wanted", AssistantBehavior.wants(seal, zombie), true);
        expect(problems, "Entropy on: cow still wanted", AssistantBehavior.wants(seal, cow), true);
        // Order: the golem only takes prey its blow finishes (12 >= 10 cow, 12 < 20 zombie)
        expect(problems, "Order off: golem takes the zombie task", seal.behavior().canPerform(seal, golem, onZombie), true);
        seal.setSetting(AssistantBehavior.ORDER, true);
        expect(problems, "Order on: golem takes the cow task (weak enough)", seal.behavior().canPerform(seal, golem, onCow), true);
        expect(problems, "Order on: golem refuses the zombie task (too healthy)", seal.behavior().canPerform(seal, golem, onZombie), false);
        zombie.setHealth(5.0F);
        expect(problems, "Order on: weakened zombie accepted", seal.behavior().canPerform(seal, golem, onZombie), true);
        // no jar in the hands: refused whatever the setting
        golem.hands().release(new ItemStack(TTItems.JAR_NORMAL.get()));
        expect(problems, "no jar: golem refuses", seal.behavior().canPerform(seal, golem, onCow), false);
        for (Entity e : List.of(zombie, cow, golem)) {
            e.discard();
        }
        SealHandler.removeSealEntity(level, seal.pos(), true);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void assistant_jars_when_damage_reaches_health_else_hits(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p8jar");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        SealEntity seal = place(level, pos, p);
        var cow = spawn(level, EntityType.COW, pos.above());
        cow.setHealth(10.0F);
        var golem = golemWithJar(level, pos.above(), 4.0);
        Task task = Task.onEntity(seal.pos(), cow);
        if (jarCount(golem) != 1) {
            problems.add("the golem should hold one empty jar to begin with, holds " + jarCount(golem));
        }
        // damage 4 < health 10: it hits, the jar stays, the cow lives
        boolean done = seal.behavior().completeTask(level, seal, golem, task);
        if (done || task.isEnded()) {
            problems.add("a hit is not the end of the task (done=" + done + ", ended=" + task.isEnded() + ")");
        }
        if (!cow.isAlive() || cow.getHealth() >= 10.0F) {
            problems.add("the blow should hurt the cow: alive=" + cow.isAlive() + " health=" + cow.getHealth());
        }
        if (jarCount(golem) != 1) {
            problems.add("no jar may be used on a hit, golem holds " + jarCount(golem));
        }
        // damage >= health: it jars
        golem.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(12.0);
        cow.setHealth(6.0F);
        done = seal.behavior().completeTask(level, seal, golem, task);
        if (!done || !task.isEnded()) {
            problems.add("jarring should complete and end the task (done=" + done + ", ended=" + task.isEnded() + ")");
        }
        if (cow.isAlive() && !cow.isRemoved()) {
            problems.add("the jarred cow should be gone");
        }
        if (jarCount(golem) != 0) {
            problems.add("the empty jar should be consumed, golem holds " + jarCount(golem));
        }
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3.0), i -> i.getItem().is(THItems.SOUL_JAR.get()));
        if (drops.size() != 1) {
            problems.add("exactly one filled jar should drop at the golem, found " + drops.size());
        } else {
            CustomData data = drops.get(0).getItem().get(THDataComponents.CRITTER.get());
            String id = data == null ? "<none>" : data.copyTag().getString("id");
            if (!id.equals("minecraft:cow")) {
                problems.add("the dropped jar should hold a cow, holds " + id);
            }
            drops.get(0).discard();
        }
        golem.discard();
        SealHandler.removeSealEntity(level, seal.pos(), true);
        TestSupport.done(helper, problems);
    }

    /** True for goals from our mods or vanilla (foreign add-on goals are not counted against idle cost). */
    private static boolean ownGoal(net.minecraft.world.entity.ai.goal.Goal goal) {
        String name = goal.getClass().getName();
        return name.startsWith("dev.movingcastle.") || name.startsWith("net.minecraft.");
    }

    // ---------------------------------------------------------------- the Golem Bydlo
    @GameTest(template = "empty", batch = BATCH)
    public static void bydlo_stats_and_vat_refusal(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        GolemBydlo g = spawn(level, TCEntities.GOLEM_BYDLO.get(), pos);
        if (!(g instanceof AbstractGolem)) {
            problems.add("the Bydlo must be an AbstractGolem (the vat refuses those)");
        }
        if (g.getMaxHealth() != 90.0F || g.getHealth() != 90.0F) {
            problems.add("health should be 90, is " + g.getHealth() + "/" + g.getMaxHealth());
        }
        if (Math.abs(g.getAttributeValue(Attributes.MOVEMENT_SPEED) - 0.2) > 1.0e-6) {
            problems.add("speed should be 0.2, is " + g.getAttributeValue(Attributes.MOVEMENT_SPEED));
        }
        if (g.getBbWidth() != 2.0F || g.getBbHeight() != 3.5F) {
            problems.add("size should be 2.0 x 3.5, is " + g.getBbWidth() + " x " + g.getBbHeight());
        }
        if (Math.abs(g.getAttributeValue(Attributes.STEP_HEIGHT) - 0.5) > 1.0e-6) {
            problems.add("unridden step height should be 0.5, is " + g.getAttributeValue(Attributes.STEP_HEIGHT));
        }
        if (g.removeWhenFarAway(1.0e6)) {
            problems.add("the Bydlo must never despawn");
        }
        // Only goals of ours or vanilla's count: the Forbidden Magic add-on (witchery) adds an EnthrallIgnorePlayerGoal to every Mob on
        // EntityJoinLevelEvent, so a foreign goal is the add-on's cost, not the Bydlo's.
        long ownGoals = g.goalSelector.getAvailableGoals().stream().filter(w -> ownGoal(w.getGoal())).count();
        long ownTargets = g.targetSelector.getAvailableGoals().stream().filter(w -> ownGoal(w.getGoal())).count();
        if (ownGoals != 0 || ownTargets != 0) {
            problems.add("the Bydlo has no goals and no targets (idle cost): " + ownGoals + "/" + ownTargets);
        }
        g.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void bydlo_ride_and_step_height(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        // a real ServerPlayer: FakePlayers refuse to ride anything
        ServerPlayer p = rider(helper, "rider1");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        GolemBydlo g = spawn(level, TCEntities.GOLEM_BYDLO.get(), pos);
        p.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        p.setShiftKeyDown(true);
        g.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND);
        if (g.isVehicle()) {
            problems.add("a sneaking click should not mount (original: right-click without sneaking)");
        }
        p.setShiftKeyDown(false);
        g.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND);
        if (!g.isVehicle() || p.getVehicle() != g) {
            problems.add("a plain right-click did not mount the player");
        }
        if (g.getControllingPassenger() != p) {
            problems.add("the rider should steer: " + g.getControllingPassenger());
        }
        if (Math.abs(g.getAttributeValue(Attributes.STEP_HEIGHT) - 1.0) > 1.0e-6) {
            problems.add("ridden step height should be 1.0, is " + g.getAttributeValue(Attributes.STEP_HEIGHT));
        }
        ServerPlayer other = rider(helper, "rider2");
        if (other.startRiding(g, false)) {
            problems.add("a second rider got on: the Bydlo has one seat");
        }
        p.stopRiding();
        if (Math.abs(g.getAttributeValue(Attributes.STEP_HEIGHT) - 0.5) > 1.0e-6) {
            problems.add("step height should return to 0.5 on dismount, is " + g.getAttributeValue(Attributes.STEP_HEIGHT));
        }
        g.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void bydlo_punch_damage_range_and_friends_spared(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p8pun");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        RandomSource random = RandomSource.create(7);
        float lo = 1000.0F, hi = 0.0F;
        for (int i = 0; i < 4000; i++) {
            float d = GolemBydlo.punchDamage(random);
            lo = Math.min(lo, d);
            hi = Math.max(hi, d);
        }
        if (lo != 10.0F || hi != 24.0F) {
            problems.add("punch damage range should be 10 to 24, sampled " + lo + " to " + hi);
        }
        GolemBydlo g = spawn(level, TCEntities.GOLEM_BYDLO.get(), pos);
        p.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        p.startRiding(g, true);
        var victim = spawn(level, EntityType.IRON_GOLEM, pos.east(2));   // 100 health: survives a few punches
        var far = spawn(level, EntityType.IRON_GOLEM, pos.east(12));
        Wolf pet = spawn(level, EntityType.WOLF, pos.west(2));
        pet.tame(p);
        var cow = spawn(level, EntityType.COW, pos.north(2));
        float before = victim.getHealth();
        List<LivingEntity> hit = BydloCommands.punchAround(level, p, g);
        float taken = before - victim.getHealth();
        if (taken < 10.0F || taken > 24.0F) {
            problems.add("one punch should take 10 to 24 health from the victim (armour of the iron golem aside: it has none), took " + taken);
        }
        if (!hit.contains(victim) || !hit.contains(cow)) {
            problems.add("the victim and the cow in reach should be punched: " + hit.size());
        }
        if (far.getHealth() != far.getMaxHealth()) {
            problems.add("a golem 12 blocks away should be untouched");
        }
        if (pet.getHealth() != pet.getMaxHealth() || hit.contains(pet)) {
            problems.add("a tamed wolf must be spared");
        }
        if (hit.contains(p) || hit.contains(g) || p.getHealth() != p.getMaxHealth()) {
            problems.add("the rider and the Bydlo itself must be spared");
        }
        for (Entity e : List.of(g, victim, far, pet, cow)) {
            e.discard();
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void bydlo_commands_read_the_focus_and_keep_the_cooldown(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p8cmd");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        Spell dig = spell("break", "fortune");
        Spell silk = spell("break", "silk_touch");
        Spell wrath = spell(ThaumicConcilium.MODID + ":wrath_attraction");
        expect(problems, "break focus excavates", BydloCommands.excavates(dig), true);
        expect(problems, "break focus is not wrath", BydloCommands.wrathful(dig), false);
        expect(problems, "wrath focus is wrath", BydloCommands.wrathful(wrath), true);
        expect(problems, "wrath focus does not excavate", BydloCommands.excavates(wrath), false);
        expect(problems, "fortune level 1 by default", BydloCommands.fortuneLevel(dig) == 1, true);
        expect(problems, "no fortune", BydloCommands.fortuneLevel(silk) == 0, true);
        expect(problems, "silk touch part", BydloCommands.silkTouch(silk), true);
        GolemBydlo g = spawn(level, TCEntities.GOLEM_BYDLO.get(), pos);
        p.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        p.startRiding(g, true);
        var victim = spawn(level, EntityType.IRON_GOLEM, pos.east(2));
        float full = victim.getHealth();
        // a wand command inside the 6-tick cooldown is swallowed
        BydloCommands.command(p, g, wrath, null, null);
        float afterOne = victim.getHealth();
        BydloCommands.command(p, g, wrath, null, null);
        if (afterOne >= full) {
            problems.add("the first wrath command should punch (health " + full + " -> " + afterOne + ")");
        }
        if (victim.getHealth() != afterOne) {
            problems.add("the second command in the same tick should be swallowed by the 6-tick cooldown");
        }
        // an unrelated focus does nothing and is not swallowed
        if (BydloCommands.command(p, g, spell("fire"), null, null)) {
            problems.add("a focus with neither Break nor Wrath Attraction should not be a command");
        }
        g.discard();
        victim.discard();
        TestSupport.done(helper, problems);
    }

    /** Cancels breaking of one position (a protected block, as a claim mod would). */
    public static final class Protect {
        public BlockPos protectedPos;
        public int seen;

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onBreak(BlockEvent.BreakEvent event) {
            seen++;
            if (event.getPos().equals(protectedPos)) {
                event.setCanceled(true);
            }
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void bydlo_excavation_respects_break_event(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p8dig");
        BlockPos centre = helper.absolutePos(new BlockPos(1, 100, 1));
        // a 7x7 stone wall in the x/y plane at z = centre.z (so the clicked face is north/south): only 5x5 of it may go
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                level.setBlock(centre.offset(dx, dy, 0), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        BlockPos protectedPos = centre.offset(1, 1, 0);
        Protect protect = new Protect();
        protect.protectedPos = protectedPos;
        NeoForge.EVENT_BUS.register(protect);
        int broken;
        try {
            broken = BydloCommands.excavate(level, p, centre, Direction.NORTH, 0, false);
        } finally {
            NeoForge.EVENT_BUS.unregister(protect);
        }
        if (broken != 24) {
            problems.add("5x5 minus the one protected block = 24 broken, got " + broken);
        }
        if (protect.seen != 25) {
            problems.add("a BreakEvent should fire for each of the 25 blocks, saw " + protect.seen);
        }
        if (!level.getBlockState(protectedPos).is(Blocks.STONE)) {
            problems.add("the protected block was broken despite the cancelled BreakEvent");
        }
        if (level.getBlockState(centre.offset(3, 0, 0)).isAir() || level.getBlockState(centre.offset(0, -3, 0)).isAir()) {
            problems.add("blocks outside the 5x5 plane were broken");
        }
        if (!level.getBlockState(centre).isAir() || !level.getBlockState(centre.offset(-2, -2, 0)).isAir()
                || !level.getBlockState(centre.offset(2, 2, 0)).isAir()) {
            problems.add("the centre and corners of the 5x5 plane should be gone");
        }
        // a depth of one: the blocks behind the plane stay
        level.setBlock(centre.offset(0, 0, 1), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(centre, Blocks.STONE.defaultBlockState(), 3);
        BydloCommands.excavate(level, p, centre, Direction.NORTH, 0, false);
        if (level.getBlockState(centre.offset(0, 0, 1)).isAir()) {
            problems.add("the block one behind the plane was broken (depth should be 1)");
        }
        // silk touch: stone drops itself; without it, cobblestone
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                level.setBlock(centre.offset(dx, dy, 0), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8.0)).forEach(Entity::discard);
        BydloCommands.excavate(level, p, centre, Direction.NORTH, 0, true);
        int stone = 0, cobble = 0;
        for (ItemEntity i : level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8.0))) {
            if (i.getItem().is(Items.STONE)) {
                stone += i.getItem().getCount();
            } else if (i.getItem().is(Items.COBBLESTONE)) {
                cobble += i.getItem().getCount();
            }
            i.discard();
        }
        if (stone != 25 || cobble != 0) {
            problems.add("silk touch should drop 25 stone and no cobblestone, got " + stone + " stone and " + cobble + " cobblestone");
        }
        // clicking something that is not minable by the multi-tool does nothing
        level.setBlock(centre, Blocks.BEDROCK.defaultBlockState(), 3);
        if (BydloCommands.excavate(level, p, centre, Direction.NORTH, 0, false) != 0 || level.getBlockState(centre).isAir()) {
            problems.add("bedrock must not be broken");
        }
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                for (int dz = 0; dz <= 1; dz++) {
                    level.setBlock(centre.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- cycle 2: the species chain through the real vat ritual
    private static final String[] CHAIN = {"brain_littering", "buff_golem"};
    private static final int[][] SPOTS = {{-4, 0}, {4, 0}, {0, -4}, {0, 4}, {-6, 0}, {6, 0}, {0, -6}, {0, 6}, {4, 4}, {-4, -4}, {4, -4}, {-4, 4}};

    private static BlockPos chainVat(GameTestHelper helper) {
        BlockPos o = helper.absolutePos(new BlockPos(5, 1, 5));
        for (int dy = 0; dy < 4; dy++) {
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    boolean centre = dx == 1 && dz == 1;
                    net.minecraft.world.level.block.state.BlockState st;
                    if (dy == 0 || dy == 3) {
                        st = centre ? com.leclowndu93150.thaumaturge.registry.TTBlocks.ALCHEMICAL_CONSTRUCT.get().defaultBlockState()
                                : com.leclowndu93150.thaumaturge.registry.TTBlocks.PLANK_GREATWOOD.get().defaultBlockState();
                    } else {
                        st = centre ? Blocks.WATER.defaultBlockState() : Blocks.GLASS.defaultBlockState();
                    }
                    helper.getLevel().setBlock(o.offset(dx, dy, dz), st, 3);
                }
            }
        }
        dev.movingcastle.thaumichorizons.vat.VatStructure.form(helper.getLevel(), o);
        BlockPos c = o.offset(1, 3, 1);
        helper.getLevel().setBlock(c.above(), dev.movingcastle.thaumichorizons.registry.THInfusion.VAT_MATRIX.get().defaultBlockState(), 3);
        return c;
    }

    private static dev.movingcastle.thaumichorizons.vat.VatBlockEntity chainBe(GameTestHelper helper, BlockPos c) {
        return (dev.movingcastle.thaumichorizons.vat.VatBlockEntity) helper.getLevel().getBlockEntity(c);
    }

    private static void chainTick(GameTestHelper helper, BlockPos c, int n) {
        for (int i = 0; i < n; i++) {
            dev.movingcastle.thaumichorizons.vat.VatBlockEntity.serverTick(helper.getLevel(), c, helper.getLevel().getBlockState(c), chainBe(helper, c));
        }
    }

    private static void chainLayout(GameTestHelper helper, BlockPos c, List<ItemStack> items) {
        for (int[] sp : SPOTS) {
            helper.getLevel().setBlock(c.offset(sp[0], -3, sp[1]), Blocks.AIR.defaultBlockState(), 3);
        }
        for (int i = 0; i < items.size(); i++) {
            BlockPos p = c.offset(SPOTS[i][0], -3, SPOTS[i][1]);
            helper.getLevel().setBlock(p, com.leclowndu93150.thaumaturge.registry.TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
            ((com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal) helper.getLevel().getBlockEntity(p)).setItem(items.get(i));
        }
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 300)
    public static void bydlo_chain_converts_through_the_vat_and_keeps_data(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        boolean events = dev.movingcastle.thaumichorizons.vat.VatRitual.eventsEnabled;
        dev.movingcastle.thaumichorizons.vat.VatRitual.eventsEnabled = false;
        try {
            BlockPos c = chainVat(helper);
            var be = chainBe(helper, c);
            ServerPlayer p = TestSupport.player(helper, "species");
            TestSupport.grantResearch(p);
            for (String name : CHAIN) {
                var holder = level.getRecipeManager().byKey(ThaumicConcilium.id("creature_infusion/" + name)).orElse(null);
                if (holder == null || !(holder.value() instanceof dev.movingcastle.thaumichorizons.vat.CreatureInfusionRecipe r)
                        || r.species().isEmpty()) {
                    problems.add(name + ": no species recipe");
                    continue;
                }
                LivingEntity e = (LivingEntity) BuiltInRegistries.ENTITY_TYPE.get(r.species().get().input()).create(level);
                if (!dev.movingcastle.thaumichorizons.vat.VatBlockEntity.validTarget(e)) {
                    problems.add(name + ": the vat refuses the input " + r.species().get().input());
                }
                e.setHealth(3.0F);
                e.setCustomName(net.minecraft.network.chat.Component.literal("Betty"));
                com.leclowndu93150.thaumaturge.api.entity.trait.MobTraits.add(e, dev.movingcastle.thaumichorizons.vat.trait.InfusionTraits.QUICKSILVER_LIMBS);
                CompoundTag tag = new CompoundTag();
                e.save(tag);
                be.setOccupant(tag);
                List<ItemStack> items = new ArrayList<>();
                for (var comp : r.components()) {
                    items.add(comp.getItems()[0].copy());
                }
                chainLayout(helper, c, items);
                if (!be.startInfusion(level, p)) {
                    problems.add(name + ": the infusion did not start");
                    continue;
                }
                be.ritual().instability = 0;
                chainTick(helper, c, 1);
                r.aspectMap().forEach((a, n) -> be.accept(a, n, false));
                int ticks = 1;
                while (be.mode() == dev.movingcastle.thaumichorizons.vat.VatBlockEntity.MODE_INFUSION && ticks < 900) {
                    chainTick(helper, c, 1);
                    ticks++;
                }
                LivingEntity occ = be.occupant(level);
                if (be.mode() != dev.movingcastle.thaumichorizons.vat.VatBlockEntity.MODE_CURATIVE || occ == null) {
                    problems.add(name + ": did not finish");
                    continue;
                }
                String out = BuiltInRegistries.ENTITY_TYPE.getKey(occ.getType()).toString();
                if (!out.equals(r.species().get().output().toString())) {
                    problems.add(name + ": the occupant is a " + out);
                    continue;
                }
                if (occ.getCustomName() == null || !occ.getCustomName().getString().equals("Betty")) {
                    problems.add(name + ": the name was lost");
                }
                if (!com.leclowndu93150.thaumaturge.api.entity.trait.MobTraits.has(occ, dev.movingcastle.thaumichorizons.vat.trait.InfusionTraits.key("quicksilver_limbs"))) {
                    problems.add(name + ": the earlier trait was lost");
                }
                if (!dev.movingcastle.thaumichorizons.vat.InfusionData.of(occ).costKeys().equals(r.aspectMap())) {
                    problems.add(name + ": costs " + dev.movingcastle.thaumichorizons.vat.InfusionData.of(occ).costKeys());
                }
                if (Math.abs(occ.getHealth() - 3.0F) > 0.01F) {
                    problems.add(name + ": health " + occ.getHealth());
                }
                if (name.equals("buff_golem")) {
                    if (occ.getMaxHealth() != 90.0F) {
                        problems.add("the Bydlo made in the vat has max health " + occ.getMaxHealth());
                    }
                    if (dev.movingcastle.thaumichorizons.vat.VatBlockEntity.validTarget(occ)) {
                        problems.add("the vat accepts a Golem Bydlo as a target");
                    }
                } else if (!dev.movingcastle.thaumichorizons.vat.VatBlockEntity.validTarget(occ)) {
                    problems.add("the vat refuses a Mad Thaumaturge");
                }
            }
        } finally {
            dev.movingcastle.thaumichorizons.vat.VatRitual.eventsEnabled = events;
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void bydlo_vat_refusal_and_chain_inputs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        GolemBydlo g = spawn(level, TCEntities.GOLEM_BYDLO.get(), pos);
        if (dev.movingcastle.thaumichorizons.vat.VatBlockEntity.validTarget(g)) {
            problems.add("validTarget accepts the Bydlo");
        }
        g.discard();
        for (EntityType<? extends LivingEntity> type : List.of(TCEntities.THAUMATURGE.get(), TCEntities.MAD_THAUMATURGE.get())) {
            LivingEntity e = type.create(level);
            if (!dev.movingcastle.thaumichorizons.vat.VatBlockEntity.validTarget(e)) {
                problems.add("validTarget refuses " + type);
            }
        }
        TestSupport.done(helper, problems);
    }
}

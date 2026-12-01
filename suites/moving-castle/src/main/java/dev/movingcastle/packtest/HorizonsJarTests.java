package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.event.SpellCastEvent;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumichorizons.focus.Containment;
import dev.movingcastle.thaumichorizons.focus.ContainmentGate;
import dev.movingcastle.thaumichorizons.jar.Jars;
import dev.movingcastle.thaumichorizons.jar.SoulJarBlockEntity;
import dev.movingcastle.thaumichorizons.registry.THBlocks;
import dev.movingcastle.thaumichorizons.registry.THDataComponents;
import dev.movingcastle.thaumichorizons.registry.THItems;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Thaumic Horizons H1 cycle 5: the critter jar (soul_jar) and the Containment focus. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsJarTests {
    private static final String BATCH = "horizons_h1_jar";

    private HorizonsJarTests() {
    }

    private static ServerPlayer keeper(GameTestHelper helper, boolean withJar) {
        ServerPlayer player = TestSupport.player(helper, "hz5");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 0.3));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        if (withJar) {
            player.getInventory().add(new ItemStack(TTItems.JAR_NORMAL.get(), 2));
        }
        return player;
    }

    private static int count(ServerPlayer player, net.minecraft.world.item.Item item) {
        int n = 0;
        for (ItemStack s : player.getInventory().items) {
            if (s.is(item)) {
                n += s.getCount();
            }
        }
        return n;
    }

    private static ItemStack jarOf(ServerPlayer player) {
        for (ItemStack s : player.getInventory().items) {
            if (s.is(THItems.SOUL_JAR.get())) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    /** Capture produces a jar with the creature's data, takes one empty jar, removes the creature; a Containment beam does it in about 10 seconds. */
    @GameTest(template = "empty", batch = BATCH)
    public static void capture_makes_a_jar_with_the_creature(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = keeper(helper, true);
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 1.5F, 1.0F, 1.7F);
        cow.setCustomName(net.minecraft.network.chat.Component.literal("Daisy"));
        cow.setHealth(10.0F);
        long now = 10_000L;
        int pulses = 0;
        Containment.Result result = Containment.Result.PROGRESS;
        while (result == Containment.Result.PROGRESS && pulses < 200) {
            result = Containment.pulse(player, cow, 0, 0, now);
            now += 5;
            pulses++;
        }
        int ticks = pulses * 5;
        if (result != Containment.Result.CAPTURED) {
            problems.add("the cow was not captured (last result " + result + ")");
        } else if (ticks < 150 || ticks > 260) {
            problems.add("a full-health cow took " + ticks + " ticks, the original needs about 200 at potency 0");
        }
        ItemStack jar = jarOf(player);
        if (jar.isEmpty()) {
            problems.add("no soul jar in the inventory");
        } else {
            CustomData data = jar.get(THDataComponents.CRITTER.get());
            CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
            if (!"minecraft:cow".equals(tag.getString("id"))) {
                problems.add("jar id is '" + tag.getString("id") + "'");
            }
            if (!"Daisy".equals(tag.getString("th_name"))) {
                problems.add("jar th_name is '" + tag.getString("th_name") + "'");
            }
            if (tag.contains("th_soul") && tag.getBoolean("th_soul")) {
                problems.add("a creature jar is marked as a soul");
            }
            if (tag.contains("UUID") || tag.contains("Passengers")) {
                problems.add("the jar kept the UUID or passengers");
            }
            if (!jar.getHoverName().getString().contains("Daisy")) {
                problems.add("jar name is '" + jar.getHoverName().getString() + "'");
            }
        }
        if (count(player, TTItems.JAR_NORMAL.get()) != 1) {
            problems.add("expected one empty jar left, found " + count(player, TTItems.JAR_NORMAL.get()));
        }
        if (cow.isAlive() || !cow.isRemoved()) {
            problems.add("the cow is still in the world");
        }
        if (Containment.progress(player) != 0.0) {
            problems.add("progress was not cleared after the capture");
        }
        TestSupport.done(helper, problems);
    }

    /** Hurt creatures go sooner; progress bleeds away while the beam is off; potency speeds the capture. */
    @GameTest(template = "empty", batch = BATCH)
    public static void progress_rules_follow_the_original(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = keeper(helper, true);
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 1.5F, 1.0F, 1.7F);
        // first hit: 2 + potency / 2; the beam staying on the cow adds net +1 each tick at potency 0
        Containment.pulse(player, cow, 0, 0, 1000);
        double first = Containment.progress(player);
        Containment.pulse(player, cow, 0, 0, 1005);
        double second = Containment.progress(player);
        if (first != 2.0 || second != 7.0) {
            problems.add("progress after the first two pulses is " + first + " then " + second + ", expected 2 then 7");
        }
        // beam away for 25 ticks: the decay (1 a tick) takes the 7 to nothing, so the next hit counts as a first hit again (2)
        Containment.pulse(player, cow, 0, 0, 1030);
        double afterGap = Containment.progress(player);
        if (afterGap != 2.0) {
            problems.add("progress after a 25 tick gap is " + afterGap + ", expected a fresh 2");
        }
        // a short gap off target (8 ticks, over the pulse spacing but under 12) still counts as holding: 2 + 8 = 10
        Containment.pulse(player, cow, 0, 0, 1038);
        if (Containment.progress(player) != 10.0) {
            problems.add("progress after an 8 tick pulse gap is " + Containment.progress(player) + ", expected 10");
        }
        Containment.forget(player);
        // potency 3: net +2 per tick, first hit 2 + 1
        Containment.pulse(player, cow, 3, 0, 2000);
        Containment.pulse(player, cow, 3, 0, 2005);
        if (Containment.progress(player) != 3.0 + 10.0) {
            problems.add("potency 3 progress is " + Containment.progress(player) + ", expected 13");
        }
        Containment.forget(player);
        // a nearly dead cow goes at once: 1 hp needs more than 20
        cow.setHealth(1.0F);
        long now = 3000;
        Containment.Result result = Containment.Result.PROGRESS;
        int pulses = 0;
        while (result == Containment.Result.PROGRESS && pulses < 40) {
            result = Containment.pulse(player, cow, 0, 0, now);
            now += 5;
            pulses++;
        }
        if (result != Containment.Result.CAPTURED || pulses * 5 > 40) {
            problems.add("a 1 hp cow took " + pulses * 5 + " ticks (" + result + ")");
        }
        TestSupport.done(helper, problems);
    }

    /** Refusals: players, golems, bosses; no jar; no room. A refused pulse changes nothing. */
    @GameTest(template = "empty", batch = BATCH)
    public static void containment_refuses_what_it_cannot_take(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = keeper(helper, true);
        ServerPlayer other = TestSupport.player(helper, "hz5b");
        Entity golem = TTEntities.THAUMATURGE_GOLEM.get().create(helper.getLevel());
        Entity wither = EntityType.WITHER.create(helper.getLevel());
        Entity dragon = EntityType.ENDER_DRAGON.create(helper.getLevel());
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 1.5F, 1.0F, 1.7F);
        for (Map.Entry<String, Entity> e : Map.of("player", other, "golem", golem, "wither", wither, "ender dragon", dragon).entrySet()) {
            if (Containment.valid(e.getValue())) {
                problems.add(e.getKey() + " is a valid containment target");
            }
        }
        if (!Containment.valid(cow)) {
            problems.add("a cow is not valid");
        }
        if (Containment.pulse(player, (net.minecraft.world.entity.LivingEntity) wither, 0, 0, 100) != Containment.Result.REFUSED || Containment.progress(player) != 0.0) {
            problems.add("a boss pulse was not a plain refusal");
        }
        // no empty jar
        player.getInventory().clearContent();
        if (Containment.pulse(player, cow, 0, 0, 200) != Containment.Result.NO_JAR || !cow.isAlive()) {
            problems.add("no jar: the pulse was not refused");
        }
        // a jar with essentia in it is not empty
        ItemStack full = new ItemStack(TTItems.JAR_NORMAL.get());
        full.set(com.leclowndu93150.thaumaturge.registry.TTDataComponents.ESSENTIA_CONTENTS.get(),
                new com.leclowndu93150.thaumaturge.api.essentia.EssentiaList(com.leclowndu93150.thaumaturge.api.aspect.AspectList.of(new com.leclowndu93150.thaumaturge.api.aspect.AspectInstance(
                        com.leclowndu93150.thaumaturge.api.aspect.Aspects.resolve(helper.getLevel(), com.leclowndu93150.thaumaturge.api.aspect.TTAspects.AER), 5))));
        if (Jars.isEmptyJar(full)) {
            problems.add("a jar holding essentia counts as empty");
        }
        // no room: a full inventory of other stacks and two jars in one stack still has the jar's own slot free after taking... one jar in a stack of 2 does not
        player.getInventory().clearContent();
        player.getInventory().items.set(0, new ItemStack(TTItems.JAR_NORMAL.get(), 2));
        for (int i = 1; i < player.getInventory().items.size(); i++) {
            player.getInventory().items.set(i, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
        }
        if (Jars.canJar(player)) {
            problems.add("two jars in a full inventory: the filled jar has nowhere to go");
        }
        player.getInventory().items.get(0).setCount(1);
        if (!Jars.canJar(player)) {
            problems.add("a single jar frees its own slot for the filled one");
        }
        TestSupport.done(helper, problems);
    }

    /** The gate cancels a Containment cast before vis is paid when there is no empty jar. */
    @GameTest(template = "empty", batch = BATCH)
    public static void the_cast_needs_an_empty_jar(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = keeper(helper, false);
        SpellNode containment = new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumichorizons", "containment")),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(), List.of());
        SpellNode beam = new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumaturge", "beam")),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(Map.of("range", 12)), List.of(containment));
        Spell spell = new Spell(CastStyle.CHANNELED, new SpellNode(Spell.ORIGIN, Optional.empty(), Map.of(), List.of(beam)));
        if (!ContainmentGate.contains(spell.root())) {
            problems.add("the gate does not see the part inside the beam");
        }
        ItemStack focus = new ItemStack(TTItems.FOCUS_1.get());
        SpellCastEvent.Pre refused = new SpellCastEvent.Pre(player, focus, spell, 1.0F, 1.0F);
        NeoForge.EVENT_BUS.post(refused);
        if (!refused.isCanceled()) {
            problems.add("a cast without a jar was not cancelled");
        }
        player.getInventory().add(new ItemStack(TTItems.JAR_NORMAL.get()));
        SpellCastEvent.Pre allowed = new SpellCastEvent.Pre(player, focus, spell, 1.0F, 1.0F);
        NeoForge.EVENT_BUS.post(allowed);
        if (allowed.isCanceled()) {
            problems.add("a cast with a jar was cancelled");
        }
        if (BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "soul_jar")).isEmpty()) {
            problems.add("the item id soul_jar is not registered");
        }
        TestSupport.done(helper, problems);
    }

    private static ItemStack jarWith(Mob creature) {
        return Jars.jarStack(Jars.write(creature));
    }

    /** Release restores the creature with its health, name and extra data (infusion traits live there), a fresh UUID, and destroys the jar. */
    @GameTest(template = "empty", batch = BATCH)
    public static void release_restores_the_creature_and_destroys_the_jar(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = keeper(helper, false);
        ServerLevel level = helper.getLevel();
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, 1.5F, 1.0F, 1.7F);
        cow.setCustomName(net.minecraft.network.chat.Component.literal("Daisy"));
        cow.setHealth(4.0F);
        cow.getPersistentData().putInt("th_trait", 7);   // stands in for a creature-infusion trait carried in the entity data
        UUID original = cow.getUUID();
        ItemStack jar = jarWith(cow);
        cow.discard();
        BlockPos rel = new BlockPos(1, 1, 1);
        BlockPos pos = helper.absolutePos(rel);
        level.setBlock(pos, THBlocks.SOUL_JAR.get().defaultBlockState(), 3);
        SoulJarBlockEntity be = (SoulJarBlockEntity) level.getBlockEntity(pos);
        be.applyComponentsFromItemStack(jar);
        if (be.creature() == null || !"minecraft:cow".equals(be.creature().getString("id"))) {
            problems.add("the jar block did not take the component from the item");
        }
        // the block entity writes and reads back the same data (a round trip through its saved tag)
        CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
        BlockEntityRoundTrip.check(level, pos, saved, problems);
        boolean released = ((dev.movingcastle.thaumichorizons.jar.SoulJarBlock) THBlocks.SOUL_JAR.get())
                .onCasterRightClick(level, ItemStack.EMPTY, player, pos, net.minecraft.core.Direction.UP, InteractionHand.MAIN_HAND);
        if (!released) {
            problems.add("the wand click did not release");
        }
        if (!level.getBlockState(pos).isAir()) {
            problems.add("the jar block is still there");
        }
        List<Cow> cows = level.getEntitiesOfClass(Cow.class, new net.minecraft.world.phys.AABB(pos).inflate(2.0));
        if (cows.size() != 1) {
            problems.add("expected one released cow, found " + cows.size());
        } else {
            Cow back = cows.get(0);
            if (back.getHealth() != 4.0F) {
                problems.add("released health " + back.getHealth());
            }
            if (back.getCustomName() == null || !"Daisy".equals(back.getCustomName().getString())) {
                problems.add("released name " + back.getCustomName());
            }
            if (back.getPersistentData().getInt("th_trait") != 7) {
                problems.add("the carried trait data was lost");
            }
            if (back.getUUID().equals(original)) {
                problems.add("the released cow reuses the old UUID");
            }
            if (back.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5) > 1.0) {
                problems.add("the cow is not at the jar");
            }
        }
        if (!level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(3.0)).isEmpty()) {
            problems.add("the release dropped an item (the jar is destroyed)");
        }
        TestSupport.done(helper, problems);
    }

    /** An unowned wolf is tamed to the releaser (original); a soul jar does nothing on a wand click. */
    @GameTest(template = "empty", batch = BATCH)
    public static void release_tames_a_wolf_and_soul_jars_stay_shut(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = keeper(helper, false);
        ServerLevel level = helper.getLevel();
        Wolf wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, 1.5F, 1.0F, 1.7F);
        ItemStack jar = jarWith(wolf);
        wolf.discard();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos, THBlocks.SOUL_JAR.get().defaultBlockState(), 3);
        ((SoulJarBlockEntity) level.getBlockEntity(pos)).applyComponentsFromItemStack(jar);
        Jars.release(level, pos, player);
        List<Wolf> wolves = level.getEntitiesOfClass(Wolf.class, new net.minecraft.world.phys.AABB(pos).inflate(2.0));
        if (wolves.size() != 1 || !player.getUUID().equals(wolves.get(0).getOwnerUUID())) {
            problems.add("the released wolf is not tamed to the player (" + wolves.size() + " wolves)");
        }
        // a soul jar (H2) has no creature to release
        CompoundTag soul = new CompoundTag();
        soul.putBoolean("th_soul", true);
        level.setBlock(pos, THBlocks.SOUL_JAR.get().defaultBlockState(), 3);
        ((SoulJarBlockEntity) level.getBlockEntity(pos)).applyComponentsFromItemStack(Jars.jarStack(soul));
        if (Jars.release(level, pos, player) || level.getBlockState(pos).isAir()) {
            problems.add("a soul jar was released or removed by the wand");
        }
        if (!Jars.jarStack(soul).getHoverName().getString().contains("Soul")) {
            problems.add("a soul jar is not named a soul: " + Jars.jarStack(soul).getHoverName().getString());
        }
        TestSupport.done(helper, problems);
    }

    /** Breaking the filled jar drops the filled jar with the same data; the item component round-trips through its codec. */
    @GameTest(template = "empty", batch = BATCH)
    public static void breaking_a_jar_keeps_its_creature(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Mob sheep = helper.spawnWithNoFreeWill(EntityType.SHEEP, 1.5F, 1.0F, 1.7F);
        sheep.getPersistentData().putString("th_trait", "wool");
        ItemStack jar = jarWith(sheep);
        sheep.discard();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos, THBlocks.SOUL_JAR.get().defaultBlockState(), 3);
        SoulJarBlockEntity be = (SoulJarBlockEntity) level.getBlockEntity(pos);
        be.applyComponentsFromItemStack(jar);
        BlockState state = level.getBlockState(pos);
        List<ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(state, level, pos, be);
        if (drops.size() != 1 || !drops.get(0).is(THItems.SOUL_JAR.get())) {
            problems.add("drops are " + drops);
        } else {
            CustomData a = jar.get(THDataComponents.CRITTER.get());
            CustomData b = drops.get(0).get(THDataComponents.CRITTER.get());
            if (b == null || !a.copyTag().equals(b.copyTag())) {
                problems.add("the dropped jar's data differs from the placed jar's");
            }
        }
        // the pick-block stack carries the creature too
        ItemStack clone = THBlocks.SOUL_JAR.get().getCloneItemStack(level, pos, state);
        if (clone.get(THDataComponents.CRITTER.get()) == null) {
            problems.add("pick block gives an empty jar");
        }
        // the item data survives a NBT round trip (a saved inventory)
        var tag = jar.save(level.registryAccess());
        ItemStack loaded = ItemStack.parseOptional(level.registryAccess(), (CompoundTag) tag);
        if (loaded.get(THDataComponents.CRITTER.get()) == null || !loaded.get(THDataComponents.CRITTER.get()).copyTag().equals(jar.get(THDataComponents.CRITTER.get()).copyTag())) {
            problems.add("the jar item lost its data through save and load");
        }
        TestSupport.done(helper, problems);
    }

    /** Reads a saved block entity tag back onto the same position and compares the creature. */
    private static final class BlockEntityRoundTrip {
        static void check(ServerLevel level, BlockPos pos, CompoundTag saved, List<String> problems) {
            SoulJarBlockEntity be = (SoulJarBlockEntity) level.getBlockEntity(pos);
            CompoundTag before = be.creature();
            BlockEntityLoad.reload(level, pos, saved);
            SoulJarBlockEntity again = (SoulJarBlockEntity) level.getBlockEntity(pos);
            if (again == null || again.creature() == null || !again.creature().equals(before)) {
                problems.add("the jar block entity lost its creature through save and load");
            }
        }
    }

    private static final class BlockEntityLoad {
        static void reload(ServerLevel level, BlockPos pos, CompoundTag saved) {
            var fresh = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
            if (fresh != null) {
                level.setBlockEntity(fresh);
            }
        }
    }
}

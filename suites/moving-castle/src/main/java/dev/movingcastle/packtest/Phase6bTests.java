package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.infusion.InfusionCraftedEvent;
import com.leclowndu93150.thaumaturge.content.crucible.BlockEntityCrucible;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import com.mojang.authlib.GameProfile;
import dev.movingcastle.thaumicconcilium.block.DestabilizedCrystalBlockEntity;
import dev.movingcastle.thaumicconcilium.block.QuicksilverReactorBlockEntity;
import dev.movingcastle.thaumicconcilium.item.Xylography;
import dev.movingcastle.thaumicconcilium.item.XylographyRecipe;
import dev.movingcastle.thaumicconcilium.mixin.CrucibleAccessor;
import dev.movingcastle.thaumicconcilium.polishment.Polishment;
import dev.movingcastle.thaumicconcilium.registry.TCBlocks;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.spell.FocusPresets;
import dev.movingcastle.thaumicconcilium.spell.effect.VisConductorEffect;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 6b: the polishment lookup and gate (Thaumaturge's {@code InfusionCraftedEvent}), the Quicksilver Reactor's merge,
 * xylography and the Lithographer's build, through the mod's own code.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase6bTests {
    private static final ResourceLocation AVERSIO = ResourceLocation.fromNamespaceAndPath("thaumaturge", "aversio");
    private static int players;

    private Phase6bTests() {
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes(("p6b-" + players).getBytes()), "p6b_" + players++));
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        return player;
    }

    private static ItemStack item(String id) {
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", id)));
    }

    /** All twelve entries load; each result finds its own entry (a focus is told from another by its spell), nothing else matches. */
    @GameTest(template = "empty")
    public static void polishment_lookup(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Object[][] expected = {
                {FocusPresets.COOLING.stack(), "thaumaturge:aversio", 64}, {item("dump_jackboots"), "thaumaturge:motus", 128},
                {FocusPresets.WRATH_ATTRACTION.stack(), "thaumaturge:cognitio", 128},
                {FocusPresets.TAINT_ANIMATION.stack(), "thaumadditions:infernum", 256},
                {FocusPresets.REFLECTION.stack(), "thaumaturge:vinculum", 256}, {item("tight_belt"), "thaumaturge:volatus", 128},
                {item("burdening_amulet"), "thaumaturge:sensus", 64}, {FocusPresets.WARP_EXTRACTION.stack(), "thaumaturge:victus", 512},
                {item("ring_of_blustering_light"), "thaumaturge:tenebrae", 512}, {FocusPresets.SPOTLIGHT.stack(), "thaumaturge:perditio", 1024},
                {FocusPresets.SCRIBING.stack(), "thaumaturge:fabrico", 128},
                {FocusPresets.ETHEREAL_MANIPULATOR.stack(), "forbiddenmagic:desidia", 128}};
        Set<Polishment> seen = new HashSet<>();
        for (Object[] row : expected) {
            ItemStack stack = (ItemStack) row[0];
            Polishment p = Polishment.find(level.registryAccess(), stack);
            if (p == null) {
                problems.add(stack + " finds no polishment entry");
            } else {
                seen.add(p);
                if (!p.aspect().toString().equals(row[1]) || p.amount() != (Integer) row[2]) {
                    problems.add(stack + " wants " + p.amount() + " " + p.aspect() + ", expected " + row[2] + " " + row[1]);
                }
            }
        }
        if (seen.size() != 12) {
            problems.add(seen.size() + " distinct entries matched, expected 12 (a focus matched another's entry)");
        }
        for (ItemStack none : new ItemStack[]{new ItemStack(TTItems.FOCUS_1.get()), FocusPresets.SIGNAL.stack(), FocusPresets.VIS_CONDUCTOR.stack(),
                new ItemStack(Items.DIAMOND), ItemStack.EMPTY}) {
            if (Polishment.find(level.registryAccess(), none) != null) {
                problems.add(none + " matched a polishment entry");
            }
        }
        done(helper, problems);
    }

    /** The gate: an unpolished result is lost, so is one with no crafter; an unrelated result is kept; a full draw keeps it and spends the crystal. */
    @GameTest(template = "empty")
    public static void polishment_gate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper);
        BlockPos matrix = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos crystalPos = helper.absolutePos(new BlockPos(0, 1, 0));

        if (!craft(level, matrix, player, FocusPresets.COOLING.stack()).isEmpty()) {
            problems.add("a polished result with no draw was kept");
        }
        if (!craft(level, matrix, null, FocusPresets.COOLING.stack()).isEmpty()) {
            problems.add("a polished result with no crafter was kept");
        }
        if (!craft(level, matrix, player, new ItemStack(Items.DIAMOND)).is(Items.DIAMOND)) {
            problems.add("an ordinary result was touched");
        }
        level.setBlock(crystalPos, TCBlocks.DESTABILIZED_CRYSTAL.get().defaultBlockState(), 3);
        DestabilizedCrystalBlockEntity crystal = (DestabilizedCrystalBlockEntity) level.getBlockEntity(crystalPos);
        crystal.charge(AVERSIO, 100);
        VisConductorEffect.bind(player.getUUID(), crystalPos, AVERSIO, 100, 0, 0);
        crystal.setCapacity(60); // drawn 40 of the 64 needed
        if (!craft(level, matrix, player, FocusPresets.COOLING.stack()).isEmpty()) {
            problems.add("a draw of 40 satisfied an entry of 64");
        }
        if (!level.getBlockState(crystalPos).is(TCBlocks.DESTABILIZED_CRYSTAL.get())) {
            problems.add("a failed gate spent the crystal");
        }
        crystal.setCapacity(30); // drawn 70
        if (!craft(level, matrix, player, FocusPresets.REFLECTION.stack()).isEmpty()) {
            problems.add("a draw of aversio satisfied the vinculum entry");
        }
        ItemStack kept = craft(level, matrix, player, FocusPresets.COOLING.stack());
        if (kept.isEmpty()) {
            problems.add("a draw of 70 aversio was refused for the 64 aversio entry");
        }
        if (!level.getBlockState(crystalPos).isAir()) {
            problems.add("the crystal was not spent");
        }
        if (VisConductorEffect.drawOf(level, player.getUUID()) != null) {
            problems.add("the draw was not cleared");
        }
        done(helper, problems);
    }

    private static ItemStack craft(ServerLevel level, BlockPos matrix, ServerPlayer player, ItemStack result) {
        InfusionCraftedEvent event = new InfusionCraftedEvent(level, matrix, player, new ItemStack(TTItems.FOCUS_1.get()), result);
        NeoForge.EVENT_BUS.post(event);
        return event.getResult();
    }

    /** The reactor turns one each of a crucible's last two aspects into their compound, spends 1 permutatio, then waits out its cooldown. */
    @GameTest(template = "big")
    public static void quicksilver_reactor_merge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var registry = level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY);
        Holder<IAspect> combo = null;
        for (Holder.Reference<IAspect> h : registry.holders().toList()) {
            if (h.value().components().size() == 2) {
                combo = h;
                break;
            }
        }
        if (combo == null) {
            helper.fail("no compound aspect with two components in the registry");
            return;
        }
        Holder<IAspect> a = combo.value().components().get(0);
        Holder<IAspect> b = combo.value().components().get(1);
        Holder<IAspect> comboHolder = combo;
        Holder<IAspect> filler = registry.holders().filter(h -> !h.equals(a) && !h.equals(b) && !h.equals(comboHolder))
                .findFirst().<Holder<IAspect>>map(h -> h).orElseThrow();
        BlockPos reactorPos = helper.absolutePos(new BlockPos(7, 1, 7));
        BlockPos cruciblePos = helper.absolutePos(new BlockPos(3, 1, 7));
        level.setBlock(cruciblePos, TTBlocks.CRUCIBLE.get().defaultBlockState(), 3);
        level.setBlock(reactorPos, TCBlocks.QUICKSILVER_REACTOR.get().defaultBlockState(), 3);
        BlockEntityCrucible crucible = (BlockEntityCrucible) level.getBlockEntity(cruciblePos);
        QuicksilverReactorBlockEntity reactor = (QuicksilverReactorBlockEntity) level.getBlockEntity(reactorPos);
        CrucibleAccessor access = (CrucibleAccessor) crucible;
        access.thaumicconcilium$setAspects(AspectList.of(new AspectInstance(filler, 3), new AspectInstance(a, 2), new AspectInstance(b, 2)));
        reactor.setPermutatio(5);
        QuicksilverReactorBlockEntity.serverTick(level, reactorPos, level.getBlockState(reactorPos), reactor);
        AspectList now = access.thaumicconcilium$getAspects();
        if (now.amountOf(comboHolder) != 1 || now.amountOf(a) != 1 || now.amountOf(b) != 1 || now.amountOf(filler) != 3) {
            problems.add("after one merge: compound " + now.amountOf(comboHolder) + " (want 1), " + now.amountOf(a) + " and " + now.amountOf(b)
                    + " of its parts (want 1 each), filler " + now.amountOf(filler) + " (want 3)");
        }
        if (reactor.permutatio() != 4) {
            problems.add("permutatio " + reactor.permutatio() + ", expected 4");
        }
        QuicksilverReactorBlockEntity.serverTick(level, reactorPos, level.getBlockState(reactorPos), reactor);
        if (reactor.permutatio() != 4) {
            problems.add("a second merge ran inside the 20 tick cooldown");
        }
        done(helper, problems);
    }

    /** A wand alone in the grid is signable; anything else is not; the crafting event writes the crafter's name. */
    @GameTest(template = "empty")
    public static void xylography_signs_wand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.ROD_WOOD.get(), false);
        XylographyRecipe recipe = new XylographyRecipe(CraftingBookCategory.MISC);
        if (!recipe.matches(CraftingInput.of(1, 1, List.of(wand)), level)) {
            problems.add("a lone wand doesn't match");
        }
        if (recipe.matches(CraftingInput.of(2, 1, List.of(wand, new ItemStack(Items.STICK))), level)
                || recipe.matches(CraftingInput.of(1, 1, List.of(new ItemStack(Items.STICK))), level)) {
            problems.add("the recipe matched something other than one wand");
        }
        ItemStack out = recipe.assemble(CraftingInput.of(1, 1, List.of(wand)), level.registryAccess());
        if (out.isEmpty() || Xylography.signer(out).isPresent()) {
            problems.add("assembled result is empty or already signed before the crafting event");
        }
        // A real (not fake) player: Xylography.crafted skips FakePlayers on purpose.
        UUID id = UUID.nameUUIDFromBytes("p6b-signer".getBytes());
        ServerPlayer signer = new ServerPlayer(level.getServer(), level, new GameProfile(id, "signer_p6b"), ClientInformation.createDefault());
        Xylography.crafted(new PlayerEvent.ItemCraftedEvent(signer, out, new SimpleContainer(1)));
        var sig = Xylography.signer(out);
        if (sig.isEmpty() || !sig.get().id().equals(id) || !sig.get().name().equals("signer_p6b")) {
            problems.add("the crafting event did not sign the wand with the crafter: " + sig);
        }
        done(helper, problems);
    }

    /** A wand struck on the construct builds the Lithographer from the 3x3 pattern, on the axis the gold lies along. */
    @GameTest(template = "big")
    public static void lithographer_build(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper);
        com.leclowndu93150.thaumaturge.content.research.ResearchGrants.grantAll(player);
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.STAFF_SILVERWOOD.get(), false);
        WandVisHelper.fill(wand);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        BlockPos bed = helper.absolutePos(new BlockPos(7, 1, 7));
        BlockPos thaumium = bed.above();
        BlockPos construct = thaumium.above();
        level.setBlock(bed, Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART, BedPart.HEAD), 3);
        level.setBlock(thaumium, TTBlocks.METAL_THAUMIUM_BLOCK.get().defaultBlockState(), 3);
        level.setBlock(construct, TTBlocks.ALCHEMICAL_CONSTRUCT.get().defaultBlockState(), 3);
        for (int dx : new int[]{-1, 1}) {
            level.setBlock(thaumium.east(dx), Blocks.GOLD_BLOCK.defaultBlockState(), 3);
            level.setBlock(bed.east(dx), Blocks.GOLD_BLOCK.defaultBlockState(), 3);
        }
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, construct,
                new BlockHitResult(construct.getCenter(), Direction.UP, construct, false)));
        if (!level.getBlockState(thaumium).is(TCBlocks.LITHOGRAPHER.get())) {
            problems.add("the thaumium block did not become a Lithographer (" + level.getBlockState(thaumium).getBlock() + "); wand vis "
                    + WandVisHelper.getVis(wand, com.leclowndu93150.thaumaturge.api.aspect.TTAspects.IGNIS));
        } else if (level.getBlockState(thaumium).getValue(dev.movingcastle.thaumicconcilium.block.LithographerBlock.AXIS) != Direction.Axis.X) {
            problems.add("the Lithographer is not on the X axis");
        }
        if (!level.getBlockState(construct).isAir() || level.getBlockState(thaumium.east()).is(Blocks.GOLD_BLOCK)) {
            problems.add("the construct or the gold blocks were not consumed");
        }
        if (!level.getBlockState(bed).is(Blocks.RED_BED)) {
            problems.add("the bed was consumed");
        }
        done(helper, problems);
    }

    private static void done(GameTestHelper helper, List<String> problems) {
        problems.forEach(p -> org.slf4j.LoggerFactory.getLogger("packtest").error("Pack test: {}", p));
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(String.join("; ", problems));
        }
    }
}

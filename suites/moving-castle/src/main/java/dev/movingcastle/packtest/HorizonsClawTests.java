package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import com.mojang.authlib.GameProfile;
import dev.movingcastle.gadomancy.api.ClawTarget;
import dev.movingcastle.gadomancy.api.ClawTargets;
import dev.movingcastle.gadomancy.claw.ClawInstability;
import dev.movingcastle.gadomancy.claw.InfusionClawEntity;
import dev.movingcastle.gadomancy.claw.MatrixClawTarget;
import dev.movingcastle.gadomancy.registry.GBlocks;
import dev.movingcastle.thaumichorizons.compat.gadomancy.VatClawTarget;
import dev.movingcastle.thaumichorizons.registry.THInfusion;
import dev.movingcastle.thaumichorizons.vat.VatBlockEntity;
import dev.movingcastle.thaumichorizons.vat.VatRitual;
import dev.movingcastle.thaumichorizons.vat.VatStructure;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Horizons vat as an Infusion Claw target (brief h-claw-vat): the claw above the vat's matrix starts the creature infusion with its
 * owner's research and as its starter; an idle vat gives nothing; the target is registered; and Gadomancy is only reachable through
 * {@code compat/gadomancy} (a static scan of the loaded jar).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsClawTests {
    private static final String BATCH = "horizons_claw";
    private static final String GADOMANCY = "dev/movingcastle/gadomancy/";
    private static final String COMPAT = "dev/movingcastle/thaumichorizons/compat/gadomancy/";
    private static int owners;

    private HorizonsClawTests() {
    }

    // ------------------------------------------------------------------ helpers

    /** A formed vat at relative (5,1,5) with the matrix on its lid and a claw above the matrix; returns the controller. */
    private static BlockPos vatWithClaw(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos o = helper.absolutePos(new BlockPos(5, 1, 5));
        for (int dy = 0; dy < 4; dy++) {
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    boolean centre = dx == 1 && dz == 1;
                    if (dy == 0 || dy == 3) {
                        level.setBlock(o.offset(dx, dy, dz), (centre ? TTBlocks.ALCHEMICAL_CONSTRUCT.get() : TTBlocks.PLANK_GREATWOOD.get()).defaultBlockState(), 3);
                    } else {
                        level.setBlock(o.offset(dx, dy, dz), (centre ? Blocks.WATER : Blocks.GLASS).defaultBlockState(), 3);
                    }
                }
            }
        }
        VatStructure.form(level, o);
        BlockPos c = o.offset(1, 3, 1);
        level.setBlock(c.above(), THInfusion.VAT_MATRIX.get().defaultBlockState(), 3);
        level.setBlock(c.above(2), GBlocks.INFUSION_CLAW.get().defaultBlockState(), 3);
        return c;
    }

    private static void pedestal(ServerLevel level, BlockPos c, int dx, int dz, ItemStack item) {
        BlockPos p = c.offset(dx, -3, dz);
        level.setBlock(p, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
        if (!item.isEmpty() && level.getBlockEntity(p) instanceof BlockEntityPedestal ped) {
            ped.setItem(item);
        }
    }

    private static ItemStack thaum(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", id)));
    }

    /** Quicksilver Limbs, as the infusion tests lay it out: symmetry 1 plus the recipe's 3. */
    private static void quicksilverLayout(ServerLevel level, BlockPos c) {
        pedestal(level, c, -4, 0, net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION,
                net.minecraft.world.item.alchemy.Potions.STRONG_SWIFTNESS));
        pedestal(level, c, 4, 0, thaum("quicksilver"));
        pedestal(level, c, 0, -4, thaum("quicksilver"));
        pedestal(level, c, 0, 4, ItemStack.EMPTY);
    }

    private static void cow(ServerLevel level, VatBlockEntity vat) {
        LivingEntity e = (LivingEntity) EntityType.COW.create(level);
        e.setHealth(10.0F);
        CompoundTag t = new CompoundTag();
        e.save(t);
        vat.setOccupant(t);
    }

    private static FakePlayer owner(GameTestHelper helper) {
        int n = owners++;
        FakePlayer p = new FakePlayer(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("vat-claw-owner-" + n).getBytes()), "vat_claw_owner_" + n));
        TestSupport.grantResearch(p);
        return p;
    }

    @SuppressWarnings("unchecked")
    private static List<ServerPlayer> playerList(GameTestHelper helper) {
        try {
            java.lang.reflect.Field field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
            field.setAccessible(true);
            return (List<ServerPlayer>) field.get(helper.getLevel().getServer().getPlayerList());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ItemStack wand() {
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.ROD_WOOD.get(), false);
        WandVisHelper.fill(wand);
        return wand;
    }

    private static void runClaw(ServerLevel level, BlockPos clawPos, InfusionClawEntity claw, int ticks) {
        for (int i = 0; i < ticks; i++) {
            InfusionClawEntity.serverTick(level, clawPos, level.getBlockState(clawPos), claw);
        }
    }

    // ------------------------------------------------------------------ the claw on the vat

    @GameTest(batch = BATCH, template = "big", timeoutTicks = 200)
    public static void horizons_claw_starts_vat_infusion(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos c = vatWithClaw(helper);
        BlockPos clawPos = c.above(2);
        VatBlockEntity vat = (VatBlockEntity) level.getBlockEntity(c);
        InfusionClawEntity claw = (InfusionClawEntity) level.getBlockEntity(clawPos);
        quicksilverLayout(level, c);
        cow(level, vat);
        FakePlayer owner = owner(helper);
        playerList(helper).add(owner);
        boolean events = VatRitual.eventsEnabled;
        VatRitual.eventsEnabled = false;
        try {
            claw.setOwnerRaw(owner.getUUID(), owner.getGameProfile().getName());
            ItemStack wand = wand();
            claw.setItem(0, wand);
            claw.updateRedstone(false);
            claw.updateRedstone(true);
            if (!claw.isRunning()) {
                problems.add("a rising edge did not start the claw (a vat target that costs vis)");
            }
            runClaw(level, clawPos, claw, 289);
            if (vat.mode() != VatBlockEntity.MODE_CURATIVE) {
                problems.add("the vat started before the click");
            }
            runClaw(level, clawPos, claw, 1);
            if (vat.mode() != VatBlockEntity.MODE_INFUSION || vat.ritual() == null) {
                problems.add("the claw did not start the vat infusion (mode " + vat.mode() + ")");
            } else {
                // by hand the same layout gives symmetry 1 + recipe 3 = 4 (HorizonsInfusionTests.start_rules)
                int hand = Math.min(VatRitual.MAX_INSTABILITY, Math.max(0, VatRitual.symmetry(level, c, VatRitual.pedestals(level, c))) + vat.ritual().recipeInstability);
                int expected = hand + (int) Math.ceil(ClawInstability.of(wand) * 0.5);
                if (vat.ritual().instability != expected) {
                    problems.add("instability " + vat.ritual().instability + ", expected the hand value " + hand + " + ceil(claw " + ClawInstability.of(wand) + " * 0.5) = " + expected);
                }
                if (!owner.getUUID().equals(vat.ritual().starter)) {
                    problems.add("the ritual's starter is " + vat.ritual().starter + ", expected the claw owner " + owner.getUUID());
                }
            }
            if (claw.comparator() != 15) {
                problems.add("the comparator reads " + claw.comparator() + " while the vat infuses, expected 15");
            }
        } finally {
            VatRitual.eventsEnabled = events;
            playerList(helper).remove(owner);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "big", timeoutTicks = 200)
    public static void horizons_claw_idle_vat_gives_nothing(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos c = vatWithClaw(helper);
        BlockPos clawPos = c.above(2);
        VatBlockEntity vat = (VatBlockEntity) level.getBlockEntity(c);
        InfusionClawEntity claw = (InfusionClawEntity) level.getBlockEntity(clawPos);
        cow(level, vat);   // a valid creature, but nothing on the pedestals
        FakePlayer owner = owner(helper);
        playerList(helper).add(owner);
        try {
            claw.setOwnerRaw(owner.getUUID(), owner.getGameProfile().getName());
            claw.setItem(0, wand());
            claw.updateRedstone(false);
            claw.updateRedstone(true);
            runClaw(level, clawPos, claw, 300);
            if (vat.mode() != VatBlockEntity.MODE_CURATIVE || vat.ritual() != null) {
                problems.add("an empty vat was infused (mode " + vat.mode() + ")");
            }
            if (claw.comparator() != 0) {
                problems.add("the comparator reads " + claw.comparator() + " on an idle vat, expected 0");
            }
            if (vat.ritualInstability() != 0) {
                problems.add("instability was touched on an idle vat: " + vat.ritualInstability());
            }
        } finally {
            playerList(helper).remove(owner);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void horizons_claw_target_registered(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        BlockPos c = vatWithClaw(helper);
        ClawTarget target = ClawTargets.find(helper.getLevel(), c.above());
        if (target == null) {
            problems.add("no claw target for a vat matrix");
        } else if (target instanceof MatrixClawTarget || !(target instanceof VatClawTarget)) {
            problems.add("the target for a vat matrix is " + target.getClass().getName() + ", expected VatClawTarget");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the soft dependency

    /** Stands in for a run without Gadomancy: no Gadomancy class name outside compat/gadomancy, and one entry class into compat. */
    @GameTest(batch = BATCH, template = "big")
    public static void horizons_loads_without_gadomancy(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Path jar = ModList.get().getModFileById("thaumichorizons").getFile().getFilePath();
        List<String> gadomancyOutside = new ArrayList<>();
        List<String> compatReferrers = new ArrayList<>();
        int[] scanned = {0};
        try {
            if (Files.isDirectory(jar)) {
                List<Path> classes;
                try (Stream<Path> walk = Files.walk(jar)) {
                    classes = walk.filter(f -> f.toString().endsWith(".class")).toList();
                }
                for (Path p : classes) {
                    scan(jar.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p), gadomancyOutside, compatReferrers);
                    scanned[0]++;
                }
            } else {
                try (ZipFile zip = new ZipFile(jar.toFile())) {
                    for (java.util.Enumeration<? extends ZipEntry> en = zip.entries(); en.hasMoreElements();) {
                        ZipEntry e = en.nextElement();
                        if (!e.getName().endsWith(".class")) {
                            continue;
                        }
                        try (InputStream in = zip.getInputStream(e)) {
                            scan(e.getName(), in.readAllBytes(), gadomancyOutside, compatReferrers);
                        }
                        scanned[0]++;
                    }
                }
            }
        } catch (IOException e) {
            problems.add("could not read the Horizons jar " + jar + ": " + e);
        }
        if (scanned[0] < 100) {
            problems.add("only " + scanned[0] + " classes scanned in " + jar + " (wrong file?)");
        }
        if (!gadomancyOutside.isEmpty()) {
            problems.add("classes outside compat/gadomancy name a Gadomancy class: " + gadomancyOutside);
        }
        if (compatReferrers.size() != 1) {
            problems.add("compat/gadomancy must be referenced from exactly one class outside it, found " + compatReferrers);
        }
        TestSupport.done(helper, problems);
    }

    private static void scan(String name, byte[] bytes, List<String> gadomancyOutside, List<String> compatReferrers) {
        if (name.startsWith(COMPAT)) {
            return;
        }
        String text = new String(bytes, StandardCharsets.ISO_8859_1);   // constant-pool names are ASCII
        if (text.contains(GADOMANCY)) {
            gadomancyOutside.add(name);
        }
        if (text.contains(COMPAT)) {
            compatReferrers.add(name);
        }
    }
}

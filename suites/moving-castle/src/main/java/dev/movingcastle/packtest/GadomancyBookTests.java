package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.essentia.jar.AbstractBlockEntityJar;
import com.leclowndu93150.thaumaturge.content.research.note.ResearchNoteData;
import com.leclowndu93150.thaumaturge.content.research.note.ResearchNotes;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.gadomancy.book.KnowledgeBookEntity;
import dev.movingcastle.gadomancy.entity.HeldNoteEntity;
import dev.movingcastle.gadomancy.registry.GBlocks;
import dev.movingcastle.gadomancy.registry.GItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.world.InteractionHand;

/**
 * G3-4: the Book of Knowledge (placement and breaking, taking in a note, the work set, cognitio from a jar, completing the note, the
 * shelf count, the comparator and saving). The long steps run on real ticks with {@code forceRoll} on so the random roll does not decide.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyBookTests {
    private static final String BATCH = "gadomancy_book";
    private static final ResourceLocation ENTRY = ResourceLocation.parse("gadomancy:knowledge_book");
    private static int people;

    private GadomancyBookTests() {
    }

    private static FakePlayer person(GameTestHelper helper) {
        int n = people++;
        return new FakePlayer(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("book-p-" + n).getBytes()), "book_p_" + n));
    }

    private static BlockPos spot(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(7, 3, 7));
    }

    /** An arcane pedestal at {@code pedestal} and a placed book above it. */
    private static KnowledgeBookEntity book(ServerLevel level, BlockPos pedestal) {
        level.setBlock(pedestal, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
        level.setBlock(pedestal.above(), GBlocks.KNOWLEDGE_BOOK.get().defaultBlockState(), 3);
        return (KnowledgeBookEntity) level.getBlockEntity(pedestal.above());
    }

    private static ItemStack note(boolean complete) {
        ItemStack stack = new ItemStack(TTItems.RESEARCH_NOTE.get());
        stack.set(TTDataComponents.RESEARCH_NOTE.get(), new ResearchNoteData(ENTRY, 0, 0xFF3366, complete, 0, List.of()));
        if (complete) {
            stack.set(TTDataComponents.NOTE_COMPLETE.get(), true);
        }
        return stack;
    }

    private static boolean place(GameTestHelper helper, BlockPos clicked, Direction face) {
        FakePlayer p = person(helper);
        ItemStack stack = new ItemStack(GItems.KNOWLEDGE_BOOK.get());
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(clicked), face, clicked, false);
        InteractionResult result = stack.useOn(new UseOnContext(helper.getLevel(), p, InteractionHand.MAIN_HAND, stack, hit));
        return result.consumesAction();
    }

    private static int dropped(ServerLevel level, BlockPos pos, net.minecraft.world.item.Item item) {
        int n = 0;
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3))) {
            if (e.getItem().is(item)) {
                n += e.getItem().getCount();
            }
        }
        return n;
    }

    private static List<HeldNoteEntity> held(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(HeldNoteEntity.class, new AABB(pos).inflate(4));
    }

    // ------------------------------------------------------------------ placing and breaking

    @GameTest(batch = BATCH, template = "big")
    public static void places_only_on_an_arcane_pedestal_with_air_above(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos base = spot(helper);
        // stone: no
        level.setBlock(base, Blocks.STONE.defaultBlockState(), 3);
        if (place(helper, base, Direction.UP) || level.getBlockState(base.above()).is(GBlocks.KNOWLEDGE_BOOK.get())) {
            problems.add("placed on stone");
        }
        // a pedestal's side face: no
        level.setBlock(base, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
        place(helper, base, Direction.NORTH);
        if (level.getBlockState(base.above()).is(GBlocks.KNOWLEDGE_BOOK.get())) {
            problems.add("placed against the side of a pedestal");
        }
        // a pedestal with something two above: no
        level.setBlock(base.above(2), Blocks.STONE.defaultBlockState(), 3);
        place(helper, base, Direction.UP);
        if (level.getBlockState(base.above()).is(GBlocks.KNOWLEDGE_BOOK.get())) {
            problems.add("placed with a block above the book's own space");
        }
        level.setBlock(base.above(2), Blocks.AIR.defaultBlockState(), 3);
        if (!place(helper, base, Direction.UP) || !level.getBlockState(base.above()).is(GBlocks.KNOWLEDGE_BOOK.get())) {
            problems.add("did not place on an arcane pedestal with air above");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void breaks_with_one_drop_when_the_space_above_is_filled_or_the_pedestal_goes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos base = spot(helper);
        book(level, base);
        level.setBlock(base.above(2), Blocks.STONE.defaultBlockState(), 3);
        if (level.getBlockState(base.above()).is(GBlocks.KNOWLEDGE_BOOK.get())) {
            problems.add("the book stayed with a block above it");
        }
        int first = dropped(level, base, GItems.KNOWLEDGE_BOOK.get());
        if (first != 1) {
            problems.add("the filled space dropped " + first + " books, expected 1");
        }
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(3))) {
            e.discard();
        }
        level.setBlock(base.above(2), Blocks.AIR.defaultBlockState(), 3);
        book(level, base);
        // both conditions fail at once: the pedestal goes and the space is filled in the same breath
        level.setBlock(base.above(2), Blocks.STONE.defaultBlockState(), 2);
        level.setBlock(base, Blocks.AIR.defaultBlockState(), 3);
        int second = dropped(level, base, GItems.KNOWLEDGE_BOOK.get());
        if (second != 1 || level.getBlockState(base.above()).is(GBlocks.KNOWLEDGE_BOOK.get())) {
            problems.add("losing the pedestal dropped " + second + " books, expected 1");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ taking in a note, the work set, completion

    @GameTest(batch = BATCH, template = "big", timeoutTicks = 500)
    public static void pulls_an_incomplete_note_ignores_a_complete_one_and_finishes_it_with_cognitio(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos base = spot(helper);
        KnowledgeBookEntity be = book(level, base);
        BlockPos bookPos = base.above();
        be.forceRoll = true;
        // a complete note lies 4 blocks away: ignored; an incomplete one beside it: pulled in
        ItemEntity done = new ItemEntity(level, bookPos.getX() + 4.5, bookPos.getY() + 0.5, bookPos.getZ() + 0.5, note(true));
        done.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(done);
        ItemEntity open = new ItemEntity(level, bookPos.getX() + 4.5, bookPos.getY() + 0.5, bookPos.getZ() - 3.5, note(false));
        open.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(open);
        BlockPos jarPos = bookPos.east();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!held(level, bookPos).isEmpty() && !be.heldNote().isEmpty(), "no held note yet"))
                .thenExecute(() -> {
                    if (done.isRemoved() || done.getItem().isEmpty() || done.position().distanceTo(Vec3.atBottomCenterOf(bookPos)) < 2.5) {
                        problems.add("the complete note was pulled");
                    }
                    HeldNoteEntity h = held(level, bookPos).get(0);
                    Vec3 expect = new Vec3(bookPos.getX() + 0.5, bookPos.getY() + 0.7, bookPos.getZ() + 0.5);
                    if (h.position().distanceTo(expect) > 0.01) {
                        problems.add("the held note sits at " + h.position() + ", expected " + expect);
                    }
                    if (held(level, bookPos).size() != 1 || ResearchNotes.dataOf(h.getItem()).complete()) {
                        problems.add("held count or note wrong");
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(be.isResearching(), "the book did not start researching"))
                .thenExecute(() -> {
                    IResearchEntry entry = level.registryAccess().lookupOrThrow(IResearchEntry.REGISTRY_KEY)
                            .get(ResourceKey.create(IResearchEntry.REGISTRY_KEY, ENTRY)).get().value();
                    int expectedTotal = 0;
                    for (AspectInstance i : ResearchNotes.anchors(level.registryAccess(), entry).entries()) {
                        int want = Math.max(10, i.amount() * 4);
                        expectedTotal += want;
                        ResourceLocation id = i.aspect().unwrapKey().get().location();
                        Integer have = be.workSet().get(id);
                        if (have == null || have != want) {
                            problems.add("work for " + id + " is " + have + ", expected " + want);
                        }
                    }
                    if (be.workSet().size() != ResearchNotes.anchors(level.registryAccess(), entry).entries().size()) {
                        problems.add("the work set has the wrong aspects");
                    }
                    if (be.comparator() != 1 || be.isResearchingWithCognitio()) {
                        problems.add("researching without cognitio must read 1, read " + be.comparator());
                    }
                    // cognitio from an adjacent jar
                    level.setBlock(jarPos, TTBlocks.JAR_NORMAL.get().defaultBlockState(), 3);
                    AbstractBlockEntityJar jar = (AbstractBlockEntityJar) level.getBlockEntity(jarPos);
                    jar.fill(Aspects.resolve(level, TTAspects.COGNITIO), 8);
                    be.forceRoll = true;
                })
                .thenWaitUntil(() -> helper.assertTrue(be.cognitio() > 0, "the book drew no cognitio from the jar"))
                .thenExecute(() -> {
                    if (be.comparator() != 15 || !be.isResearchingWithCognitio()) {
                        problems.add("researching with cognitio must read 15, read " + be.comparator());
                    }
                    CompoundTag update = be.getUpdateTag(level.registryAccess());
                    if (!update.getBoolean("ResCog")) {
                        problems.add("the update tag does not carry the researching-with-cognitio flag");
                    }
                    // save and load mid-research
                    CompoundTag tag = be.saveWithFullMetadata(level.registryAccess());
                    KnowledgeBookEntity fresh = new KnowledgeBookEntity(bookPos, level.getBlockState(bookPos));
                    fresh.loadWithComponents(tag, level.registryAccess());
                    if (!fresh.isResearching() || fresh.cognitio() != be.cognitio() || !fresh.workSet().equals(be.workSet())
                            || !ItemStack.matches(fresh.heldNote(), be.heldNote())) {
                        problems.add("research did not survive saving");
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(!be.isResearching() && ResearchNotes.dataOf(be.heldNote()).complete(), "the note did not complete"))
                .thenExecute(() -> {
                    List<HeldNoteEntity> notes = held(level, bookPos);
                    if (notes.size() != 1 || !ResearchNotes.dataOf(notes.get(0).getItem()).complete()
                            || !Boolean.TRUE.equals(notes.get(0).getItem().get(TTDataComponents.NOTE_COMPLETE.get()))) {
                        problems.add("the finished note is not hovering as the host's complete note");
                    }
                    if (be.comparator() != 0) {
                        problems.add("a finished book reads " + be.comparator());
                    }
                    // the book goes: the held note drops as a plain item
                    level.setBlock(bookPos, Blocks.AIR.defaultBlockState(), 3);
                })
                .thenWaitUntil(() -> helper.assertTrue(held(level, bookPos).isEmpty() && dropped(level, bookPos, TTItems.RESEARCH_NOTE.get()) >= 1,
                        "the held note did not drop as a plain item"))
                .thenExecute(() -> TestSupport.done(helper, problems));
    }

    // ------------------------------------------------------------------ the shelf count (user, g3 Q3 a)

    @GameTest(batch = BATCH, template = "big")
    public static void shelf_count_is_enchanting_power_plus_two_per_book(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos base = spot(helper);
        book(level, base);
        BlockPos bookPos = base.above();
        int alone = KnowledgeBookEntity.shelfPower(level, bookPos);
        if (alone != 2) {
            problems.add("a lone book counts " + alone + ", expected 2 (itself)");
        }
        int ring = 0;
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) == 3) {
                    level.setBlock(bookPos.offset(x, 0, z), Blocks.BOOKSHELF.defaultBlockState(), 2);
                    ring++;
                }
            }
        }
        int withShelves = KnowledgeBookEntity.shelfPower(level, bookPos);
        if (withShelves != 2 + ring) {
            problems.add("a ring of " + ring + " bookshelves counts " + withShelves + ", expected " + (2 + ring));
        }
        // a second book inside the box adds 2
        BlockPos other = base.offset(2, 0, 0);
        book(level, other);
        int two = KnowledgeBookEntity.shelfPower(level, bookPos);
        if (two != 4 + ring) {
            problems.add("a second book makes " + two + ", expected " + (4 + ring));
        }
        // outside the 9 x 9 x 7 box: nothing
        level.setBlock(bookPos.offset(5, 0, 0), Blocks.BOOKSHELF.defaultBlockState(), 2);
        level.setBlock(bookPos.offset(0, 4, 0), Blocks.BOOKSHELF.defaultBlockState(), 2);
        if (KnowledgeBookEntity.shelfPower(level, bookPos) != two) {
            problems.add("a shelf outside the box counted");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void idle_book_has_comparator_zero_and_no_work(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        KnowledgeBookEntity be = book(helper.getLevel(), spot(helper));
        if (be.comparator() != 0 || be.isResearching() || !be.workSet().isEmpty() || be.isResearchingWithCognitio()) {
            problems.add("an idle book is not idle");
        }
        TestSupport.done(helper, problems);
    }

    /** 0.17.2: the research background is drawn by Castle Lib; the module lists its one texture in the data file. */
    @GameTest(batch = BATCH, template = "big")
    public static void research_background_registered_with_castlelib(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!net.neoforged.fml.ModList.get().isLoaded("castlelib")) {
            problems.add("castlelib is not loaded");
        }
        var categories = helper.getLevel().registryAccess().lookup(com.leclowndu93150.thaumaturge.api.research.IResearchCategory.REGISTRY_KEY);
        var cat = categories.flatMap(l -> l.get(ResourceKey.create(com.leclowndu93150.thaumaturge.api.research.IResearchCategory.REGISTRY_KEY,
                ResourceLocation.parse("gadomancy:gadomancy"))));
        if (cat.isEmpty()) {
            problems.add("category gadomancy:gadomancy missing");
        } else {
            String expected = cat.get().value().background().toString();
            try {
                var file = net.neoforged.fml.ModList.get().getModFileById("gadomancy").getFile();
                java.nio.file.Path path = file.findResource("assets", "gadomancy", "castlelib", "research_backgrounds.json");
                if (!java.nio.file.Files.isRegularFile(path)) {
                    problems.add("data file missing in the gadomancy jar");
                } else {
                    com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(path)).getAsJsonObject();
                    List<String> got = new ArrayList<>();
                    for (com.google.gson.JsonElement e : json.getAsJsonArray("textures")) {
                        got.add(e.getAsString());
                    }
                    if (!got.equals(List.of(expected))) {
                        problems.add("textures " + got + " != [" + expected + "]");
                    }
                }
            } catch (Exception e) {
                problems.add("could not read the data file: " + e);
            }
        }
        TestSupport.done(helper, problems);
    }
}

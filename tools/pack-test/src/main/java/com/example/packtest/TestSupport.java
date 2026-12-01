package com.example.packtest;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/**
 * Shared helpers for GameTest classes.
 * Use: {@code ServerPlayer p = TestSupport.player(helper, "p1");} ... {@code TestSupport.done(helper, problems);}
 */
public final class TestSupport {
    private static int players;

    private TestSupport() {
    }

    /** A fake survival player with an empty inventory; {@code prefix} keeps profile names unique per test class. */
    public static ServerPlayer player(GameTestHelper helper, String prefix) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes((prefix + "-" + players).getBytes(StandardCharsets.UTF_8)), prefix + "_" + players++));
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        return player;
    }

    /** Logs every problem as {@code Pack test: <problem>} (read by run.py), then succeeds or fails the test. */
    public static void done(GameTestHelper helper, List<String> problems) {
        problems.forEach(p -> org.slf4j.LoggerFactory.getLogger("packtest").error("Pack test: {}", p));
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(String.join("; ", problems));
        }
    }

    /** The registered item with this id (for example {@code "examplemod:example_item"}), or null when there is none. */
    public static Item itemOrNull(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl != null && BuiltInRegistries.ITEM.containsKey(rl) ? BuiltInRegistries.ITEM.get(rl) : null;
    }

    /** One item by registry name (for example {@code "examplemod:example_item"}); an air stack when it is not registered. */
    public static ItemStack item(String id) {
        Item item = itemOrNull(id);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    /**
     * The keys of {@code assets/<modId>/lang/en_us.json} inside the mod's own jar or folder: an empty set when the mod
     * is not loaded or has no such file (a test that needs the keys should fail on an empty set).
     */
    public static Set<String> langKeys(String modId) {
        var mod = ModList.get().getModFileById(modId);
        if (mod == null) {
            return Set.of();
        }
        Path lang = mod.getFile().findResource("assets", modId, "lang", "en_us.json");
        if (!Files.exists(lang)) {
            return Set.of();
        }
        try (Reader reader = Files.newBufferedReader(lang, StandardCharsets.UTF_8)) {
            return new HashSet<>(JsonParser.parseReader(reader).getAsJsonObject().keySet());
        } catch (Exception e) {
            return Set.of();
        }
    }
}

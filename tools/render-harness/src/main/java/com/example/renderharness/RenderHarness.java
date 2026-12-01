package com.example.renderharness;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import org.slf4j.Logger;

/**
 * Plays the scenes in a JSON script and screenshots each one, then quits. See {@code tools/render-harness/scenes/README.md} for
 * the script format. Everything is logged as "Render harness: ...", which run.py prints.
 * <p>
 * Flow: at the title screen it creates a fresh superflat creative world, stands the player at the origin at noon, then
 * per scene: clears and dresses the player (on the integrated server) and an optional client-side dummy player in front
 * of the camera, sets the camera, runs the scene's timed actions (actions a hook registers), waits, screenshots
 * into {@code <run dir>/screenshots/<name>.png}.
 */
@Mod(value = RenderHarness.MODID, dist = Dist.CLIENT)
public final class RenderHarness {
    public static final String MODID = "renderharness";
    static final Logger LOG = LogUtils.getLogger();
    /** Action type -> handler (target entity, action JSON). Mods' hooks add theirs here. */
    public static final Map<String, BiConsumer<LivingEntity, JsonObject>> ACTIONS = new HashMap<>();
    /** Item decorators run on every loadout stack given as an object (e.g. {"item": "...", "components": {...}}). */
    public static final List<BiConsumer<ItemStack, JsonObject>> DECORATORS = new ArrayList<>();
    /** Run once per scene tick (after the scene tick counter advances), to stamp {@link #marker} events. */
    public static final List<Runnable> TICK_HOOKS = new ArrayList<>();
    /** Run when a loadout is applied, after the standard slots: dress extra slots (a mod's own inventories) from the scene's JSON. */
    public static final List<BiConsumer<Player, JsonObject>> LOADOUT_HOOKS = new ArrayList<>();
    /** Run before a loadout is applied, on the player and the dummy: empty any extra inventory a hook fills. */
    public static final List<Consumer<Player>> CLEAR_HOOKS = new ArrayList<>();

    /** Stamps a named animation event at the current scene tick of a recording scene (no-op otherwise). */
    public static void marker(String name) {
        Runner.addMarker(name);
    }

    public RenderHarness() {
        // {"item": "...", "components": {"modid:component": value, ...}}: data components in their JSON (codec) form.
        DECORATORS.add((stack, o) -> {
            MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
            if (!o.has("components") || server == null) {
                return;
            }
            net.minecraft.core.component.DataComponentPatch.CODEC
                    .parse(server.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), o.get("components"))
                    .resultOrPartial(e -> LOG.error("Render harness: bad components on {}: {}", o.get("item"), e))
                    .ifPresent(stack::applyComponents);
        });
        // {"type": "sysprop", "key": "...", "value": "..."}: a development override a mod reads at render time.
        ACTIONS.put("sysprop", (e, a) -> System.setProperty(a.get("key").getAsString(), a.get("value").getAsString()));
        // {"type": "command", "value": "/..."}: a command run on the server as the player, at that scene tick (to start something mid-recording).
        ACTIONS.put("command", (e, a) -> {
            MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
            String command = a.get("value").getAsString();
            UUID who = e.getUUID();
            if (server != null) {
                server.execute(() -> {
                    ServerPlayer p = server.getPlayerList().getPlayer(who);
                    if (p != null) {
                        server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4).withSuppressedOutput(), command);
                    }
                });
            }
        });
        ACTIONS.put("swing", (e, a) -> e.swing(a.has("hand") && a.get("hand").getAsString().equals("off")
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND));
        // {"type": "use_hold"} holds the use key down (the client uses the main hand item for real); {"type": "use_release"}
        // lets go. The player only.
        ACTIONS.put("use_hold", (e, a) -> useAction(e, true));
        ACTIONS.put("use_release", (e, a) -> useAction(e, false));
        // {"type": "attack_hold"} / {"type": "attack_release"} hold the attack key down (a left click held; the player only),
        // {"type": "sneak_hold"} / {"type": "sneak_release"} the sneak key. Release every hold.
        ACTIONS.put("attack_hold", (e, a) -> keyAction(e, 0, true));
        ACTIONS.put("attack_release", (e, a) -> keyAction(e, 0, false));
        ACTIONS.put("sneak_hold", (e, a) -> keyAction(e, 1, true));
        ACTIONS.put("sneak_release", (e, a) -> keyAction(e, 1, false));
        // {"type": "main_arm", "arm": "left" | "right"}: the target's main arm (for the player, the option, as in the settings).
        ACTIONS.put("main_arm", (e, a) -> {
            var arm = a.get("arm").getAsString().equals("left") ? net.minecraft.world.entity.HumanoidArm.LEFT
                    : net.minecraft.world.entity.HumanoidArm.RIGHT;
            if (e instanceof net.minecraft.world.entity.player.Player pl) {
                pl.setMainArm(arm);
                if (e == net.minecraft.client.Minecraft.getInstance().player) {
                    net.minecraft.client.Minecraft.getInstance().options.mainHand().set(arm);
                }
            }
        });
        // {"type": "select_slot", "slot": 1}: the player switches hotbar slot (0-8), as with the number keys.
        ACTIONS.put("select_slot", (e, a) -> {
            if (e instanceof net.minecraft.world.entity.player.Player pl) {
                pl.getInventory().selected = a.get("slot").getAsInt();
            }
        });
        // Per-mod scene support goes here, one line per mod, guarded so the harness runs without it:
        //   if (ModList.get().isLoaded("somemod")) { SomeModHooks.register(); }
        // (see scenes/README.md, "Hooks"). The kit ships no implementation.
    }

    private static void keyAction(LivingEntity e, int key, boolean down) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (e == mc.player) {
            (key == 0 ? mc.options.keyAttack : mc.options.keyShift).setDown(down);
        }
    }

    private static void useAction(LivingEntity e, boolean start) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (e != mc.player) {
            return;
        }
        // Hold the use key, as a player does: the client then uses the item itself (and would stop it again at once if
        // the key were not down, which is why starting the use directly only flickers).
        mc.options.keyUse.setDown(start);
    }

    @EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
    static final class Runner {
        private enum Phase { TITLE, LOADING, SETTLE, SCENE, DONE }

        private static Phase phase = Phase.TITLE;
        private static JsonArray scenes;
        private static int index;
        private static int ticks;
        private static JsonObject scene;
        private static RemotePlayer dummy;
        /** Client-side mobs placed by the scene's "entities" list. */
        private static final java.util.List<net.minecraft.world.entity.Entity> MOBS = new java.util.ArrayList<>();

        /** Animation recording of the current scene ("record" key): scene ticks still to capture, frames so far. */
        private static final java.util.List<Integer> REC_TICKS = new java.util.ArrayList<>();
        private static final java.util.List<java.awt.image.BufferedImage> REC_FRAMES = new java.util.ArrayList<>();
        private static boolean capturePending;
        private static float recScale = 0.5F;
        private static int recEvery = 1;
        private record SoundRec(int tick, String id, String source, float volume, float pitch, double distance) {
        }

        private record MarkerRec(int tick, String name) {
        }

        private static final java.util.List<SoundRec> SOUNDS = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        private static final java.util.List<MarkerRec> MARKERS = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        private static boolean inTick;
        private static final java.util.List<Thread> WRITERS = new java.util.ArrayList<>();
        /** Entities with "walk": true: their limb animation is driven each tick, as if they were walking. */
        private static final java.util.List<LivingEntity> WALKERS = new java.util.ArrayList<>();

        /** True while a scene's server-side work (server_commands, server_spawn) is still queued on the server thread. */
        private static volatile boolean serverBusy;
        /** The previous scene used server-side keys: its server entities are discarded before the next scene starts. */
        private static boolean serverUsed;
        private static int serverWaitTicks;

        private static void log(String msg, Object... args) {
            LOG.info("Render harness: " + msg, args);
        }

        @SubscribeEvent
        static void tickPre(ClientTickEvent.Pre event) {
            inTick = true;
        }

        static void addMarker(String markerName) {
            if (phase == Phase.SCENE && scene != null && scene.has("record")) {
                MARKERS.add(new MarkerRec(ticks, markerName));
            }
        }

        /** Every sound the client starts while a scene records. Outside a client tick (packets are handled between ticks)
         *  the sound belongs to the next tick: that is the frame it first shows in. */
        @SubscribeEvent
        static void onSound(net.neoforged.neoforge.client.event.sound.PlaySoundEvent event) {
            if (phase != Phase.SCENE || scene == null || !scene.has("record")) {
                return;
            }
            var sound = event.getSound();
            if (sound == null) {
                return;
            }
            try {
                sound.resolve(Minecraft.getInstance().getSoundManager());   // volume and pitch need the picked sound
            } catch (RuntimeException ignored) {
            }
            var cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double dist = cam.distanceTo(new Vec3(sound.getX(), sound.getY(), sound.getZ()));
            SOUNDS.add(new SoundRec(inTick ? ticks : ticks + 1, sound.getLocation().toString(), sound.getSource().getName(),
                    sound.getVolume(), sound.getPitch(), dist));
        }

        @SubscribeEvent
        static void tick(ClientTickEvent.Post event) {
            inTick = false;
            Minecraft mc = Minecraft.getInstance();
            if (phase == Phase.SCENE || phase == Phase.SETTLE) {
                mc.getToasts().clear();   // recipe and tutorial toasts would sit in every screenshot
            }
            try {
                switch (phase) {
                    case TITLE -> {
                        if (mc.screen instanceof TitleScreen) {
                            scenes = load();
                            if (scenes == null) {
                                phase = Phase.DONE;
                                return;
                            }
                            createWorld(mc);
                            phase = Phase.LOADING;
                        }
                    }
                    case LOADING -> {
                        if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                            setupWorld(mc);
                            ticks = 0;
                            phase = Phase.SETTLE;
                        }
                    }
                    case SETTLE -> {
                        if (++ticks > 80) {
                            index = 0;
                            startScene(mc);
                        }
                    }
                    case SCENE -> sceneTick(mc);
                    case DONE -> {
                        if (++ticks == 10) {
                            for (Thread t : WRITERS) {
                                try {
                                    t.join();
                                } catch (InterruptedException ignored) {
                                    Thread.currentThread().interrupt();
                                }
                            }
                            log("done");
                            mc.stop();
                        }
                    }
                }
            } catch (Exception e) {
                LOG.error("Render harness: failed in {} (scene {})", phase, scene == null ? "-" : name(scene), e);
                phase = Phase.DONE;
                ticks = 0;
            }
        }

        private static JsonArray load() throws IOException {
            String prop = System.getProperty("renderharness.scenes", "");
            Path path = prop.isEmpty() ? FMLPaths.GAMEDIR.get().resolve("harness/scenes.json") : Path.of(prop);
            if (!Files.exists(path)) {
                LOG.error("Render harness: no scene script at {}", path);
                return null;
            }
            JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            log("{} scenes from {}", root.getAsJsonArray("scenes").size(), path);
            return root.getAsJsonArray("scenes");
        }

        private static void createWorld(Minecraft mc) {
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            LevelSettings settings = new LevelSettings("harness", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules,
                    WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("harness", settings, new WorldOptions(1L, false, false),
                    access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value()
                            .createWorldDimensions(), mc.screen);
            log("creating the world");
        }

        private static void setupWorld(Minecraft mc) {
            MinecraftServer server = mc.getSingleplayerServer();
            UUID id = mc.player.getUUID();
            server.execute(() -> {
                server.overworld().setDayTime(6000);
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null) {
                    p.getAbilities().flying = true;
                    p.onUpdateAbilities();
                    p.teleportTo(0.5, -60.0, 0.5);
                }
            });
            mc.options.pauseOnLostFocus = false;
            log("world ready");
        }

        private static String name(JsonObject s) {
            return s.get("name").getAsString();
        }

        private static void startScene(Minecraft mc) {
            if (index >= scenes.size()) {
                phase = Phase.DONE;
                ticks = 0;
                if (dummy != null) {
                    dummy.discard();
                }
                return;
            }
            scene = scenes.get(index).getAsJsonObject();
            ticks = 0;
            serverWaitTicks = 0;
            // A new scene releases every held key (a use_hold would otherwise carry into the next scene's item).
            mc.options.keyUse.setDown(false);
            mc.options.keyAttack.setDown(false);
            mc.options.keyShift.setDown(false);
            if (mc.player != null && mc.player.isUsingItem() && mc.gameMode != null) {
                mc.gameMode.releaseUsingItem(mc.player);
            }
            setupRecording();
            if (serverUsed) {   // scenes stay independent: nothing the last scene put on the server survives it
                MinecraftServer cleanup = mc.getSingleplayerServer();
                cleanup.execute(() -> {
                    for (var e : toList(cleanup.overworld().getAllEntities())) {
                        if (!(e instanceof Player)) {
                            e.discard();
                        }
                    }
                });
                serverUsed = false;
            }
            if (scene.has("server_commands") || scene.has("server_spawn")) {
                serverUsed = true;
                serverBusy = true;
            }
            mc.player.getInventory().selected = 0;
            mc.particleEngine.setLevel(mc.level);   // clears particles: nothing carried over from the last scene
            phase = Phase.SCENE;
            LocalPlayer player = mc.player;
            // Player: dress on the server (so the client gets it the normal way), turn on the client.
            JsonObject loadout = scene.has("player") ? scene.getAsJsonObject("player") : new JsonObject();
            MinecraftServer server = mc.getSingleplayerServer();
            UUID id = player.getUUID();
            JsonObject sceneNow = scene;
            server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null) {
                    p.teleportTo(0.5, -60.0, 0.5);
                    dress(p, loadout);
                    // "commands": run as the player at the scene's spot (e.g. /setblock, or a mod's QA commands).
                    if (sceneNow.has("commands")) {
                        var source = p.createCommandSourceStack().withPermission(4).withSuppressedOutput();
                        for (var c : sceneNow.getAsJsonArray("commands")) {
                            server.getCommands().performPrefixedCommand(source, c.getAsString());
                        }
                    }
                    if (sceneNow.has("server_commands")) {
                        var source = p.createCommandSourceStack().withPermission(4).withSuppressedOutput();
                        for (var c : sceneNow.getAsJsonArray("server_commands")) {
                            server.getCommands().performPrefixedCommand(source, c.getAsString());
                        }
                    }
                    if (sceneNow.has("server_spawn")) {
                        var sp = sceneNow.get("server_spawn");
                        if (sp.isJsonArray()) {
                            for (var el : sp.getAsJsonArray()) {
                                serverSpawn(server, el.getAsJsonObject());
                            }
                        } else {
                            serverSpawn(server, sp.getAsJsonObject());
                        }
                    }
                }
                serverBusy = false;
            });
            float yaw = loadout.has("yaw") ? loadout.get("yaw").getAsFloat() : 0.0F;
            float pitch = loadout.has("pitch") ? loadout.get("pitch").getAsFloat() : 0.0F;
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.yHeadRot = yaw;
            player.yBodyRot = yaw;
            player.yRotO = yaw;
            player.xRotO = pitch;
            String camera = scene.has("camera") ? scene.get("camera").getAsString() : "first";
            mc.options.setCameraType(switch (camera) {
                case "third_front" -> CameraType.THIRD_PERSON_FRONT;
                case "third_back" -> CameraType.THIRD_PERSON_BACK;
                default -> CameraType.FIRST_PERSON;
            });
            // Dummy: a client-side player standing in front of the camera, for side and front views of a pose.
            if (dummy != null) {
                dummy.discard();
                dummy = null;
            }
            if (scene.has("dummy")) {
                JsonObject d = scene.getAsJsonObject("dummy");
                ClientLevel level = mc.level;
                dummy = new RemotePlayer(level, new GameProfile(UUID.nameUUIDFromBytes("harness-dummy".getBytes()),
                        d.has("skin_name") ? d.get("skin_name").getAsString() : "Dummy"));
                double dist = d.has("distance") ? d.get("distance").getAsDouble() : 2.6;
                Vec3 look = Vec3.directionFromRotation(0, yaw);
                Vec3 pos = new Vec3(0.5, -60.0, 0.5).add(look.scale(dist));
                float dyaw = yaw + 180.0F + (d.has("turn") ? d.get("turn").getAsFloat() : 0.0F);
                dummy.moveTo(pos.x, pos.y, pos.z, dyaw, d.has("pitch") ? d.get("pitch").getAsFloat() : 0.0F);
                dummy.yHeadRot = dyaw;
                dummy.yBodyRot = dyaw;
                dummy.yBodyRotO = dyaw;
                dummy.yHeadRotO = dyaw;
                level.addEntity(dummy);
                dress(dummy, d);
            }
            // Entities: client-side mobs of any type, placed in front of the camera ("side" shifts them to its right).
            MOBS.forEach(net.minecraft.world.entity.Entity::discard);
            MOBS.clear();
            WALKERS.clear();
            if (scene.has("entities")) {
                for (var el : scene.getAsJsonArray("entities")) {
                    JsonObject d = el.getAsJsonObject();
                    var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                            net.minecraft.resources.ResourceLocation.parse(d.get("type").getAsString()));
                    net.minecraft.world.entity.Entity e = type.create(mc.level);
                    if (e == null) {
                        log("scene {}: can't create {}", name(scene), d.get("type").getAsString());
                        continue;
                    }
                    if (d.has("nbt")) {
                        try {
                            net.minecraft.nbt.CompoundTag extra = net.minecraft.nbt.TagParser.parseTag(d.get("nbt").getAsString());
                            net.minecraft.nbt.CompoundTag full = e.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                            full.merge(extra);
                            e.load(full);
                        } catch (Exception ex) {
                            log("scene {}: bad nbt {}", name(scene), ex.getMessage());
                        }
                    }
                    double dist = d.has("distance") ? d.get("distance").getAsDouble() : 3.0;
                    double side = d.has("side") ? d.get("side").getAsDouble() : 0.0;
                    Vec3 look = Vec3.directionFromRotation(0, yaw);
                    Vec3 right = Vec3.directionFromRotation(0, yaw + 90.0F);
                    Vec3 pos = new Vec3(0.5, -60.0, 0.5).add(look.scale(dist)).add(right.scale(side));
                    float eyaw = yaw + 180.0F + (d.has("turn") ? d.get("turn").getAsFloat() : 0.0F);
                    e.moveTo(pos.x, pos.y, pos.z, eyaw, 0.0F);
                    e.setYHeadRot(eyaw);
                    if (e instanceof LivingEntity living) {
                        living.yBodyRot = eyaw;
                        living.yBodyRotO = eyaw;
                        living.yHeadRotO = eyaw;
                        if (d.has("mainhand")) {
                            living.setItemSlot(EquipmentSlot.MAINHAND, stack(d.get("mainhand")));
                        }
                    }
                    mc.level.addEntity(e);
                    MOBS.add(e);
                    if (d.has("walk") && d.get("walk").getAsBoolean() && e instanceof LivingEntity living) {
                        WALKERS.add(living);
                    }
                }
            }
            log("scene {} ({})", index + 1, name(scene));
        }

        private static <T> java.util.List<T> toList(Iterable<T> it) {
            java.util.List<T> out = new java.util.ArrayList<>();
            it.forEach(out::add);
            return out;
        }

        /** "server_spawn": {"type", "pos": [x,y,z], "nbt": {...} or "{snbt}", "finalize": true, "yaw"}: a real server entity. */
        private static void serverSpawn(MinecraftServer server, JsonObject d) {
            try {
                var level = server.overworld();
                var pos = d.has("pos") ? d.getAsJsonArray("pos") : null;
                Vec3 at = pos == null ? new Vec3(0.5, -60.0, 6.5)
                        : new Vec3(pos.get(0).getAsDouble(), pos.get(1).getAsDouble(), pos.get(2).getAsDouble());
                float yaw = d.has("yaw") ? d.get("yaw").getAsFloat() : 180.0F;
                net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
                if (d.has("nbt")) {
                    String snbt = d.get("nbt").isJsonPrimitive() ? d.get("nbt").getAsString() : d.get("nbt").toString();
                    tag = net.minecraft.nbt.TagParser.parseTag(snbt);
                }
                tag.putString("id", d.get("type").getAsString());
                net.minecraft.world.entity.Entity e = net.minecraft.world.entity.EntityType.loadEntityRecursive(tag, level, x -> x);
                if (e == null) {
                    LOG.error("Render harness: server_spawn can't create {}", d.get("type"));
                    return;
                }
                e.moveTo(at.x, at.y, at.z, yaw, 0.0F);
                if (d.has("finalize") && d.get("finalize").getAsBoolean() && e instanceof net.minecraft.world.entity.Mob mob) {
                    mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()),
                            net.minecraft.world.entity.MobSpawnType.COMMAND, null);
                }
                // moveTo only sets the entity yaw: a NoAI mob never turns its body to it and renders facing away (2026-11-27).
                e.setYHeadRot(yaw);
                if (e instanceof LivingEntity living) {
                    living.yBodyRot = yaw;
                    living.yBodyRotO = yaw;
                    living.yHeadRotO = yaw;
                }
                level.addFreshEntityWithPassengers(e);
            } catch (Exception ex) {
                LOG.error("Render harness: server_spawn failed", ex);
            }
        }

        private static void dress(Player p, JsonObject loadout) {
            p.getInventory().clearContent();
            for (Consumer<Player> clear : CLEAR_HOOKS) {
                clear.accept(p);
            }
            p.getInventory().selected = 0;
            if (loadout.has("hotbar")) {
                for (var e : loadout.getAsJsonObject("hotbar").entrySet()) {
                    p.getInventory().setItem(Integer.parseInt(e.getKey()), stack(e.getValue()));
                }
            }
            if (loadout.has("mainhand")) {
                p.setItemSlot(EquipmentSlot.MAINHAND, stack(loadout.get("mainhand")));
            }
            if (loadout.has("offhand")) {
                p.setItemSlot(EquipmentSlot.OFFHAND, stack(loadout.get("offhand")));
            }
            for (String slot : new String[]{"head", "chest", "legs", "feet"}) {
                if (loadout.has(slot)) {
                    p.setItemSlot(EquipmentSlot.byName(slot), stack(loadout.get(slot)));
                }
            }
            for (BiConsumer<Player, JsonObject> hook : LOADOUT_HOOKS) {
                hook.accept(p, loadout);
            }
        }

        /** "namespace:item", or {"item": "...", ...decorator keys}. */
        private static ItemStack stack(JsonElement json) {
            JsonObject obj = json.isJsonObject() ? json.getAsJsonObject() : null;
            String id = obj != null ? obj.get("item").getAsString() : json.getAsString();
            if (id.isEmpty()) {
                return ItemStack.EMPTY;
            }
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
            if (stack.isEmpty()) {
                LOG.error("Render harness: unknown item {}", id);
            }
            if (obj != null) {
                for (BiConsumer<ItemStack, JsonObject> d : DECORATORS) {
                    d.accept(stack, obj);
                }
            }
            return stack;
        }

        private static void sceneTick(Minecraft mc) {
            if (serverBusy && ++serverWaitTicks < 200) {
                return;   // the scene's server work (commands, spawns) hasn't run yet: don't count scene ticks
            }
            ticks++;
            for (Runnable hook : TICK_HOOKS) {
                hook.run();
            }
            if (scene.has("actions")) {
                for (JsonElement el : scene.getAsJsonArray("actions")) {
                    JsonObject a = el.getAsJsonObject();
                    if ((a.has("at") ? a.get("at").getAsInt() : 1) == ticks) {
                        LivingEntity target = a.has("target") && a.get("target").getAsString().equals("dummy") ? dummy : mc.player;
                        BiConsumer<LivingEntity, JsonObject> handler = ACTIONS.get(a.get("type").getAsString());
                        if (handler == null || target == null) {
                            LOG.error("Render harness: scene {}: no action {} or no target", name(scene), a.get("type"));
                        } else {
                            handler.accept(target, a);
                        }
                    }
                }
            }
            for (LivingEntity w : WALKERS) {
                w.walkAnimation.update(1.0F, 1.0F);
            }
            int wait = scene.has("wait") ? scene.get("wait").getAsInt() : 20;
            if (scene.has("wait_server_ticks")) {   // the server ticks with the client: a floor on the wait
                wait = Math.max(wait, scene.get("wait_server_ticks").getAsInt());
            }
            if (REC_TICKS.contains(ticks)) {
                capturePending = true;   // RenderFrameEvent.Post grabs the frame drawn after this tick
            }
            int end = wait;
            if (!REC_TICKS.isEmpty()) {
                end = Math.max(wait, REC_TICKS.get(REC_TICKS.size() - 1));
            }
            if (ticks == wait) {
                File dir = FMLPaths.GAMEDIR.get().toFile();
                String file = name(scene) + ".png";
                Screenshot.grab(dir, file, mc.getMainRenderTarget(), msg -> log("saved screenshots/{}", file));
            }
            if (ticks > end + 2) {
                finishRecording();
                index++;
                startScene(mc);
            }
        }

        private static void setupRecording() {
            REC_TICKS.clear();
            REC_FRAMES.clear();
            SOUNDS.clear();
            MARKERS.clear();
            capturePending = false;
            if (!scene.has("record")) {
                return;
            }
            JsonObject r = scene.getAsJsonObject("record");
            int start = r.has("start") ? r.get("start").getAsInt() : 0;
            int frames = Math.min(120, r.has("frames") ? r.get("frames").getAsInt() : 24);
            recEvery = Math.max(1, r.has("every") ? r.get("every").getAsInt() : 1);
            recScale = r.has("scale") ? r.get("scale").getAsFloat() : 0.5F;
            for (int i = 0; i < frames; i++) {
                REC_TICKS.add(Math.max(1, start + i * recEvery));   // scene tick 1 is the first tick of a scene
            }
        }

        @SubscribeEvent
        static void captureFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
            if (!capturePending || phase != Phase.SCENE) {
                return;
            }
            capturePending = false;
            Minecraft mc = Minecraft.getInstance();
            try (com.mojang.blaze3d.platform.NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                int w = img.getWidth();
                int h = img.getHeight();
                java.awt.image.BufferedImage full = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        int abgr = img.getPixelRGBA(x, y);
                        full.setRGB(x, y, ((abgr & 255) << 16) | (abgr & 0xFF00) | ((abgr >> 16) & 255));
                    }
                }
                int sw = Math.max(1, Math.round(w * recScale));
                int sh = Math.max(1, Math.round(h * recScale));
                java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(sw, sh, java.awt.image.BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics2D g = small.createGraphics();
                g.drawImage(full.getScaledInstance(sw, sh, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
                g.dispose();
                REC_FRAMES.add(small);
            }
        }

        /** Hands the recorded frames to a writer thread (GIF, contact sheet, numbered PNGs). */
        private static void finishRecording() {
            if (REC_FRAMES.isEmpty()) {
                return;
            }
            var frames = new java.util.ArrayList<>(REC_FRAMES);
            var recTicks = new java.util.ArrayList<>(REC_TICKS);
            var sounds = new java.util.ArrayList<>(SOUNDS);
            var markers = new java.util.ArrayList<>(MARKERS);
            SOUNDS.clear();
            MARKERS.clear();
            REC_FRAMES.clear();
            REC_TICKS.clear();
            java.util.Set<Integer> soundFrames = new java.util.HashSet<>();
            java.util.Set<Integer> markerFrames = new java.util.HashSet<>();
            JsonObject soundsJson = buildSoundsJson(name(scene), recTicks, sounds, markers, soundFrames, markerFrames);
            Path dir = FMLPaths.GAMEDIR.get().resolve("screenshots");
            String base = name(scene);
            int delayMs = recEvery * 50;
            Thread t = new Thread(() -> {
                try {
                    RecordWriter.write(dir, base, frames, delayMs, soundFrames, markerFrames);
                    Files.writeString(dir.resolve(base + "_sounds.json"),
                            new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(soundsJson));
                    log("saved screenshots/{}.gif, {}_strip.png and {} frames in {}_frames/", base, base, frames.size(), base);
                } catch (Exception e) {
                    LOG.error("Render harness: writing the recording of {} failed", base, e);
                }
            }, "harness-recording-writer");
            WRITERS.add(t);
            t.start();
        }

        private static JsonObject buildSoundsJson(String base, java.util.List<Integer> recTicks, java.util.List<SoundRec> sounds,
                java.util.List<MarkerRec> markers, java.util.Set<Integer> soundFrames, java.util.Set<Integer> markerFrames) {
            JsonObject root = new JsonObject();
            root.addProperty("tick_ms", 50);
            root.add("record", scene.getAsJsonObject("record").deepCopy());
            JsonArray sj = new JsonArray();
            for (SoundRec s : sounds) {
                int f = recTicks.indexOf(s.tick());
                if (f >= 0) {
                    soundFrames.add(f);
                }
                JsonObject o = new JsonObject();
                o.addProperty("tick", s.tick());
                o.addProperty("frame", f);
                o.addProperty("id", s.id());
                o.addProperty("source", s.source());
                o.addProperty("volume", s.volume());
                o.addProperty("pitch", s.pitch());
                o.addProperty("distance", Math.round(s.distance() * 100.0) / 100.0);
                sj.add(o);
            }
            root.add("sounds", sj);
            JsonArray mj = new JsonArray();
            for (MarkerRec m : markers) {
                int f = recTicks.indexOf(m.tick());
                if (f >= 0) {
                    markerFrames.add(f);
                }
                JsonObject o = new JsonObject();
                o.addProperty("tick", m.tick());
                o.addProperty("frame", f);
                o.addProperty("name", m.name());
                mj.add(o);
            }
            root.add("markers", mj);
            JsonArray syncs = new JsonArray();
            if (scene.has("sync")) {
                for (JsonElement el : scene.getAsJsonArray("sync")) {
                    JsonObject spec = el.getAsJsonObject();
                    String mName = spec.get("marker").getAsString();
                    String sPart = spec.get("sound").getAsString();
                    int tol = spec.has("tolerance") ? spec.get("tolerance").getAsInt() : 1;
                    java.util.List<SoundRec> cand = sounds.stream().filter(s -> s.id().contains(sPart)).toList();
                    JsonArray offsets = new JsonArray();
                    int maxAbs = 0;
                    int unmatchedMarkers = 0;
                    int markerCount = 0;
                    java.util.List<Integer> markerTicks = new java.util.ArrayList<>();
                    for (MarkerRec m : markers) {
                        if (!m.name().equals(mName)) {
                            continue;
                        }
                        markerCount++;
                        markerTicks.add(m.tick());
                        SoundRec best = null;
                        for (SoundRec s : cand) {
                            if (best == null || Math.abs(s.tick() - m.tick()) < Math.abs(best.tick() - m.tick())) {
                                best = s;
                            }
                        }
                        if (best == null) {
                            unmatchedMarkers++;
                            continue;
                        }
                        int off = best.tick() - m.tick();
                        offsets.add(off);
                        maxAbs = Math.max(maxAbs, Math.abs(off));
                        if (Math.abs(off) > tol) {
                            unmatchedMarkers++;
                        }
                    }
                    int unmatchedSounds = 0;
                    for (SoundRec s : cand) {
                        final int st = s.tick();
                        if (markerTicks.stream().noneMatch(mt -> Math.abs(mt - st) <= tol)) {
                            unmatchedSounds++;
                        }
                    }
                    JsonObject o = new JsonObject();
                    o.addProperty("marker", mName);
                    o.addProperty("sound", sPart);
                    o.addProperty("tolerance", tol);
                    o.addProperty("markers", markerCount);
                    o.add("offsets", offsets);
                    o.addProperty("max_abs_offset", maxAbs);
                    o.addProperty("unmatched_markers", unmatchedMarkers);
                    o.addProperty("unmatched_sounds", unmatchedSounds);
                    o.addProperty("pass", markerCount > 0 && unmatchedMarkers == 0);
                    syncs.add(o);
                }
            }
            root.add("sync", syncs);
            log("{}: {} sounds, {} markers logged", base, sounds.size(), markers.size());
            return root;
        }

        static boolean active() {
            return phase == Phase.SCENE || phase == Phase.SETTLE;
        }

        @SubscribeEvent
        static void hideHud(RenderGuiEvent.Pre event) {
            if (active() && !(scene != null && scene.has("hud") && scene.get("hud").getAsBoolean())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        static void hideNames(RenderNameTagEvent event) {
            if (active()) {
                event.setCanRender(TriState.FALSE);
            }
        }

        static Entity dummy() {
            return dummy;
        }
    }
}

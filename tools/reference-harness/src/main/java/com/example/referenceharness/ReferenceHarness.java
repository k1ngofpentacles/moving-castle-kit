package com.example.referenceharness;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.JsonToNBT;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent17;
import net.minecraftforge.common.MinecraftForge;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Reference harness: plays the scenes in a JSON script on Forge 1.7.10 with the original mods you supply loaded and
 * screenshots each one, then quits. Mirrors {@code tools/render-harness} (the 1.21 harness): same scene
 * format, same flow. Everything is logged as "Reference harness: ...", which run.py prints.
 * <p>
 * Flow: at the main menu it creates a fresh superflat creative world, stands the player at (0.5, 4, 0.5) facing south
 * at noon, then per scene: dresses the player (on the integrated server) and an optional client-side dummy player in
 * front of the camera, runs the scene's commands, places client-side entities, sets the camera, runs timed actions,
 * waits, and screenshots into {@code screenshots/<name>.png} in the game directory.
 * <p>
 * Inactive unless the system property {@code harness.script} names a scene script.
 */
@Mod(modid = ReferenceHarness.MODID, name = "Reference Harness", version = "1.0.0", acceptableRemoteVersions = "*")
public class ReferenceHarness {
    public static final String MODID = "referenceharness";
    static final Logger LOG = LogManager.getLogger(MODID);
    /** Where the player stands in every scene: the flat world's grass top is y = 4. */
    static final double X = 0.5, Y = 4.0, Z = 0.5;
    /** Work for the integrated server thread (dress, teleport, commands). */
    static final ConcurrentLinkedQueue<Runnable> SERVER = new ConcurrentLinkedQueue<>();

    private enum Phase { TITLE, LOADING, SETTLE, SCENE, DONE }

    private static String script;
    private static Phase phase = Phase.TITLE;
    private static JsonArray scenes;
    private static int index;
    private static int ticks;
    private static JsonObject scene;
    private static EntityOtherPlayerMP dummy;
    private static final List<Entity> MOBS = new ArrayList<>();
    private static int nextClientId = -4000;
    /** use_hold on the player: keep the use key pressed until use_release. */
    private static boolean holdingUse;
    /** The current scene's animation recording, a render-thread capture requested by the tick, and files being written. */
    private static Recorder recorder;
    private static boolean captureNext;
    private static final List<Thread> WRITERS = new ArrayList<>();
    /** Client-side mobs that "walk": limb swing is faked each tick (they run no AI and are not moved by the world). */
    private static final Map<Entity, Float> WALKERS = new java.util.HashMap<>();

    /** True between the start and end of a client tick, so a sound started by a packet counts toward that tick. */
    private static volatile boolean inClientTick;

    /** Scene tick an event happening now belongs to (ticks count at the END of a client tick). */
    private static int eventTick() {
        return inClientTick ? ticks + 1 : ticks;
    }

    /**
     * Stamps a named animation event on the recording scene's timeline (for hooks into the mod under test; an original mod usually
     * exposes no animation state, so nothing calls it here). Output: "markers" in {@code <scene>_sounds.json},
     * cyan bars in the strip and GIF, and the scene's "sync" checks.
     */
    public static void marker(String name) {
        Recorder r = recorder;
        if (r != null && phase == Phase.SCENE) {
            r.addMarker(eventTick(), name);
        }
    }

    @SubscribeEvent
    public void clientTickStart(TickEvent.ClientTickEvent e) {
        if (e.phase == TickEvent.Phase.START) {
            inClientTick = true;
        }
    }

    /** Every sound the client starts while a scene records (the drum's come from the integrated server by packet). */
    @SubscribeEvent
    public void onSound(PlaySoundEvent17 e) {
        Recorder r = recorder;
        if (r == null || phase != Phase.SCENE || e.sound == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        Entity cam = mc.renderViewEntity != null ? mc.renderViewEntity : mc.thePlayer;
        double dist = 0.0;
        if (cam != null) {
            double dx = e.sound.getXPosF() - cam.posX, dy = e.sound.getYPosF() - cam.posY,
                    dz = e.sound.getZPosF() - cam.posZ;
            dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        log("sound " + e.name + " at tick " + eventTick());
        r.addSound(eventTick(), e.name, String.valueOf(e.category), e.sound.getVolume(), e.sound.getPitch(), dist);
    }

    static void log(String msg) {
        LOG.info("Reference harness: " + msg);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        script = System.getProperty("harness.script", "");
        if (script.isEmpty() || FMLCommonHandler.instance().getSide().isServer()) {
            return;
        }
        FMLCommonHandler.instance().bus().register(this);
        MinecraftForge.EVENT_BUS.register(this);
        log("active, script " + script);
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent e) {
        if (!script.isEmpty()) {
            e.registerServerCommand(new HarnessCommand());
        }
    }

    // ---------------------------------------------------------------- server thread

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.START) {
            return;
        }
        Runnable r;
        while ((r = SERVER.poll()) != null) {
            try {
                r.run();
            } catch (Exception ex) {
                LOG.error("Reference harness: server task failed", ex);
            }
        }
    }

    static EntityPlayerMP serverPlayer() {
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null) {
            return null;
        }
        List<?> players = server.getConfigurationManager().playerEntityList;
        return players.isEmpty() ? null : (EntityPlayerMP) players.get(0);
    }

    // ---------------------------------------------------------------- client thread

    @SubscribeEvent
    public void clientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) {
            return;
        }
        inClientTick = false;
        Minecraft mc = Minecraft.getMinecraft();
        try {
            if (phase == Phase.SCENE || phase == Phase.SETTLE) {
                mc.guiAchievement.func_146257_b();          // clear achievement toasts ("Taking Inventory")
                mc.ingameGUI.getChatGUI().clearChatMessages(); // command feedback would sit in HUD shots
                if (holdingUse) {
                    net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), true);
                }
            }
            switch (phase) {
                case TITLE:
                    if (mc.currentScreen instanceof GuiMainMenu) {
                        scenes = load();
                        if (scenes == null) {
                            phase = Phase.DONE;
                            ticks = 0;
                            return;
                        }
                        createWorld(mc);
                        phase = Phase.LOADING;
                    }
                    break;
                case LOADING:
                    if (mc.thePlayer != null && mc.theWorld != null && mc.getIntegratedServer() != null
                            && serverPlayer() != null) {
                        setupWorld(mc);
                        ticks = 0;
                        phase = Phase.SETTLE;
                    }
                    break;
                case SETTLE:
                    if (mc.currentScreen != null) {
                        mc.displayGuiScreen(null);
                    }
                    if (++ticks > 80) {
                        index = 0;
                        startScene(mc);
                    }
                    break;
                case SCENE:
                    sceneTick(mc);
                    break;
                case DONE:
                    if (++ticks == 10) {
                        joinWriters();
                        log("done");
                        mc.shutdown();
                    }
                    break;
            }
        } catch (Exception ex) {
            LOG.error("Reference harness: failed in " + phase + " (scene " + (scene == null ? "-" : name(scene)) + ")", ex);
            phase = Phase.DONE;
            ticks = 0;
        }
    }

    private static JsonArray load() throws Exception {
        File file = new File(script);
        if (!file.isFile()) {
            LOG.error("Reference harness: no scene script at " + file);
            return null;
        }
        JsonObject root = new JsonParser().parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8))
                .getAsJsonObject();
        JsonArray list = root.getAsJsonArray("scenes");
        log(list.size() + " scenes from " + file);
        return list;
    }

    private static void createWorld(Minecraft mc) {
        mc.gameSettings.difficulty = EnumDifficulty.PEACEFUL;
        // Master volume 0 makes the sound manager skip a sound before the event; a near-silent gain keeps the log
        // honest without making noise on the user's desktop.
        mc.gameSettings.setSoundLevel(net.minecraft.client.audio.SoundCategory.MASTER, 0.001F);
        mc.gameSettings.pauseOnLostFocus = false;
        WorldSettings settings = new WorldSettings(1L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT);
        settings.enableCommands();
        settings.func_82750_a("2;7,2x3,2;1;");   // bedrock, two dirt, grass; plains; no villages or other structures
        mc.launchIntegratedServer("harness", "harness", settings);
        log("creating the world");
    }

    private static void setupWorld(Minecraft mc) {
        SERVER.add(() -> {
            WorldServer world = MinecraftServer.getServer().worldServers[0];
            world.getGameRules().setOrCreateGameRule("doDaylightCycle", "false");
            world.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
            world.setWorldTime(6000L);
            WorldInfo info = world.getWorldInfo();
            info.setRaining(false);
            info.setThundering(false);
            info.setRainTime(1000000);
            info.setThunderTime(1000000);
            EntityPlayerMP p = serverPlayer();
            if (p != null) {
                p.capabilities.isFlying = true;
                p.sendPlayerAbilities();
                p.playerNetServerHandler.setPlayerLocation(X, Y, Z, 0.0F, 0.0F);
            }
        });
        mc.gameSettings.pauseOnLostFocus = false;
        log("world ready");
    }

    static String name(JsonObject s) {
        return s.get("name").getAsString();
    }

    private static float f(JsonObject o, String key, float def) {
        return o.has(key) ? o.get(key).getAsFloat() : def;
    }

    private static void startScene(final Minecraft mc) {
        holdingUse = false;
        net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), false);
        if (mc.thePlayer.isUsingItem()) {
            mc.playerController.onStoppedUsingItem(mc.thePlayer);
        }
        if (index >= scenes.size()) {
            phase = Phase.DONE;
            ticks = 0;
            removeClientEntities(mc);
            return;
        }
        scene = scenes.get(index).getAsJsonObject();
        ticks = 0;
        recorder = scene.has("record") ? new Recorder(name(scene), scene.getAsJsonObject("record"),
                scene.has("sync") ? scene.getAsJsonArray("sync") : null) : null;
        captureNext = false;
        mc.effectRenderer.clearEffects(mc.theWorld);   // nothing carried over from the last scene
        phase = Phase.SCENE;
        final JsonObject loadout = scene.has("player") ? scene.getAsJsonObject("player") : new JsonObject();
        final float yaw = f(loadout, "yaw", 0.0F);
        final float pitch = f(loadout, "pitch", 0.0F);
        final JsonObject sceneNow = scene;
        // Player: dress on the server (the client gets it the normal way), then the scene's commands as that player.
        SERVER.add(() -> {
            EntityPlayerMP p = serverPlayer();
            if (p == null) {
                return;
            }
            p.playerNetServerHandler.setPlayerLocation(X, Y, Z, yaw, pitch);
            dress(p, loadout, true);
            p.inventoryContainer.detectAndSendChanges();
            if (sceneNow.has("commands")) {
                for (JsonElement c : sceneNow.getAsJsonArray("commands")) {
                    MinecraftServer.getServer().getCommandManager().executeCommand(p, c.getAsString());
                }
            }
        });
        mc.thePlayer.setPositionAndRotation(X, Y + mc.thePlayer.yOffset, Z, yaw, pitch);
        mc.thePlayer.rotationYawHead = yaw;
        mc.thePlayer.prevRotationYawHead = yaw;
        mc.thePlayer.renderYawOffset = yaw;
        mc.thePlayer.prevRenderYawOffset = yaw;
        mc.thePlayer.prevRotationYaw = yaw;
        mc.thePlayer.prevRotationPitch = pitch;
        String camera = scene.has("camera") ? scene.get("camera").getAsString() : "first";
        mc.gameSettings.thirdPersonView = "third_back".equals(camera) ? 1 : "third_front".equals(camera) ? 2 : 0;

        removeClientEntities(mc);
        double lookX = -Math.sin(Math.toRadians(yaw)), lookZ = Math.cos(Math.toRadians(yaw));
        double rightX = -Math.sin(Math.toRadians(yaw + 90.0F)), rightZ = Math.cos(Math.toRadians(yaw + 90.0F));
        // Dummy: a client-side player standing in front of the camera, for side and front views of a pose.
        if (scene.has("dummy")) {
            JsonObject d = scene.getAsJsonObject("dummy");
            dummy = new EntityOtherPlayerMP(mc.theWorld, new GameProfile(
                    UUID.nameUUIDFromBytes("harness-dummy".getBytes(StandardCharsets.UTF_8)), "Dummy"));
            double dist = d.has("distance") ? d.get("distance").getAsDouble() : 2.6;
            float dyaw = yaw + 180.0F + f(d, "turn", 0.0F);
            place(dummy, X + lookX * dist, Y + dummy.yOffset, Z + lookZ * dist, dyaw, f(d, "pitch", 0.0F));
            dress(dummy, d, false);
            mc.theWorld.addEntityToWorld(nextClientId--, dummy);
        }
        // Entities: client-side mobs of any type in front of the camera ("side" shifts them to the camera's right).
        if (scene.has("entities")) {
            for (JsonElement el : scene.getAsJsonArray("entities")) {
                JsonObject d = el.getAsJsonObject();
                String type = d.get("type").getAsString();
                Entity e = createEntity(type, mc);
                if (e == null) {
                    LOG.error("Reference harness: scene " + name(scene) + ": can't create " + type);
                    continue;
                }
                double dist = d.has("distance") ? d.get("distance").getAsDouble() : 3.0;
                double side = d.has("side") ? d.get("side").getAsDouble() : 0.0;
                float eyaw = yaw + 180.0F + f(d, "turn", 0.0F);
                place(e, X + lookX * dist + rightX * side, Y + e.yOffset + (d.has("dy") ? d.get("dy").getAsDouble() : 0.0), Z + lookZ * dist + rightZ * side, eyaw, 0.0F);
                if (e instanceof net.minecraft.entity.EntityLiving && d.has("spawn") && d.get("spawn").getAsBoolean()) {
                    // The mob's own spawn finalisation (onSpawnWithEgg): equipment, titles, random variants.
                    ((net.minecraft.entity.EntityLiving) e).onSpawnWithEgg(null);
                }
                if (e instanceof EntityLivingBase && d.has("mainhand")) {
                    ((EntityLivingBase) e).setCurrentItemOrArmor(0, stack(d.get("mainhand")));
                }
                if (e instanceof EntityLivingBase) {
                    String[] armour = {"feet", "legs", "chest", "head"};   // equipment slots 1-4
                    for (int s = 0; s < armour.length; s++) {
                        if (d.has(armour[s])) {
                            ((EntityLivingBase) e).setCurrentItemOrArmor(s + 1, stack(d.get(armour[s])));
                        }
                    }
                }
                if (d.has("nbt")) {
                    // Merge the given tags over the entity's own save data (position and angles stay as placed).
                    try {
                        net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
                        e.writeToNBT(tag);
                        net.minecraft.nbt.NBTTagCompound extra =
                                (net.minecraft.nbt.NBTTagCompound) JsonToNBT.func_150315_a(d.get("nbt").getAsString());
                        for (Object k : extra.func_150296_c()) {
                            tag.setTag((String) k, extra.getTag((String) k));
                        }
                        e.readFromNBT(tag);
                    } catch (Exception ex) {
                        LOG.error("Reference harness: scene " + name(scene) + ": bad entity nbt: " + ex);
                    }
                }
                mc.theWorld.addEntityToWorld(nextClientId--, e);
                MOBS.add(e);
                if (d.has("walk") && e instanceof EntityLivingBase) {
                    WALKERS.put(e, d.get("walk").getAsFloat());
                }
            }
        }
        log("scene " + (index + 1) + " (" + name(scene) + ")");
    }

    private static Entity createEntity(String type, Minecraft mc) {
        // "modid:Name" -> FML's "modid.Name"; vanilla names ("Zombie") as they are.
        Entity e = EntityList.createEntityByName(type.replace(':', '.'), mc.theWorld);
        if (e == null && type.contains(":")) {
            e = EntityList.createEntityByName(type.substring(type.indexOf(':') + 1), mc.theWorld);
        }
        return e;
    }

    private static void place(Entity e, double x, double y, double z, float yaw, float pitch) {
        e.setLocationAndAngles(x, y, z, yaw, pitch);
        e.prevPosX = e.lastTickPosX = x;
        e.prevPosY = e.lastTickPosY = y;
        e.prevPosZ = e.lastTickPosZ = z;
        e.prevRotationYaw = yaw;
        e.prevRotationPitch = pitch;
        if (e instanceof EntityLivingBase) {
            EntityLivingBase l = (EntityLivingBase) e;
            l.rotationYawHead = l.prevRotationYawHead = yaw;
            l.renderYawOffset = l.prevRenderYawOffset = yaw;
        }
    }

    private static void removeClientEntities(Minecraft mc) {
        if (dummy != null) {
            mc.theWorld.removeEntityFromWorld(dummy.getEntityId());
            dummy = null;
        }
        for (Entity e : MOBS) {
            mc.theWorld.removeEntityFromWorld(e.getEntityId());
        }
        MOBS.clear();
        WALKERS.clear();
    }

    /** Main hand, armour and (server player only) Baubles slots from a loadout. 1.7.10 has no off hand. */
    private static void dress(EntityPlayer p, JsonObject loadout, boolean baubles) {
        for (int i = 0; i < p.inventory.mainInventory.length; i++) {
            p.inventory.mainInventory[i] = null;
        }
        for (int i = 0; i < p.inventory.armorInventory.length; i++) {
            p.inventory.armorInventory[i] = null;
        }
        p.inventory.currentItem = 0;
        if (loadout.has("mainhand")) {
            p.inventory.mainInventory[0] = stack(loadout.get("mainhand"));
        }
        if (loadout.has("slots")) {   // {"1": id, "2": id}: other hotbar slots, for scenes that switch with select_slot
            for (Map.Entry<String, JsonElement> en : loadout.getAsJsonObject("slots").entrySet()) {
                p.inventory.mainInventory[Integer.parseInt(en.getKey())] = stack(en.getValue());
            }
        }
        String[] slots = {"feet", "legs", "chest", "head"};   // armorInventory order
        for (int i = 0; i < slots.length; i++) {
            if (loadout.has(slots[i])) {
                p.inventory.armorInventory[i] = stack(loadout.get(slots[i]));
            }
        }
        if (baubles) {
            IInventory inv = baublesOf(p);
            if (inv != null) {
                for (int i = 0; i < inv.getSizeInventory(); i++) {
                    inv.setInventorySlotContents(i, null);
                }
                if (loadout.has("baubles")) {
                    // {"amulet": id, "ring": id, "ring2": id, "belt": id} or [amulet, ring, ring, belt]
                    JsonElement b = loadout.get("baubles");
                    if (b.isJsonArray()) {
                        for (int i = 0; i < b.getAsJsonArray().size() && i < inv.getSizeInventory(); i++) {
                            inv.setInventorySlotContents(i, stack(b.getAsJsonArray().get(i)));
                        }
                    } else {
                        String[] names = {"amulet", "ring", "ring2", "belt"};
                        for (Map.Entry<String, JsonElement> en : b.getAsJsonObject().entrySet()) {
                            int slot = java.util.Arrays.asList(names).indexOf(en.getKey());
                            if (slot < 0) {
                                LOG.error("Reference harness: unknown bauble slot " + en.getKey());
                            } else {
                                inv.setInventorySlotContents(slot, stack(en.getValue()));
                            }
                        }
                    }
                }
            }
        }
    }

    private static IInventory baublesOf(EntityPlayer p) {
        try {
            Class<?> handler = Class.forName("baubles.common.lib.PlayerHandler");
            Method m = handler.getMethod("getPlayerBaubles", EntityPlayer.class);
            return (IInventory) m.invoke(null, p);
        } catch (Exception e) {
            return null;
        }
    }

    /** "modid:name", "modid:name@meta", or {"item": "...", "nbt": "{json nbt}"}. */
    static ItemStack stack(JsonElement json) {
        JsonObject obj = json.isJsonObject() ? json.getAsJsonObject() : null;
        String id = obj != null ? obj.get("item").getAsString() : json.getAsString();
        if (id.isEmpty()) {
            return null;
        }
        int meta = 0;
        int at = id.lastIndexOf('@');
        if (at > 0) {
            meta = Integer.parseInt(id.substring(at + 1));
            id = id.substring(0, at);
        }
        Item item = (Item) Item.itemRegistry.getObject(id);
        if (item == null) {
            LOG.error("Reference harness: unknown item " + id);
            return null;
        }
        ItemStack stack = new ItemStack(item, 1, meta);
        if (obj != null && obj.has("nbt")) {
            try {
                NBTBase tag = JsonToNBT.func_150315_a(obj.get("nbt").getAsString());
                stack.setTagCompound((NBTTagCompound) tag);
            } catch (Exception e) {
                LOG.error("Reference harness: bad nbt for " + id + ": " + e);
            }
        }
        return stack;
    }

    private static void sceneTick(Minecraft mc) {
        ticks++;
        if (scene.has("hud") && scene.get("hud").getAsBoolean()) {
            // Some mods draw their overlay only while the game "has focus"; don't grab the user's mouse for it.
            mc.inGameHasFocus = true;
        }
        for (Map.Entry<Entity, Float> w : WALKERS.entrySet()) {
            EntityLivingBase l = (EntityLivingBase) w.getKey();
            l.prevLimbSwingAmount = l.limbSwingAmount;
            l.limbSwingAmount = w.getValue();
            l.limbSwing += w.getValue();
        }
        if (recorder != null && recorder.due(ticks)) {
            recorder.pendingTick = ticks;
            captureNext = true;   // read on the render thread, at the end of this tick's frame
        }
        if (scene.has("actions")) {
            for (JsonElement el : scene.getAsJsonArray("actions")) {
                JsonObject a = el.getAsJsonObject();
                if ((a.has("at") ? a.get("at").getAsInt() : 1) == ticks) {
                    if ("command".equals(a.get("type").getAsString())) {
                        // {"at": N, "type": "command", "command": "/..."}: a server command later in the scene.
                        final String cmd = a.get("command").getAsString();
                        SERVER.add(() -> {
                            EntityPlayerMP p = serverPlayer();
                            if (p != null) {
                                MinecraftServer.getServer().getCommandManager().executeCommand(p, cmd);
                            }
                        });
                        continue;
                    }
                    boolean onDummy = a.has("target") && "dummy".equals(a.get("target").getAsString());
                    action(mc, a.get("type").getAsString(), onDummy ? dummy : mc.thePlayer,
                            a.has("slot") ? a.get("slot").getAsInt() : 0);
                }
            }
        }
        int wait = scene.has("wait") ? scene.get("wait").getAsInt() : 20;
        if (ticks == wait) {
            String file = name(scene) + ".png";
            ScreenShotHelper.saveScreenshot(mc.mcDataDir, file, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            log("saved screenshots/" + file + " (" + mc.displayWidth + "x" + mc.displayHeight + ")");
        }
        int end = recorder == null ? wait : Math.max(wait, recorder.lastTick());
        if (ticks > end + 2) {
            if (recorder != null) {
                log("recorded " + recorder.images.size() + " of " + recorder.frames + " frames of " + name(scene));
                WRITERS.add(recorder.write(new File(mc.mcDataDir, "screenshots")));
                recorder = null;
            }
            index++;
            startScene(mc);
        }
    }

    private static void action(Minecraft mc, String type, EntityPlayer target, int slotArg) {
        if (target == null) {
            LOG.error("Reference harness: scene " + name(scene) + ": action " + type + " has no target");
            return;
        }
        boolean local = target == mc.thePlayer;
        if ("swing".equals(type)) {
            target.swingItem();
        } else if ("use_hold".equals(type)) {
            ItemStack held = target.getHeldItem();
            if (local) {
                // As a right click: the client starts using the item and tells the server; holding the use key keeps
                // the client from stopping it the next tick.
                holdingUse = true;
                net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), true);
                if (held != null) {
                    mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, held);
                }
            } else if (held != null) {
                target.setItemInUse(held, held.getMaxItemUseDuration());
                target.setEating(true);
            }
        } else if ("select_slot".equals(type)) {
            if (local) {
                mc.thePlayer.inventory.currentItem = Math.max(0, Math.min(8, slotArg));
            }
        } else if ("use_release".equals(type)) {
            if (local) {
                holdingUse = false;
                net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), false);
                if (mc.thePlayer.isUsingItem()) {
                    mc.playerController.onStoppedUsingItem(mc.thePlayer);
                }
            } else {
                target.setEating(false);
                target.clearItemInUse();
            }
        } else {
            LOG.error("Reference harness: scene " + name(scene) + ": unknown action " + type);
        }
    }

    private static void joinWriters() {
        for (Thread t : WRITERS) {
            try {
                t.join(60000L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        WRITERS.clear();
    }

    @SubscribeEvent
    public void renderTick(TickEvent.RenderTickEvent e) {
        if (e.phase == TickEvent.Phase.END && captureNext && recorder != null) {
            captureNext = false;
            try {
                recorder.capture(Minecraft.getMinecraft());
            } catch (Exception ex) {
                LOG.error("Reference harness: capture failed", ex);
            }
        }
    }

    static boolean active() {
        return phase == Phase.SCENE || phase == Phase.SETTLE;
    }

    @SubscribeEvent
    public void hideHud(RenderGameOverlayEvent.Pre e) {
        if (e.type == RenderGameOverlayEvent.ElementType.ALL && active()
                && !(scene != null && scene.has("hud") && scene.get("hud").getAsBoolean())) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void hideNames(RenderLivingEvent.Specials.Pre e) {
        if (active()) {
            e.setCanceled(true);
        }
    }
}

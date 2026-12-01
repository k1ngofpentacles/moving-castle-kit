package com.example.referenceharness;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * A scene's animation recording: {@code "record": {"start": 5, "frames": 24, "every": 1, "scale": 0.5}}. Frames are read
 * from the framebuffer on the render thread (like the screenshot), scaled at once and kept in memory; {@link #write}
 * then makes the GIF, the contact sheet and the frame PNGs on its own thread.
 */
final class Recorder {
    static final int MAX_FRAMES = 120;
    static final int STRIP_W = 240, STRIP_H = 135, STRIP_COLUMNS = 6, GUTTER = 2;
    static final int GUTTER_RGB = 0x101010;

    final String name;
    final int start, frames, every;
    final float scale;
    final List<BufferedImage> images = new ArrayList<BufferedImage>();
    /** Scene tick of each captured frame (parallel to images), and the tick of the capture now requested. */
    final List<Integer> captureTicks = new ArrayList<Integer>();
    int pendingTick;
    /** Sound starts and markers of the scene: {tick, id, source, volume, pitch, distance} / {tick, name}. */
    final List<JsonObject> sounds = Collections.synchronizedList(new ArrayList<JsonObject>());
    final List<JsonObject> markers = Collections.synchronizedList(new ArrayList<JsonObject>());
    /** The scene's "sync" checks, and the results (filled when written). */
    final JsonArray syncSpec;
    final JsonArray syncResults = new JsonArray();
    static final int ORANGE = 0xFF8C00, CYAN = 0x00FFFF, BAR_PX = 6;

    Recorder(String name, JsonObject r, JsonArray syncSpec) {
        this.syncSpec = syncSpec == null ? new JsonArray() : syncSpec;
        this.name = name;
        this.start = r.has("start") ? Math.max(1, r.get("start").getAsInt()) : 1;   // scene ticks count from 1
        this.frames = Math.min(MAX_FRAMES, Math.max(1, r.has("frames") ? r.get("frames").getAsInt() : 24));
        this.every = Math.max(1, r.has("every") ? r.get("every").getAsInt() : 1);
        float s = r.has("scale") ? r.get("scale").getAsFloat() : 0.5F;
        this.scale = Math.min(1.0F, Math.max(0.05F, s));
    }

    int lastTick() {
        return start + (frames - 1) * every;
    }

    boolean due(int tick) {
        return tick >= start && (tick - start) % every == 0 && (tick - start) / every < frames;
    }

    /** Render thread: read the framebuffer as the screenshot does, scale it, keep it. */
    void capture(Minecraft mc) {
        Framebuffer fb = mc.getFramebuffer();
        boolean useFb = OpenGlHelper.isFramebufferEnabled();
        int texW = useFb ? fb.framebufferTextureWidth : mc.displayWidth;
        int texH = useFb ? fb.framebufferTextureHeight : mc.displayHeight;
        int w = useFb ? fb.framebufferWidth : mc.displayWidth;
        int h = useFb ? fb.framebufferHeight : mc.displayHeight;
        IntBuffer buf = BufferUtils.createIntBuffer(texW * texH);
        int[] px = new int[texW * texH];
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        if (useFb) {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, fb.framebufferTexture);
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, 32993 /* GL_BGRA */, 33639 /* GL_UNSIGNED_INT_8_8_8_8_REV */, buf);
        } else {
            GL11.glReadPixels(0, 0, texW, texH, 32993, 33639, buf);
        }
        buf.get(px);
        // GL rows run bottom to top; the image's row y is GL row (h - 1 - y).
        BufferedImage full = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            int src = (h - 1 - y) * texW;
            for (int x = 0; x < w; x++) {
                full.setRGB(x, y, px[src + x] & 0xFFFFFF);
            }
        }
        images.add(scaleBox(full, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale))));
        captureTicks.add(pendingTick);
    }

    void addSound(int tick, String id, String source, float volume, float pitch, double distance) {
        JsonObject o = new JsonObject();
        o.addProperty("tick", tick);
        o.addProperty("id", id);
        o.addProperty("source", source);
        o.addProperty("volume", round(volume));
        o.addProperty("pitch", round(pitch));
        o.addProperty("distance", round(distance));
        sounds.add(o);
    }

    void addMarker(int tick, String markerName) {
        JsonObject o = new JsonObject();
        o.addProperty("tick", tick);
        o.addProperty("name", markerName);
        markers.add(o);
    }

    private static double round(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    /** Index of the captured frame an event at {@code tick} first shows in, or -1 (before start, after the last frame). */
    int frameFor(int tick) {
        for (int i = 0; i < captureTicks.size(); i++) {
            if (captureTicks.get(i) >= tick) {
                return tick >= start ? i : -1;
            }
        }
        return -1;
    }

    /** Sound id contains the check's substring: offsets in ticks (sound minus marker), nearest sound per marker. */
    private void runSync() {
        for (JsonElement el : syncSpec) {
            JsonObject c = el.getAsJsonObject();
            String marker = c.get("marker").getAsString(), sound = c.get("sound").getAsString();
            int tol = c.has("tolerance") ? c.get("tolerance").getAsInt() : 1;
            List<JsonObject> ms = new ArrayList<JsonObject>(), ss = new ArrayList<JsonObject>();
            synchronized (markers) {
                for (JsonObject m : markers) {
                    if (m.get("name").getAsString().equals(marker)) {
                        ms.add(m);
                    }
                }
            }
            synchronized (sounds) {
                for (JsonObject s : sounds) {
                    if (s.get("id").getAsString().contains(sound)) {
                        ss.add(s);
                    }
                }
            }
            JsonArray offsets = new JsonArray();
            Set<Integer> used = new HashSet<Integer>();
            int unmatchedMarkers = 0, maxAbs = 0;
            for (JsonObject m : ms) {
                int mt = m.get("tick").getAsInt(), best = -1;
                for (int i = 0; i < ss.size(); i++) {
                    if (best < 0 || Math.abs(ss.get(i).get("tick").getAsInt() - mt)
                            < Math.abs(ss.get(best).get("tick").getAsInt() - mt)) {
                        best = i;
                    }
                }
                if (best < 0) {
                    unmatchedMarkers++;
                    continue;
                }
                used.add(best);
                int off = ss.get(best).get("tick").getAsInt() - mt;
                offsets.add(new com.google.gson.JsonPrimitive(off));
                maxAbs = Math.max(maxAbs, Math.abs(off));
            }
            int unmatchedSounds = ss.size() - used.size();
            String status = ms.isEmpty() ? "NO MARKERS"
                    : (unmatchedMarkers == 0 && unmatchedSounds == 0 && maxAbs <= tol) ? "PASS" : "FAIL";
            JsonObject r = new JsonObject();
            r.addProperty("marker", marker);
            r.addProperty("sound", sound);
            r.addProperty("tolerance", tol);
            r.addProperty("markers", ms.size());
            r.addProperty("sounds", ss.size());
            r.add("offsets", offsets);
            r.addProperty("max_abs_offset", maxAbs);
            r.addProperty("unmatched_markers", unmatchedMarkers);
            r.addProperty("unmatched_sounds", unmatchedSounds);
            r.addProperty("pass", "PASS".equals(status));
            r.addProperty("status", status);
            syncResults.add(r);
        }
    }

    private void writeSounds(File dir) throws Exception {
        runSync();
        JsonObject root = new JsonObject();
        root.addProperty("tick_ms", 50);
        JsonObject rec = new JsonObject();
        rec.addProperty("start", start);
        rec.addProperty("frames", frames);
        rec.addProperty("every", every);
        rec.addProperty("scale", scale);
        rec.addProperty("captured", captureTicks.size());
        root.add("record", rec);
        JsonArray list = new JsonArray();
        synchronized (sounds) {
            for (JsonObject s : sounds) {
                JsonObject o = new JsonObject();
                o.add("tick", s.get("tick"));
                o.addProperty("frame", frameFor(s.get("tick").getAsInt()));
                for (String k : new String[] {"id", "source", "volume", "pitch", "distance"}) {
                    o.add(k, s.get(k));
                }
                list.add(o);
            }
        }
        root.add("sounds", list);
        JsonArray ml = new JsonArray();
        synchronized (markers) {
            for (JsonObject m : markers) {
                JsonObject o = new JsonObject();
                o.add("tick", m.get("tick"));
                o.addProperty("frame", frameFor(m.get("tick").getAsInt()));
                o.add("name", m.get("name"));
                ml.add(o);
            }
        }
        root.add("markers", ml);
        root.add("sync", syncResults);
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        Writer w = new OutputStreamWriter(Files.newOutputStream(new File(dir, name + "_sounds.json").toPath()),
                StandardCharsets.UTF_8);
        try {
            gson.toJson(root, w);
        } finally {
            w.close();
        }
        ReferenceHarness.log("saved screenshots/" + name + "_sounds.json (" + list.size() + " sounds, " + ml.size()
                + " markers)");
    }

    /** Frame indexes (in the list) that carry an event, for the strip and GIF bars. */
    private Set<Integer> frameSet(List<JsonObject> events) {
        Set<Integer> set = new HashSet<Integer>();
        synchronized (events) {
            for (JsonObject e : events) {
                int f = frameFor(e.get("tick").getAsInt());
                if (f >= 0) {
                    set.add(f);
                }
            }
        }
        return set;
    }

    /** Orange bar across the top for a sound start, cyan across the bottom for a marker; {@code px} thick. */
    private static BufferedImage withBars(BufferedImage src, boolean sound, boolean marker, int px) {
        if (!sound && !marker) {
            return src;
        }
        BufferedImage img = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.drawImage(src, 0, 0, null);
        if (sound) {
            g.setColor(new java.awt.Color(ORANGE));
            g.fillRect(0, 0, img.getWidth(), px);
        }
        if (marker) {
            g.setColor(new java.awt.Color(CYAN));
            g.fillRect(0, img.getHeight() - px, img.getWidth(), px);
        }
        g.dispose();
        return img;
    }

    /** Box-filter downscale (area average): clear small frames without ringing. */
    static BufferedImage scaleBox(BufferedImage src, int dw, int dh) {
        int sw = src.getWidth(), sh = src.getHeight();
        if (sw == dw && sh == dh) {
            return src;
        }
        int[] in = src.getRGB(0, 0, sw, sh, null, 0, sw);
        int[] out = new int[dw * dh];
        for (int y = 0; y < dh; y++) {
            int y0 = y * sh / dh, y1 = Math.max(y0 + 1, (y + 1) * sh / dh);
            for (int x = 0; x < dw; x++) {
                int x0 = x * sw / dw, x1 = Math.max(x0 + 1, (x + 1) * sw / dw);
                long r = 0, g = 0, b = 0;
                int n = 0;
                for (int yy = y0; yy < y1; yy++) {
                    for (int xx = x0; xx < x1; xx++) {
                        int p = in[yy * sw + xx];
                        r += (p >> 16) & 255;
                        g += (p >> 8) & 255;
                        b += p & 255;
                        n++;
                    }
                }
                out[y * dw + x] = ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
            }
        }
        BufferedImage img = new BufferedImage(dw, dh, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, dw, dh, out, 0, dw);
        return img;
    }

    /** Starts a (non-daemon) thread writing the three outputs into {@code dir}; the caller joins it before quitting. */
    Thread write(final File dir) {
        final List<BufferedImage> frames = new ArrayList<BufferedImage>(images);
        Thread t = new Thread("harness-record-" + name) {
            @Override
            public void run() {
                try {
                    writeAll(dir, frames);
                } catch (Throwable e) {
                    ReferenceHarness.LOG.error("Reference harness: writing the recording of " + name + " failed", e);
                }
            }
        };
        t.start();
        return t;
    }

    private void writeAll(File dir, List<BufferedImage> list) throws Exception {
        dir.mkdirs();
        writeSounds(dir);
        if (list.isEmpty()) {
            ReferenceHarness.log("recording " + name + ": no frames captured");
            return;
        }
        dir.mkdirs();
        File framesDir = new File(dir, name + "_frames");
        framesDir.mkdirs();
        for (int i = 0; i < list.size(); i++) {
            ImageIO.write(list.get(i), "png", new File(framesDir, String.format("%03d.png", i)));
        }
        Set<Integer> soundFrames = frameSet(sounds), markerFrames = frameSet(markers);
        writeStrip(new File(dir, name + "_strip.png"), list, soundFrames, markerFrames);
        List<BufferedImage> barred = new ArrayList<BufferedImage>();
        for (int i = 0; i < list.size(); i++) {
            BufferedImage f = list.get(i);
            barred.add(withBars(f, soundFrames.contains(i), markerFrames.contains(i),
                    Math.max(1, Math.round(BAR_PX * f.getWidth() / (float) STRIP_W))));
        }
        writeGif(new File(dir, name + ".gif"), barred, every * 5);
        ReferenceHarness.log("saved screenshots/" + name + ".gif, " + name + "_strip.png and " + name + "_frames/ ("
                + list.size() + " frames, " + list.get(0).getWidth() + "x" + list.get(0).getHeight() + ")");
    }

    private static void writeStrip(File file, List<BufferedImage> list, Set<Integer> soundFrames,
                                   Set<Integer> markerFrames) throws Exception {
        int n = list.size();
        int cols = Math.min(STRIP_COLUMNS, n);
        int rows = (n + STRIP_COLUMNS - 1) / STRIP_COLUMNS;
        int w = GUTTER + cols * (STRIP_W + GUTTER), h = GUTTER + rows * (STRIP_H + GUTTER);
        BufferedImage sheet = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = sheet.createGraphics();
        g.setColor(new java.awt.Color(GUTTER_RGB));
        g.fillRect(0, 0, w, h);
        for (int i = 0; i < n; i++) {
            BufferedImage cell = withBars(scaleBox(list.get(i), STRIP_W, STRIP_H), soundFrames.contains(i),
                    markerFrames.contains(i), BAR_PX);
            g.drawImage(cell, GUTTER + (i % STRIP_COLUMNS) * (STRIP_W + GUTTER),
                    GUTTER + (i / STRIP_COLUMNS) * (STRIP_H + GUTTER), null);
        }
        g.dispose();
        ImageIO.write(sheet, "png", file);
    }

    private static void writeGif(File file, List<BufferedImage> list, int delayCentis) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        ImageOutputStream out = ImageIO.createImageOutputStream(file);
        try {
            writer.setOutput(out);
            writer.prepareWriteSequence(null);
            for (int i = 0; i < list.size(); i++) {
                BufferedImage img = list.get(i);
                ImageWriteParam param = writer.getDefaultWriteParam();
                IIOMetadata meta = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(img), param);
                String format = meta.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) meta.getAsTree(format);
                IIOMetadataNode gce = node(root, "GraphicControlExtension");
                gce.setAttribute("disposalMethod", "none");
                gce.setAttribute("userInputFlag", "FALSE");
                gce.setAttribute("transparentColorFlag", "FALSE");
                gce.setAttribute("delayTime", Integer.toString(delayCentis));
                gce.setAttribute("transparentColorIndex", "0");
                if (i == 0) {
                    IIOMetadataNode apps = node(root, "ApplicationExtensions");
                    IIOMetadataNode app = new IIOMetadataNode("ApplicationExtension");
                    app.setAttribute("applicationID", "NETSCAPE");
                    app.setAttribute("authenticationCode", "2.0");
                    app.setUserObject(new byte[] {1, 0, 0});   // sub-block 1, loop count 0 = forever
                    apps.appendChild(app);
                }
                meta.setFromTree(format, root);
                writer.writeToSequence(new IIOImage(img, null, meta), param);
            }
            writer.endWriteSequence();
        } finally {
            out.close();
            writer.dispose();
        }
    }

    private static IIOMetadataNode node(IIOMetadataNode root, String name) {
        for (int i = 0; i < root.getLength(); i++) {
            if (root.item(i).getNodeName().equalsIgnoreCase(name)) {
                return (IIOMetadataNode) root.item(i);
            }
        }
        IIOMetadataNode n = new IIOMetadataNode(name);
        root.appendChild(n);
        return n;
    }
}

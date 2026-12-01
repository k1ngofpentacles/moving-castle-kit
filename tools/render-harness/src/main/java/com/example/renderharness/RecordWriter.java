package com.example.renderharness;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

/** Writes a recording's three outputs: looping GIF, contact-sheet strip, and numbered frame PNGs. Runs off the render thread. */
final class RecordWriter {
    private static final int CELL_W = 240;
    private static final int CELL_H = 135;
    private static final int GUTTER = 2;
    private static final int PER_ROW = 6;

    private RecordWriter() {
    }

    private static final Color SOUND_BAR = new Color(0xFF8000);   // orange, top: a sound started in this frame
    private static final Color MARKER_BAR = new Color(0x00E0FF);  // cyan, bottom: an animation marker in this frame
    private static final int BAR = 6;                             // px at cell size, scaled with the frame

    /** Copies of the frames with the sound (top, orange) and marker (bottom, cyan) bars drawn on. */
    private static List<BufferedImage> withBars(List<BufferedImage> frames, Set<Integer> soundFrames, Set<Integer> markerFrames) {
        List<BufferedImage> out = new java.util.ArrayList<>();
        for (int i = 0; i < frames.size(); i++) {
            BufferedImage src = frames.get(i);
            if (!soundFrames.contains(i) && !markerFrames.contains(i)) {
                out.add(src);
                continue;
            }
            BufferedImage copy = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = copy.createGraphics();
            g.drawImage(src, 0, 0, null);
            int h = Math.max(2, Math.round(BAR * src.getWidth() / (float) CELL_W));
            if (soundFrames.contains(i)) {
                g.setColor(SOUND_BAR);
                g.fillRect(0, 0, src.getWidth(), h);
            }
            if (markerFrames.contains(i)) {
                g.setColor(MARKER_BAR);
                g.fillRect(0, src.getHeight() - h, src.getWidth(), h);
            }
            g.dispose();
            out.add(copy);
        }
        return out;
    }

    static void write(Path dir, String name, List<BufferedImage> frames, int delayMs, Set<Integer> soundFrames,
            Set<Integer> markerFrames) throws IOException {
        Files.createDirectories(dir);
        Path frameDir = dir.resolve(name + "_frames");
        Files.createDirectories(frameDir);
        for (int i = 0; i < frames.size(); i++) {
            ImageIO.write(frames.get(i), "png", frameDir.resolve(String.format("%03d.png", i)).toFile());
        }
        List<BufferedImage> barred = withBars(frames, soundFrames, markerFrames);
        writeStrip(dir.resolve(name + "_strip.png"), barred);
        writeGif(dir.resolve(name + ".gif"), barred, delayMs);
    }

    private static void writeStrip(Path file, List<BufferedImage> frames) throws IOException {
        int rows = (frames.size() + PER_ROW - 1) / PER_ROW;
        int cols = Math.min(PER_ROW, frames.size());
        BufferedImage sheet = new BufferedImage(GUTTER + cols * (CELL_W + GUTTER), GUTTER + rows * (CELL_H + GUTTER),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x181818));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        for (int i = 0; i < frames.size(); i++) {
            int x = GUTTER + (i % PER_ROW) * (CELL_W + GUTTER);
            int y = GUTTER + (i / PER_ROW) * (CELL_H + GUTTER);
            g.drawImage(frames.get(i).getScaledInstance(CELL_W, CELL_H, java.awt.Image.SCALE_AREA_AVERAGING), x, y, null);
        }
        g.dispose();
        ImageIO.write(sheet, "png", file.toFile());
    }

    private static void writeGif(Path file, List<BufferedImage> frames, int delayMs) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        ImageTypeSpecifier type = ImageTypeSpecifier.createFromBufferedImageType(BufferedImage.TYPE_INT_RGB);
        try (ImageOutputStream out = ImageIO.createImageOutputStream(file.toFile())) {
            writer.setOutput(out);
            writer.prepareWriteSequence(null);
            for (int i = 0; i < frames.size(); i++) {
                IIOMetadata meta = writer.getDefaultImageMetadata(type, param);
                String format = meta.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) meta.getAsTree(format);
                IIOMetadataNode gce = node(root, "GraphicControlExtension");
                gce.setAttribute("disposalMethod", "none");
                gce.setAttribute("userInputFlag", "FALSE");
                gce.setAttribute("transparentColorFlag", "FALSE");
                gce.setAttribute("delayTime", Integer.toString(Math.max(2, delayMs / 10)));   // hundredths of a second
                gce.setAttribute("transparentColorIndex", "0");
                if (i == 0) {
                    IIOMetadataNode apps = node(root, "ApplicationExtensions");
                    IIOMetadataNode app = new IIOMetadataNode("ApplicationExtension");
                    app.setAttribute("applicationID", "NETSCAPE");
                    app.setAttribute("authenticationCode", "2.0");
                    app.setUserObject(new byte[]{1, 0, 0});   // loop forever
                    apps.appendChild(app);
                }
                meta.setFromTree(format, root);
                writer.writeToSequence(new IIOImage(frames.get(i), null, meta), param);
            }
            writer.endWriteSequence();
        } finally {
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

package chatutilities.ui;

import chatutilities.core.ChatUtilitiesCore;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.InputStream;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

/**
 * The mod's own pictures (16x16, textures/gui/art). Each one travels as a marker ItemStack, so it
 * fits wherever an item icon does; {@link #draw} tells them apart from real items. They fill their
 * whole square, unlike most items, so they are drawn a little smaller, centred in the item's place.
 */
public final class Art {
    /** Side of a picture inside the 16x16 place of an item. */
    public static final int SIZE = 14;
    /** The same in the smallest buttons (16x16 with their frame). */
    public static final int SMALL = 12;
    private static final int SRC = 16;

    private static final Map<String, ItemStack> STACKS = new HashMap<>();
    private static final Map<ItemStack, String> NAMES = new IdentityHashMap<>();
    /** Pixels of each picture; null when the file is missing. */
    private static final Map<String, int[]> PIXELS = new HashMap<>();
    /** Copies already resized, by "name/side in screen pixels". */
    private static final Map<String, Identifier> SIZED = new HashMap<>();

    private Art() {
    }

    /** Marker of one picture; always the same object for the same name. */
    public static ItemStack of(String name) {
        return STACKS.computeIfAbsent(name, n -> {
            ItemStack s = new ItemStack(Items.PAPER);
            NAMES.put(s, n);
            return s;
        });
    }

    /** Draws a picture or an item in the 16x16 place at x, y. */
    public static void draw(DrawContext c, ItemStack stack, int x, int y) {
        draw(c, stack, x, y, SIZE);
    }

    /** The same with another side for the pictures; items keep theirs. */
    public static void draw(DrawContext c, ItemStack stack, int x, int y, int side) {
        String name = NAMES.get(stack);
        if (name == null) {
            c.drawItem(stack, x, y);
            return;
        }
        Matrix4f m = c.getMatrices().peek().getPositionMatrix();
        float px = m.m00() * (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        int n = Math.round(side * px);
        if (n < 1) {
            return;
        }
        Identifier id = SIZED.computeIfAbsent(name + "/" + n, k -> resized(name, n));
        if (id == null) {
            c.drawItem(stack, x, y);
            return;
        }
        // On whole screen pixels, one texel per pixel, so it stays sharp at any scale.
        float off = (16 - side) / 2f;
        float left = (Math.round((m.m30() / m.m00() + x + off) * px)) / px - m.m30() / m.m00();
        float top = (Math.round((m.m31() / m.m00() + y + off) * px)) / px - m.m31() / m.m00();
        float s = n / px / SRC;
        c.getMatrices().push();
        c.getMatrices().translate(left, top, 0);
        c.getMatrices().scale(s, s, 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        c.drawTexture(id, 0, 0, 0, 0, SRC, SRC, SRC, SRC);
        RenderSystem.disableBlend();
        c.getMatrices().pop();
    }

    private static int[] pixels(String name) {
        return PIXELS.computeIfAbsent(name, k -> {
            Identifier id = Identifier.of(ChatUtilitiesCore.MOD_ID, "textures/gui/art/" + k + ".png");
            try (InputStream in = MinecraftClient.getInstance().getResourceManager().open(id);
                 NativeImage img = NativeImage.read(in)) {
                int[] out = new int[SRC * SRC];
                for (int i = 0; i < out.length; i++) {
                    out[i] = img.getColor(i % SRC, i / SRC);
                }
                return out;
            } catch (Exception e) {
                return null;
            }
        });
    }

    private static Identifier resized(String name, int n) {
        int[] src = pixels(name);
        if (src == null) {
            return null;
        }
        int[] px = resize(src, SRC, n);
        NativeImage img = new NativeImage(n, n, false);
        for (int i = 0; i < px.length; i++) {
            img.setColor(i % n, i / n, px[i]);
        }
        NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
        tex.setFilter(false, false);
        Identifier id = Identifier.of(ChatUtilitiesCore.MOD_ID, "art/" + name + "_" + n);
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, tex);
        return id;
    }

    /**
     * Square picture of side {@code from} at side {@code to}: each pixel is the average of the area
     * it covers, weighted by alpha, so no row comes out thicker than another. Alpha is the high byte.
     */
    static int[] resize(int[] src, int from, int to) {
        int[] out = new int[to * to];
        double step = (double) from / to;
        for (int y = 0; y < to; y++) {
            for (int x = 0; x < to; x++) {
                double a = 0;
                double[] rgb = new double[3];
                for (int sy = (int) (y * step); sy < from && sy < (y + 1) * step; sy++) {
                    double hy = Math.min(sy + 1, (y + 1) * step) - Math.max(sy, y * step);
                    for (int sx = (int) (x * step); sx < from && sx < (x + 1) * step; sx++) {
                        double w = hy * (Math.min(sx + 1, (x + 1) * step) - Math.max(sx, x * step));
                        int p = src[sy * from + sx];
                        double wa = w * (p >>> 24);
                        a += wa;
                        for (int k = 0; k < 3; k++) {
                            rgb[k] += wa * (p >> 8 * k & 0xFF);
                        }
                    }
                }
                if (a <= 1e-6) {
                    continue;
                }
                int v = (int) Math.round(Math.min(255, a / (step * step))) << 24;
                for (int k = 0; k < 3; k++) {
                    v |= (int) Math.round(Math.min(255, rgb[k] / a)) << 8 * k;
                }
                out[y * to + x] = v;
            }
        }
        return out;
    }
}

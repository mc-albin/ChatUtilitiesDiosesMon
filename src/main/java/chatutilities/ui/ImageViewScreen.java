package chatutilities.ui;

import chatutilities.core.events.EventImages;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * The picture of an event on the whole screen, in its full quality: the wheel zooms where the mouse
 * is, dragging moves it, a click zooms in or out, and Esc or a click outside goes back.
 */
public class ImageViewScreen extends Screen {
    private static final float MAX_ZOOM = 8f;
    private static final float CLICK_ZOOM = 2.5f;

    private final Screen parent;
    private final String url;
    private float zoom = 1f;
    /** Centre of the picture, from the middle of the screen. */
    private double panX;
    private double panY;
    private double downX;
    private double downY;
    private boolean down;
    private boolean moved;

    public ImageViewScreen(Screen parent, String url, String title) {
        super(Text.literal(title));
        this.parent = parent;
        this.url = url;
        EventImages.openLarge(url);
    }

    private EventImages.Picture picture() {
        EventImages.Picture big = EventImages.large(url);
        return big != null ? big : EventImages.get(url);
    }

    /** Size on screen with the current zoom: at 1 it fills the screen. */
    private float[] size(EventImages.Picture p) {
        float fit = Math.min((width - 16) / (float) p.w(), (height - 44) / (float) p.h()) * zoom;
        return new float[]{p.w() * fit, p.h() * fit};
    }

    private void zoomAt(double mx, double my, float to) {
        float next = Math.max(1f, Math.min(MAX_ZOOM, to));
        double ax = mx - width / 2.0;
        double ay = my - height / 2.0;
        // The point under the mouse stays under it.
        panX = ax - (ax - panX) * next / zoom;
        panY = ay - (ay - panY) * next / zoom;
        zoom = next;
        keepInside();
    }

    private void keepInside() {
        EventImages.Picture p = picture();
        if (p == null) {
            return;
        }
        float[] s = size(p);
        double limitX = Math.max(0, (s[0] - width) / 2 + 8);
        double limitY = Math.max(0, (s[1] - height) / 2 + 22);
        panX = Math.max(-limitX, Math.min(limitX, s[0] <= width ? 0 : panX));
        panY = Math.max(-limitY, Math.min(limitY, s[1] <= height ? 0 : panY));
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        c.fill(0, 0, width, height, 0xF0050608);
        EventImages.Picture p = picture();
        if (p != null) {
            float[] s = size(p);
            c.getMatrices().push();
            c.getMatrices().translate(width / 2.0 + panX - s[0] / 2, height / 2.0 + panY - s[1] / 2, 0);
            c.getMatrices().scale(s[0] / p.w(), s[1] / p.h(), 1f);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            c.drawTexture(p.id(), 0, 0, p.w(), p.h(), 0, 0, p.w(), p.h(), p.w(), p.h());
            c.getMatrices().pop();
        }
        String state = EventImages.large(url) != null ? "" : EventImages.largeFailed(url) ? "No se pudo cargar en grande" : "Cargando en grande…";
        c.fill(0, 0, width, 16, 0xB0000000);
        c.drawText(textRenderer, textRenderer.trimToWidth(title.getString(), width - 150), 6, 4, 0xFFFFFFFF, false);
        c.drawText(textRenderer, state, width - 22 - textRenderer.getWidth(state), 4, Theme.MUTED, false);
        boolean onClose = mouseX >= width - 18 && mouseY < 16;
        c.drawText(textRenderer, "✕", width - 12, 4, onClose ? Theme.DANGER : 0xFFFFFFFF, false);
        String help = "Rueda: acercar · Arrastrar: mover · Esc: volver";
        c.fill(0, height - 14, width, height, 0xB0000000);
        c.drawText(textRenderer, help, (width - textRenderer.getWidth(help)) / 2, height - 11, Theme.MUTED, false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) {
            return false;
        }
        if (mx >= width - 18 && my < 16) {
            close();
            return true;
        }
        down = true;
        moved = false;
        downX = mx;
        downY = my;
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!down || button != 0) {
            return false;
        }
        moved |= Math.abs(mx - downX) + Math.abs(my - downY) > 3;
        if (moved) {
            panX += dx;
            panY += dy;
            keepInside();
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (!down || button != 0) {
            return false;
        }
        down = false;
        if (moved) {
            return true;
        }
        EventImages.Picture p = picture();
        float[] s = p == null ? new float[2] : size(p);
        boolean on = Math.abs(mx - width / 2.0 - panX) <= s[0] / 2 && Math.abs(my - height / 2.0 - panY) <= s[1] / 2;
        if (!on) {
            close();
        } else {
            zoomAt(mx, my, zoom > 1.01f ? 1f : CLICK_ZOOM);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        zoomAt(mx, my, zoom * (float) Math.pow(1.25, vertical));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void removed() {
        EventImages.closeLarge();
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}

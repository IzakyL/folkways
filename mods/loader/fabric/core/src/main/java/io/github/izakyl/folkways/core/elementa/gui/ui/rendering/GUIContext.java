package io.github.izakyl.folkways.core.elementa.gui.ui.rendering;

import io.github.izakyl.folkways.core.elementa.gui.LDLibFonts;
import io.github.izakyl.folkways.core.elementa.gui.texture.IGuiTexture;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** One draw pass. Widget bounds, pointer and active clip are in the same logical coordinates. */
public final class GUIContext {
    public final GuiGraphics graphics;
    public final float mouseX;
    public final float mouseY;
    public final float partialTicks;
    public final Clips scissorStack = new Clips();
    public final Pose pose = new Pose();

    public GUIContext(GuiGraphics graphics, float mouseX, float mouseY, float partialTicks) {
        this.graphics = graphics;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.partialTicks = partialTicks;
    }

    public void drawText(Component text, float x, float y, int color, boolean shadow) {
        LDLibFonts.drawText(graphics, LDLibFonts.font(), text, x, y, color, shadow);
    }

    public void drawText(FormattedCharSequence text, float x, float y, int color, boolean shadow) {
        LDLibFonts.drawText(graphics, LDLibFonts.font(), text, x, y, color, shadow);
    }

    public void drawTexture(IGuiTexture texture, float x, float y, float width, float height) {
        if (texture != null && width > 0 && height > 0) {
            texture.draw(this, x, y, width, height);
        }
    }

    public void enableScissor(float x, float y, float width, float height) {
        Clip clip = new Clip(scissorStack.top(), x, y, width, height);
        graphics.enableScissor((int) Math.floor(clip.left), (int) Math.floor(clip.up),
            (int) Math.ceil(clip.right), (int) Math.ceil(clip.down));
        scissorStack.clips.push(clip);
    }

    public void disableScissor() {
        scissorStack.clips.pop();
        graphics.disableScissor();
    }

    public static final class Clips {
        private final Deque<Clip> clips = new ArrayDeque<>();

        public boolean isEmpty() {
            return clips.isEmpty();
        }

        public Clip top() {
            return clips.peek();
        }
    }

    public static final class Clip {
        public final float left;
        public final float up;
        public final float right;
        public final float down;

        private Clip(Clip parent, float x, float y, float width, float height) {
            left = parent == null ? x : Math.max(parent.left, x);
            up = parent == null ? y : Math.max(parent.up, y);
            right = Math.max(left, parent == null ? x + width : Math.min(parent.right, x + width));
            down = Math.max(up, parent == null ? y + height : Math.min(parent.down, y + height));
        }
    }

    /** Older games use a 3-D pose stack, newer ones an affine 2-D stack. */
    public final class Pose {
        public void pushPose() {
            graphics.pose().pushPose();
        }

        public void popPose() {
            graphics.pose().popPose();
        }

        public void translate(float x, float y) {
            translate(x, y, 0);
        }

        public void translate(float x, float y, float z) {
            graphics.pose().translate(x, y, z);
        }

        public void scale(float x, float y) {
            scale(x, y, 1);
        }

        public void scale(float x, float y, float z) {
            graphics.pose().scale(x, y, z);
        }
    }
}

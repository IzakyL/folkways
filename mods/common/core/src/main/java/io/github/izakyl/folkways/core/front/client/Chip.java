package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.front.api.ui.Cue;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * A button of the view from above, drawn as the key hints are: light words on a dark bed, lit along the foot when
 * on, and along half of it when half on.
 */
final class Chip extends AbstractButton {
    static final int HEIGHT = 18;

    private static final int PADDING = 4;
    /** The padding of a slim chip, one of a panel's rows. */
    private static final int SLIM_PADDING = 3;
    private static final int ICON = 16;
    private static final int BED = Inks.PLATE;
    private static final int BED_HOVERED = Inks.HOVER;
    private static final int LABEL = Inks.TEXT;
    private static final int LABEL_OFF = Inks.QUIET;
    private static final int LIT = Inks.SELECTED;

    private static final int BARE_PADDING = 2;
    private static final int DIMMED = 0xA0000000;

    private final ItemStack icon;
    /** How much of it is on: none, half or all, as 0, 1 or 2. */
    private final IntSupplier lit;
    private final Runnable pressed;
    /** Only its icon shows; its name is told when hovered, and stays its label for whoever reads the screen. */
    private final boolean bare;
    /** The keys that press it too, worn small in its corner; none for most. */
    private Cue.Key[] keys = new Cue.Key[0];
    /** The room either side of its words. */
    private int padding = PADDING;

    Chip(Component label, ItemStack icon, BooleanSupplier lit, Runnable pressed) {
        this(label, icon, () -> lit.getAsBoolean() ? 2 : 0, pressed, false);
    }

    Chip(Component label, ItemStack icon, IntSupplier lit, Runnable pressed) {
        this(label, icon, lit, pressed, false);
    }

    private Chip(Component label, ItemStack icon, IntSupplier lit, Runnable pressed, boolean bare) {
        super(0, 0, bare ? 2 * BARE_PADDING + ICON : widthOf(label, icon), HEIGHT, label);
        this.icon = icon;
        this.lit = lit;
        this.pressed = pressed;
        this.bare = bare;
    }

    /** A toolbar button: its icon alone, or with its name beside it while it is the one picked. */
    static Chip tool(Component label, ItemStack icon, BooleanSupplier lit, Runnable pressed, boolean named) {
        return new Chip(label, icon, () -> lit.getAsBoolean() ? 2 : 0, pressed, !named);
    }

    /**
     * Wears the keys that press it in its corner: over the icon's corner when only the icon shows, otherwise after
     * the words, the button grown to make room.
     */
    Chip keys(Cue.Key... pressedBy) {
        if (!bare && keys.length == 0) {
            setWidth(getWidth() + KeyBadge.width(pressedBy));
        }
        keys = pressedBy;
        return this;
    }

    /** Slims it for a panel's rows: less room either side of its words, and as narrow again. */
    Chip slim() {
        if (padding != SLIM_PADDING) {
            setWidth(getWidth() - 2 * (padding - SLIM_PADDING));
            padding = SLIM_PADDING;
        }
        return this;
    }

    private static int widthOf(Component label, ItemStack icon) {
        return 2 * PADDING + Minecraft.getInstance().font.width(label) + (icon.isEmpty() ? 0 : ICON + 2);
    }

    @Override
    public void onPress() {
        pressed.run();
    }

    void resize(int width, int height) {
        setWidth(width);
        this.height = height;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        int on = lit.getAsInt();
        int bed = padding == SLIM_PADDING
            ? (isHovered() && active ? 0x28FFFFFF : on > 0 ? 0x306BA88A : 0)
            : (isHovered() && active ? BED_HOVERED : BED);
        graphics.fill(getX(), getY(), getX() + width, getY() + height, bed);
        if (bare) {
            graphics.renderItem(icon, getX() + BARE_PADDING, getY() + 1);
            if (!active) {
                graphics.pose().pushPose();
                graphics.pose().translate(0.0F, 0.0F, 200.0F);
                graphics.fill(getX() + BARE_PADDING, getY() + 1, getX() + BARE_PADDING + ICON, getY() + 1 + ICON,
                    DIMMED);
                graphics.pose().popPose();
            }
        } else {
            int at = getX() + padding;
            if (!icon.isEmpty()) {
                graphics.renderItem(icon, at - 1, getY() + 1);
                at += ICON + 2;
            }
            graphics.drawString(font, getMessage(), at, getY() + (height - 8) / 2,
                active ? LABEL : LABEL_OFF, true);
        }
        if (keys.length > 0) {
            KeyBadge.corner(graphics, getX() + width, getY() + height, keys);
        }
        if (on > 0) {
            graphics.fill(getX(), getY() + height - 1, getX() + (on > 1 ? width : width / 2), getY() + height, LIT);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}

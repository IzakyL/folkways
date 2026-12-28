package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Whether a setting follows the level above or is set here: two buttons side by side, the one that holds pressed in,
 * and a link that opens the level followed. The setting's own control stands under them. While it follows, the control
 * shows the value in effect and takes no press; setting it here starts from that value.
 */
public final class Follow extends UIElement {
    private static final String CHOSEN = "folkways_chosen";
    private static final String STILL = "folkways_still";
    private static final float PAD = 4;

    private final Button follow = new Button();
    private final Button own = new Button();
    private final Button source = new Button();
    private final UIElement choice;
    private final boolean leads;
    private boolean following;

    /**
     * {@code taken} hears whether the level is to follow; {@code jump} opens the level followed, or is null where
     * there is no opening it.
     */
    public Follow(String token, BooleanConsumer taken, @Nullable Runnable jump, UIElement... control) {
        layout(layout -> layout.flexDirection(FlexDirection.COLUMN).widthPercent(100).flexShrink(0).gapAll(4));
        leads = jump != null;
        // The name of the level may be long: it gives way first, and rolls under the pointer.
        side(follow, token + "follow", 1, () -> pick(taken, true));
        follow.text.setOverflowVisible(false);
        follow.text.layout(layout -> layout.widthPercent(100).height(10).flexShrink(1).minWidth(0));
        follow.textStyle(style -> style.adaptiveWidth(false).adaptiveHeight(false));
        side(own, token + "own", 0, () -> pick(taken, false));
        own.setText(Component.translatable("folkways.level.follow.own"));
        own.style(style -> style.tooltips(Component.translatable("folkways.level.follow.own.tip")));
        source.setText(Component.translatable("folkways.level.follow.open").withStyle(ink -> ink.withColor(Inks.LINK & 0xFFFFFF)));
        source.addClass("folkways_chrome");
        source.layout(layout -> layout.height(Segments.HEIGHT).flexShrink(0).paddingHorizontal(2));
        source.setOnClick(event -> {
            if (leads) {
                jump.run();
            }
        });
        Tokens.name(source, token + "from");
        UIElement sides = new UIElement().addChildren(follow, own);
        sides.layout(layout -> layout.flexDirection(FlexDirection.ROW).gapAll(1).flexShrink(1).minWidth(0));
        choice = Rows.strip().addChildren(sides, source);
        addChildren(choice);
        if (control.length > 0) {
            addChildren(Rows.strip().addChildren(control));
        }
        hide();
    }

    private static void side(Button side, String token, float shrink, Runnable press) {
        side.layout(layout -> layout.height(Segments.HEIGHT).paddingHorizontal(PAD).flexShrink(shrink).minWidth(0));
        side.textStyle(style -> style.textWrap(TextWrap.HOVER_ROLL));
        side.setOnClick(event -> press.run());
        Tokens.name(side, token);
    }

    private void pick(BooleanConsumer taken, boolean follows) {
        if (follows != following) {
            taken.accept(follows);
        }
    }

    /** Dims what is not in force. */
    public static void dim(UIElement shown, boolean idle) {
        shown.style(style -> style.overlay(idle ? new Veil() : IGuiTexture.EMPTY));
    }

    /** Has a control only show its value, as plainly as ever, or take presses again; {@code why} tells of it. */
    public static void still(UIElement control, boolean still, Component... why) {
        Optional<UIElement> cover = control.getChildren().stream().filter(Cover.class::isInstance).findFirst();
        if (still && cover.isEmpty()) {
            Cover over = new Cover();
            if (why.length > 0) {
                over.style(style -> style.tooltips(why));
            }
            control.addChildren(over);
            control.addClass(STILL);
        } else if (!still && cover.isPresent()) {
            control.removeChild(cover.get());
            control.removeClass(STILL);
        }
    }

    /** Lies over a control and keeps presses from it; turned off, the control would look as if it held nothing. */
    private static final class Cover extends UIElement {
        private Cover() {
            layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).top(0).widthPercent(100)
                .heightPercent(100));
            style(style -> style.zIndex(1));
            for (String press : List.of(UIEvents.MOUSE_DOWN, UIEvents.MOUSE_UP, UIEvents.CLICK)) {
                addEventListener(press, UIEvent::stopPropagation);
            }
        }
    }

    /** For the topmost level, which has nothing to follow. */
    public void hide() {
        following = false;
        choice.setDisplay(false);
    }

    /** Shows whether the level follows, and the name of the one it follows or would. */
    public void show(boolean following, Component level) {
        this.following = following;
        choice.setDisplay(true);
        mark(follow, following);
        mark(own, !following);
        source.setDisplay(leads);
        source.style(style -> style.tooltips(level));
        Component words = Component.translatable("folkways.level.follow", level);
        follow.setText(words);
        follow.layout(layout -> layout.width(Minecraft.getInstance().font.width(words) + 2 * PAD + 5));
        follow.style(style -> style.tooltips(words));
    }

    private static void mark(Button side, boolean chosen) {
        if (chosen) {
            side.addClass(CHOSEN);
        } else {
            side.removeClass(CHOSEN);
        }
    }
}

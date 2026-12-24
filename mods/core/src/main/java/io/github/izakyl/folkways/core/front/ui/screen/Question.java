package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Something the player has to answer before anything goes on: what it is about, and an answer on each button. */
public final class Question {
    // The title bar, the buttons and the room around what is said; past the most, that scrolls.
    private static final float AROUND = 64;
    private static final float MOST = 250;

    private final String token;
    private final Component title;
    private final float width;
    private final UIElement said = Rows.page();
    private final List<Button> answers = new ArrayList<>();
    private final Dialog dialog = new Dialog();
    private float height;

    /** {@code token} names the dialog and begins the ids of its answers. */
    public Question(String token, Component title, float width) {
        this.token = token;
        this.title = title;
        this.width = width;
        Tokens.name(said, token + ".lines");
    }

    public Question heading(Component words) {
        said.addChildren(Rows.heading(words));
        height += 18;
        return this;
    }

    public Question say(Component words) {
        said.addChildren(Rows.text(words));
        height += 10 * Minecraft.getInstance().font.split(words, Math.max(1, (int) width - 24)).size() + 7;
        return this;
    }

    /** An answer closes the question and then does what it says. */
    public Question answer(String name, Component words, Runnable then, String... classes) {
        Button answer = new Button().setText(words).setOnClick(event -> {
            dialog.close();
            then.run();
        });
        for (String each : classes) {
            answer.addClass(each);
        }
        Tokens.name(answer, token + "." + name);
        answers.add(answer);
        return this;
    }

    /** Asks beside the element, or in the middle of the screen when that is the screen itself. */
    public void ask(UIElement host) {
        if (host.getModularUI() == null) {
            return;
        }
        dialog.titleBar.addChildren(new Label().setText(title)
            .textStyle(style -> style.textAlignVertical(Vertical.CENTER)
                .textAlignHorizontal(Horizontal.CENTER).adaptiveWidth(true)));
        ScrollerView scroller = Rows.fills(Rows.box());
        scroller.addScrollViewChild(said);
        // The dialog lays what it holds side by side, each as wide as it needs to be.
        dialog.addContent(new UIElement().addChildren(scroller)
            .layout(layout -> layout.widthPercent(100).heightPercent(100)));
        answers.forEach(dialog::addButton);
        dialog.setClickOutsideClose(false);
        Tokens.name(dialog, token);
        Picker.show(dialog, host, width, Math.min(MOST, AROUND + height));
    }
}

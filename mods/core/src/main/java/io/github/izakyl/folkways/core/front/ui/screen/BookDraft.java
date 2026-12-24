package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import io.github.izakyl.folkways.core.card.client.ClientGroups;
import io.github.izakyl.folkways.core.card.client.NameEditor;
import io.github.izakyl.folkways.core.card.net.GroupReply;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * The player's {@link SettingsDraft} as the book shows it: a line under the pages that says how much is not saved,
 * with what saves or discards it, and the question asked before the book is left with something unsaved.
 */
final class BookDraft {
    private static final String KEY = "folkways.draft.";
    private static final float WIDTH = 300;
    private static final float BRIEF = 230;
    private static final int MARK = 4;

    private final UIElement desk;
    private final UIElement bar;
    private final Label words = Rows.value(Component.empty());
    private UUID colony;
    private int count;
    private long version;
    private Set<String> marks = Set.of();

    BookDraft(UIElement desk) {
        this.desk = desk;
        Button discard = button("discard", () -> new Question(KEY + "discarding",
            Component.translatable(KEY + "discard.title"), BRIEF)
            .say(Component.translatable(KEY + "unsaved", count))
            .answer("stay", Component.translatable(KEY + "stay"), () -> { }, "__cancel-button__")
            .answer("discard", Component.translatable(KEY + "discard"), () -> discard(() -> { }), "folkways_danger")
            .ask(desk));
        Button save = button("save", () -> review(() -> { }));
        words.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        words.textStyle(style -> style.textColor(Inks.BUSY));
        bar = Rows.strip().addChildren(mark(), words, discard, save);
        bar.layout(layout -> layout.flexShrink(0).height(Rows.ROW_HEIGHT).paddingHorizontal(Rows.GAP));
        bar.style(style -> style.background(new ColorRectTexture(0x28F2C45A)));
        bar.setDisplay(false);
        Tokens.name(bar, KEY + "bar");
        Tokens.name(words, KEY + "count");
    }

    private static Button button(String name, Runnable press) {
        Button button = new Button().setText(Component.translatable(KEY + name)).setOnClick(event -> press.run());
        button.layout(layout -> layout.flexShrink(0).height(Rows.ROW_HEIGHT - 4));
        Tokens.name(button, KEY + name);
        return button;
    }

    UIElement element() {
        return bar;
    }

    /** What the server tells of the draft. */
    void show(CompoundTag tag) {
        colony = tag.hasUUID("colony") ? tag.getUUID("colony") : null;
        count = tag.getInt("count");
        version = tag.getLong("version");
        Set<String> marked = new HashSet<>();
        tag.getList("marks", Tag.TAG_STRING).forEach(mark -> marked.add(mark.getAsString()));
        marks = marked;
        words.setText(Component.translatable(KEY + "unsaved", count));
        bar.setDisplay(dirty());
    }

    boolean dirty() {
        return count > 0 && colony != null;
    }

    /** Another number each time the draft changes, for what shows it to look again. */
    long version() {
        return version;
    }

    /** Whether any of these about a level is changed and not saved. */
    boolean changed(UUID scope, String... keys) {
        return Arrays.stream(keys).anyMatch(key -> marks.contains(SettingsDraft.mark(scope, key)));
    }

    /** The mark of something not saved, to stand beside it. */
    static UIElement mark() {
        UIElement mark = new UIElement();
        mark.layout(layout -> layout.width(MARK).height(MARK).flexShrink(0));
        mark.style(style -> style.background(new ColorRectTexture(Inks.BUSY))
            .tooltips(Component.translatable(KEY + "mark")));
        return mark;
    }

    /** The draft of the book an element is in, if it is in one. */
    static Optional<BookDraft> of(UIElement element) {
        return Desk.around(element).flatMap(Desk::draft);
    }

    /** Leaves the book the element is in by {@code go}, once the player has decided about what is not saved. */
    static void leaving(UIElement element, Runnable go) {
        of(element).ifPresentOrElse(draft -> draft.leave(go), go);
    }

    /** Goes at once when there is nothing to lose. */
    void leave(Runnable go) {
        if (!dirty()) {
            go.run();
            return;
        }
        new Question(KEY + "leaving", Component.translatable(KEY + "leave"), BRIEF)
            .say(Component.translatable(KEY + "leave.text", count))
            .answer("stay", Component.translatable(KEY + "stay"), () -> { }, "__cancel-button__")
            .answer("discard", Component.translatable(KEY + "discard"), () -> discard(go), "folkways_danger")
            .answer("save", Component.translatable(KEY + "save"), () -> review(go))
            .ask(desk);
    }

    private void send(String op, Consumer<GroupReply> then) {
        if (colony != null) {
            ClientGroups.send(colony, GroupScope.RESIDENT, true, NameEditor.action(op), then);
        }
    }

    private void discard(Runnable then) {
        send("discard", reply -> then.run());
    }

    // What is told is what the server finds now, so what somebody else changed meanwhile is counted in.
    private void review(Runnable then) {
        send("review", reply -> {
            Question question = new Question(KEY + "reviewing", Component.translatable(KEY + "review"), WIDTH);
            lines(reply, "lines").forEach(question::say);
            List<Component> effects = lines(reply, "effects");
            if (!effects.isEmpty()) {
                question.heading(Component.translatable(KEY + "effects"));
                effects.forEach(question::say);
            }
            List<Component> skipped = lines(reply, "skipped");
            if (!skipped.isEmpty()) {
                question.heading(Component.translatable(KEY + "skipped"));
                skipped.forEach(question::say);
            }
            question.answer("stay", Component.translatable(KEY + "stay"), () -> { }, "__cancel-button__")
                .answer("save", Component.translatable(KEY + "save"), () -> save(then)).ask(desk);
        });
    }

    private void save(Runnable then) {
        send("save", reply -> {
            List<Component> skipped = lines(reply, "skipped");
            if (skipped.isEmpty()) {
                then.run();
                return;
            }
            Question told = new Question(KEY + "partly", Component.translatable(KEY + "partly"), WIDTH)
                .say(Component.translatable(KEY + "partly.text"));
            skipped.forEach(told::say);
            told.answer("close", Component.translatable("folkways.action.close"), then).ask(desk);
        });
    }

    private static List<Component> lines(GroupReply reply, String key) {
        var registries = Minecraft.getInstance().level.registryAccess();
        return reply.detail().getList(key, Tag.TAG_STRING).stream()
            .<Component>map(line -> Component.Serializer.fromJson(line.getAsString(), registries))
            .filter(Objects::nonNull).toList();
    }
}

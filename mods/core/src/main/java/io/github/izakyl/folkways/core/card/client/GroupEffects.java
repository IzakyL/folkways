package io.github.izakyl.folkways.core.card.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.front.ui.screen.Question;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/** Says whom a change to groups or shared settings would reach before it is made. */
public final class GroupEffects {
    private static final String TOKEN = "folkways.groups.effects";
    private static final float WIDTH = 230;

    private GroupEffects() {
    }

    /** Asks the server what the action would do; no lines when nobody would notice. */
    public static void ask(UUID colony, GroupScope scope, CompoundTag action, Consumer<List<Component>> then) {
        CompoundTag asked = NameEditor.action("preview");
        asked.put("of", action);
        ClientGroups.send(colony, scope, false, asked, reply -> then.accept(reply.detail().getList("lines", Tag.TAG_STRING)
            .stream().<Component>map(line -> Component.Serializer.fromJson(line.getAsString(),
                Minecraft.getInstance().level.registryAccess())).filter(Objects::nonNull).toList()));
    }

    /** Goes ahead at once when nobody would notice; otherwise only after the player has seen who would. */
    public static void confirm(UIElement host, UUID colony, GroupScope scope, CompoundTag action, Runnable go) {
        ask(colony, scope, action, lines -> {
            if (lines.isEmpty() || host.getModularUI() == null) {
                go.run();
            } else {
                window(host, Component.translatable("folkways.effects.title"), Component.empty(), lines,
                    Component.translatable("folkways.effects.apply"), go);
            }
        });
    }

    /** Asks before going ahead whether or not anybody would notice, saying first what the action always does. */
    public static void warn(UIElement host, UUID colony, GroupScope scope, CompoundTag action, Component title,
            Component always, Component apply, Runnable go) {
        ask(colony, scope, action, lines -> {
            if (host.getModularUI() != null) {
                window(host, title, always, lines, apply, go);
            }
        });
    }

    private static void window(UIElement host, Component title, Component always, List<Component> lines,
            Component agreed, Runnable go) {
        Question question = new Question(TOKEN, title, WIDTH);
        if (!always.getString().isEmpty()) {
            question.say(always);
        }
        lines.forEach(question::say);
        question.answer("cancel", Component.translatable("folkways.action.cancel"), () -> { }, "__cancel-button__");
        // Only a deletion says first what always happens.
        question.answer("apply", agreed, go, always.getString().isEmpty() ? new String[0] : new String[] {"folkways_danger"})
            .ask(host);
    }
}

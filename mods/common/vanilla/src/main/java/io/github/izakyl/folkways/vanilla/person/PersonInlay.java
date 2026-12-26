package io.github.izakyl.folkways.vanilla.person;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.front.api.ui.Inlay;
import io.github.izakyl.folkways.core.front.api.ui.Nook;
import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.api.ui.Proposal;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft;
import io.github.izakyl.folkways.vanilla.person.look.LookPicker;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import io.github.izakyl.folkways.vanilla.person.name.ColonyNames;
import io.github.izakyl.folkways.vanilla.person.name.ResidentNames;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

// One person's own name and look, in their window: whatever the pools hold, any look there is can be put on,
// picked from a window of its own.
public final class PersonInlay implements Inlay {

    private static final int LABEL_WIDTH = 28;

    private static final String ID = "id";
    private static final String GIVEN = "given";
    private static final String SURNAME = "surname";
    private static final String LOOK = "look";

    private String showing = "";
    private String filled = "";
    private String worn = "";
    private LookPicker.Open picking;

    @Override
    public boolean names(Body subject) {
        return subject instanceof ResidentEntity;
    }

    @Override
    public void connect(PanelSession session, Nook nook) {
        session.watch("residents.person", () -> reading(nook));
        session.action("residents.names", data -> current(nook, data)
            .filter(person -> data.contains(GIVEN, Tag.TAG_STRING) && data.contains(SURNAME, Tag.TAG_STRING))
            .ifPresent(person -> rename(nook, data)));
        session.action("residents.look", data -> current(nook, data)
            .ifPresent(person -> wear(nook, data.getString(LOOK))));
    }

    private static Optional<ResidentEntity> current(Nook nook, CompoundTag data) {
        return person(nook).filter(person -> person.getUUID().toString().equals(data.getString(ID)));
    }

    @Override
    public UIElement build(Nook nook) {
        TextField given = field("folkways.resident.given");
        TextField surname = field("folkways.resident.surname");
        UIElement inlay = Rows.page();
        Runnable rename = () -> {
            CompoundTag typed = new CompoundTag();
            typed.putString(GIVEN, given.getText());
            typed.putString(SURNAME, surname.getText());
            typed.putString(ID, showing);
            PanelClient.send("residents.names", typed);
        };
        for (TextField field : List.of(given, surname)) {
            field.addEventListener(UIEvents.KEY_DOWN, event -> {
                if (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    event.stopPropagation();
                    rename.run();
                }
            });
        }
        Button apply = new Button()
            .setText(Component.translatable("folkways.action.rename"))
            .setOnClick(event -> rename.run());
        apply.layout(layout -> layout.flexShrink(0));
        Tokens.name(apply, "folkways.resident.names.apply");

        Label look = Rows.value(Component.empty());
        look.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        Button change = new Button().setText(Component.translatable("folkways.resident.look.change"));
        change.layout(layout -> layout.flexShrink(0));
        Tokens.name(change, "folkways.resident.look.change");

        inlay.addChildren(
            Rows.strip().addChildren(caption("folkways.resident.given"), given,
                caption("folkways.resident.surname"), surname, apply),
            Rows.strip().addChildren(caption("folkways.resident.look"), look, change));
        inlay.setDisplay(false);
        change.setOnClick(event -> {
            if (picking != null) {
                picking.close();
            }
            String resident = showing;
            picking = LookPicker.open(change, ResourceLocation.tryParse(worn), picked -> {
                CompoundTag data = new CompoundTag();
                data.putString(ID, resident);
                data.putString(LOOK, picked.toString());
                PanelClient.send("residents.look", data);
            });
        });
        PanelClient.watch("residents.person", tag -> {
            CompoundTag read = tag instanceof CompoundTag compound ? compound : new CompoundTag();
            String before = showing;
            showing = read.getString(ID);
            inlay.setDisplay(!showing.isEmpty());
            worn = read.getString(LOOK);
            if (!showing.equals(before) && picking != null) {
                picking.close();
                picking = null;
            }
            if (showing.isEmpty()) {
                filled = "";
                return;
            }
            String names = showing + " " + read.getString(GIVEN) + " " + read.getString(SURNAME);
            if (!names.equals(filled)) {
                given.setText(read.getString(GIVEN));
                surname.setText(read.getString(SURNAME));
                filled = names;
            }
            ResourceLocation wearing = ResourceLocation.tryParse(worn);
            look.setText(wearing == null || worn.isEmpty() ? Component.empty() : LookPicker.nameOf(wearing));
            look.style(style -> style.tooltips(Component.literal(worn)));
            if (picking != null && picking.isOpen()) {
                picking.wears(wearing);
            }
        });
        return inlay;
    }

    private static TextField field(String token) {
        TextField field = new TextField();
        field.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        // The caption beside it already says what goes in.
        field.textFieldStyle(style -> style.placeholder(Component.empty()));
        Tokens.name(field, token);
        return field;
    }

    private static Label caption(String key) {
        // As wide as its word, never narrower than the others, so a long word in any language never runs under the field.
        Label label = Rows.value(Component.translatable(key));
        label.layout(layout -> layout.minWidth(LABEL_WIDTH).flexGrow(0).flexShrink(0));
        return label;
    }

    private static Optional<ResidentEntity> person(Nook nook) {
        return nook.subject()
            .filter(ResidentEntity.class::isInstance)
            .map(ResidentEntity.class::cast);
    }

    private static Tag reading(Nook nook) {
        CompoundTag tag = new CompoundTag();
        person(nook).ifPresent(person -> {
            tag.putString(ID, person.getUUID().toString());
            tag.merge(nook.proposed(Proposal.NAME).orElseGet(() -> names(person)));
            tag.merge(nook.proposed(LOOK).orElseGet(() -> look(person)));
        });
        return tag;
    }

    private static CompoundTag names(ResidentEntity person) {
        CompoundTag names = new CompoundTag();
        names.putString(GIVEN, person.givenName());
        names.putString(SURNAME, person.surname());
        return names;
    }

    private static CompoundTag look(ResidentEntity person) {
        CompoundTag look = new CompoundTag();
        look.putString(LOOK, person.lookId().map(key -> key.location().toString()).orElse(""));
        return look;
    }

    // Names and looks wait with the page's other changes until the player saves.
    private static void rename(Nook nook, CompoundTag typed) {
        String given = typed.getString(GIVEN).trim();
        String surname = typed.getString(SURNAME).trim();
        if (person(nook).isEmpty() || !ColonyNames.fits(given) || !(surname.isEmpty() || ColonyNames.fits(surname))) {
            return;
        }
        CompoundTag names = new CompoundTag();
        names.putString(GIVEN, given);
        names.putString(SURNAME, surname);
        nook.propose(new Proposal(Proposal.NAME, SettingsDraft.field("name"), names,
            of(PersonInlay::names), value -> new ResidentNames.Drawn(value.getString(GIVEN),
                value.getString(SURNAME)).asName(),
            on((person, value) -> {
                person.setNames(value.getString(GIVEN), value.getString(SURNAME));
                person.setCustomName(null);
            })));
    }

    private static void wear(Nook nook, String written) {
        ResourceLocation look = ResourceLocation.tryParse(written);
        if (look == null || person(nook).filter(person ->
                ResidentLooks.pool(person.level().registryAccess()).containsKey(look)).isEmpty()) {
            return;
        }
        CompoundTag value = new CompoundTag();
        value.putString(LOOK, look.toString());
        nook.propose(new Proposal(LOOK, Component.translatable("folkways.resident.look"), value, of(PersonInlay::look),
            worn -> worn.getString(LOOK).isEmpty() ? Component.translatable("folkways.level.default")
                : LookPicker.nameOf(PlatformIds.parse(worn.getString(LOOK))),
            on((person, worn) -> person.setLookId(ResourceKey.create(ResidentLooks.REGISTRY,
                PlatformIds.parse(worn.getString(LOOK)))))));
    }

    private static Function<Body, CompoundTag> of(Function<ResidentEntity, CompoundTag> read) {
        return body -> body instanceof ResidentEntity person ? read.apply(person) : new CompoundTag();
    }

    private static BiConsumer<Body, CompoundTag> on(BiConsumer<ResidentEntity, CompoundTag> change) {
        return (body, value) -> {
            if (body instanceof ResidentEntity person) {
                change.accept(person, value);
            }
        };
    }
}

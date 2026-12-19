package io.github.izakyl.folkways.vanilla.person;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.front.api.ui.Inlay;
import io.github.izakyl.folkways.core.front.api.ui.Nook;
import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.vanilla.person.look.LookPicker;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import io.github.izakyl.folkways.vanilla.person.name.ColonyNames;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

// One person's own name and look, in their window: whatever the pools hold, any look there is can be put on,
// picked from a window of its own.
public final class PersonInlay implements Inlay {

    private static final int LABEL_WIDTH = 28;

    private static final String ID = "id";
    private static final String GIVEN = "given";
    private static final String SURNAME = "surname";
    private static final String LOOK = "look";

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
            .ifPresent(person -> rename(person, data.getString(GIVEN), data.getString(SURNAME))));
        session.action("residents.look", data -> current(nook, data)
            .ifPresent(person -> wear(person, data.getString(LOOK))));
    }

    private static Optional<ResidentEntity> current(Nook nook, CompoundTag data) {
        return person(nook).filter(person -> person.getUUID().toString().equals(data.getString(ID)));
    }

    @Override
    public UIElement build(Nook nook) {
        TextField given = field("folkways.resident.given");
        TextField surname = field("folkways.resident.surname");
        Button apply = new Button()
            .setText(Component.translatable("folkways.action.rename"))
            .setOnClick(event -> {
                CompoundTag data = new CompoundTag();
                data.putString(ID, filled);
                data.putString(GIVEN, given.getText());
                data.putString(SURNAME, surname.getText());
                PanelClient.send("residents.names", data);
            });
        apply.layout(layout -> layout.flexShrink(0));
        Tokens.name(apply, "folkways.resident.names.apply");

        Label look = Rows.value(Component.empty());
        look.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        Button change = new Button().setText(Component.translatable("folkways.resident.look.change"));
        change.layout(layout -> layout.flexShrink(0));
        Tokens.name(change, "folkways.resident.look.change");

        UIElement inlay = Rows.page().addChildren(
            Rows.strip().addChildren(caption("folkways.resident.given"), given,
                caption("folkways.resident.surname"), surname, apply),
            Rows.strip().addChildren(caption("folkways.resident.look"), look, change));
        inlay.setDisplay(false);
        change.setOnClick(event -> {
            if (picking != null) {
                picking.close();
            }
            String resident = filled;
            picking = LookPicker.open(change, ResourceLocation.tryParse(worn), picked -> {
                CompoundTag data = new CompoundTag();
                data.putString(ID, resident);
                data.putString(LOOK, picked.toString());
                PanelClient.send("residents.look", data);
            });
        });
        PanelClient.watch("residents.person", tag -> {
            CompoundTag read = tag instanceof CompoundTag compound ? compound : new CompoundTag();
            String showing = read.getString(ID);
            inlay.setDisplay(!showing.isEmpty());
            worn = read.getString(LOOK);
            if (!showing.equals(filled) && picking != null) {
                picking.close();
                picking = null;
            }
            if (showing.isEmpty()) {
                filled = "";
                return;
            }
            if (!showing.equals(filled)) {
                given.setText(read.getString(GIVEN));
                surname.setText(read.getString(SURNAME));
                filled = showing;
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
            tag.putString(GIVEN, person.givenName());
            tag.putString(SURNAME, person.surname());
            tag.putString(LOOK, person.lookId().map(key -> key.location().toString()).orElse(""));
        });
        return tag;
    }

    private static void rename(ResidentEntity person, String typedGiven, String typedSurname) {
        String given = typedGiven.trim();
        String surname = typedSurname.trim();
        if (!ColonyNames.fits(given) || !(surname.isEmpty() || ColonyNames.fits(surname))) {
            return;
        }
        person.setNames(given, surname);
        person.setCustomName(null);
    }

    private static void wear(ResidentEntity person, String written) {
        ResourceLocation look = ResourceLocation.tryParse(written);
        if (look != null && ResidentLooks.pool(person.level().registryAccess()).containsKey(look)) {
            person.setLookId(ResourceKey.create(ResidentLooks.REGISTRY, look));
        }
    }
}

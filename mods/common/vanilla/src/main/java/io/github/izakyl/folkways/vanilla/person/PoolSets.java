package io.github.izakyl.folkways.vanilla.person;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import dev.vfyjxf.taffy.style.FlexWrap;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

// The sets a data pack offers for a pool, a button each, any of which replaces the colony's pool whole.
public final class PoolSets {

    private static final int SET_SLOTS = 12;

    private static final String SETS = "sets";
    private static final String ID = "id";
    private static final String DETAIL = "detail";
    private static final String COUNTS = "counts";

    // detailKey is said with the counts, e.g. how many names and surnames the set holds.
    public record Offered(ResourceLocation id, String detailKey, int... counts) {
    }

    private Function<ResourceLocation, Optional<Component>> disabledReason = id -> Optional.empty();

    private final String kind;
    private final Function<Player, List<Offered>> offered;
    private final BiConsumer<Player, ResourceLocation> replace;

    // kind names the pool, for the set's display name and the buttons' tokens: "names" or "looks".
    public PoolSets(String kind, Function<Player, List<Offered>> offered,
            BiConsumer<Player, ResourceLocation> replace) {
        this.kind = kind;
        this.offered = offered;
        this.replace = replace;
    }

    public PoolSets disabledReason(Function<ResourceLocation, Optional<Component>> reason) {
        disabledReason = reason;
        return this;
    }

    public void connect(PanelSession session) {
        Player player = session.player();
        session.watch(kind + ".sets", () -> reading(player));
        session.text(kind + ".replace", selection -> offered.apply(player).stream()
            .limit(SET_SLOTS)
            .map(Offered::id)
            .filter(id -> id.toString().equals(selection))
            .findFirst().ifPresent(id -> replace.accept(player, id)));
    }

    public UIElement build(Player player) {
        UIElement shelf = Rows.strip();
        shelf.layout(layout -> layout.flexWrap(FlexWrap.WRAP).flexShrink(0).gapAll(Rows.GAP));
        Label caption = Rows.value(Component.translatable("folkways.pool.sets"));
        caption.layout(layout -> layout.flexShrink(0));
        caption.textStyle(style -> style.textColor(Rows.QUIET));
        shelf.addChildren(caption);
        List<Button> presses = new ArrayList<>();
        for (int slot = 0; slot < SET_SLOTS; slot++) {
            Button press = new Button().setText(Component.empty());
            press.layout(layout -> layout.widthAuto().flexShrink(0));
            press.setDisplay(false);
            presses.add(press);
            shelf.addChildren(press);
        }
        PanelClient.watch(kind + ".sets", tag -> {
            ListTag rows = tag instanceof CompoundTag compound
                ? compound.getList(SETS, Tag.TAG_COMPOUND) : new ListTag();
            shelf.setDisplay(!rows.isEmpty());
            for (int slot = 0; slot < SET_SLOTS; slot++) {
                Button press = presses.get(slot);
                boolean shown = slot < rows.size();
                press.setDisplay(shown);
                if (!shown) {
                    Tokens.name(press, Tokens.NONE);
                    continue;
                }
                CompoundTag row = rows.getCompound(slot);
                ResourceLocation id = PlatformIds.parse(row.getString(ID));
                Object[] counts = Arrays.stream(row.getIntArray(COUNTS)).boxed().toArray();
                press.setText(nameOf(id));
                press.setOnClick(event -> PanelClient.text(kind + ".replace", id.toString()));
                press.style(style -> style.tooltips(
                    Component.translatable("folkways.pool.replace"),
                    Component.translatable(row.getString(DETAIL), counts)));
                Optional<Component> disabled = disabledReason.apply(id);
                press.setActive(disabled.isEmpty());
                disabled.ifPresent(reason -> press.style(style -> style.tooltips(reason)));
                Tokens.name(press, "folkways.pool." + kind + ".replace." + Tokens.of(id));
            }
        });
        return shelf;
    }

    private Component nameOf(ResourceLocation id) {
        return Component.translatableWithFallback(
            "folkways.pool." + kind + "." + id.getNamespace() + "." + id.getPath(), id.toString());
    }

    private Tag reading(Player player) {
        ListTag rows = new ListTag();
        for (Offered set : offered.apply(player)) {
            if (rows.size() >= SET_SLOTS) {
                break;
            }
            CompoundTag row = new CompoundTag();
            row.putString(ID, set.id().toString());
            row.putString(DETAIL, set.detailKey());
            row.putIntArray(COUNTS, set.counts());
            rows.add(row);
        }
        CompoundTag tag = new CompoundTag();
        tag.put(SETS, rows);
        return tag;
    }
}

package io.github.izakyl.folkways.airline;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import io.github.izakyl.folkways.core.front.api.ui.Draw;
import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

public final class AirportPage implements Draw {
    private static final String KEY = "folkways.airline.airport.";
    private final BlockPos fixed;
    private final TextField name = new TextField();
    private static final List<String> PAGE_FIELDS = List.of("scanning", "pending", "incomplete", "catapults");
    private final AirportMap map = new AirportMap();
    private String drawnName;
    private BlockPos drawnTower;

    public AirportPage() {
        this(null);
    }

    public AirportPage(BlockPos fixed) {
        this.fixed = fixed;
    }

    @Override
    public UIElement build(Player player) {
        name.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        name.setTextRegexValidator(".{0,64}");
        name.textFieldStyle(style -> style.placeholder(Rows.placeholder(Component.translatable(KEY + "name"))));
        Tokens.name(name, KEY + "name");
        Button save = new Button().setText(Component.translatable(KEY + "rename"))
            .setOnClick(event -> sendRename());
        save.layout(layout -> layout.widthAuto().flexShrink(0));
        Tokens.name(save, KEY + "rename");
        Button refresh = button("rescan");
        // The whole body is the chart; what used to be listed beneath it is in its tooltips.
        Rows.fills(map).layout(layout -> layout.widthPercent(100));
        Tokens.name(map, KEY + "map");
        UIElement header = Rows.strip();
        if (fixed == null) {
            header.addChildren(button("previous"));
        }
        header.addChildren(name, save);
        if (fixed == null) {
            header.addChildren(button("next"));
        }
        header.addChildren(refresh);
        PanelClient.watch("airport", this::fill);
        return Rows.fills(Rows.page()).addChildren(header, map);
    }

    private Button button(String action) {
        Button button = new Button().setText(Component.translatable(KEY + action))
            .setOnClick(event -> PanelClient.send(action));
        button.layout(layout -> layout.widthAuto().flexShrink(0));
        Tokens.name(button, KEY + action);
        return button;
    }

    private void sendRename() {
        if (drawnTower == null) {
            return;
        }
        CompoundTag request = new CompoundTag();
        request.putLong("tower", drawnTower.asLong());
        request.putString("before", drawnName);
        request.putString("name", name.getText());
        PanelClient.send("rename", request);
    }

    private void fill(Tag value) {
        CompoundTag tag = value instanceof CompoundTag compound ? compound : new CompoundTag();
        if (!tag.contains("tower")) {
            map.show(null, "", new ListTag());
            name.setValue("", false);
            drawnTower = null;
            drawnName = null;
            return;
        }
        // The reading carries the page's own fields beside the survey; AirportData reads the survey alone.
        CompoundTag survey = tag.copy();
        for (String key : PAGE_FIELDS) {
            survey.remove(key);
        }
        Airport airport;
        try {
            airport = AirportData.read(survey);
        } catch (RuntimeException invalid) {
            map.show(null, "", new ListTag());
            return;
        }
        String state = tag.getBoolean("pending") ? "pending" : tag.getBoolean("scanning") ? "scanning"
            : tag.getBoolean("incomplete") ? "incomplete" : "cached";
        if (!airport.name().equals(drawnName) || !airport.tower().equals(drawnTower)) {
            name.setValue(airport.name(), false);
            drawnName = airport.name();
            drawnTower = airport.tower();
        }
        map.show(airport, state, tag.getList("catapults", Tag.TAG_COMPOUND));
    }
}

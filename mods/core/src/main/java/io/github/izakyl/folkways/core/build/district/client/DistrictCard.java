package io.github.izakyl.folkways.core.build.district.client;

import com.google.gson.JsonObject;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.build.draft.client.KnobValues;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.api.ui.TwoStep;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * A district's world-anchored card: how it is realised,
 * how far it has got, and what can be done with it. The settings window revises its plan on Apply.
 * Deleting it asks for a second press rather than a dialog.
 */
final class DistrictCard implements Dock.Content {
    private static final String KEY = "folkways.district.";
    private static final float ROW = 24 + 5;

    private final UUID id;
    private final UIElement holder = new UIElement()
        .layout(layout -> layout.widthPercent(100).flexGrow(1).flexShrink(1).minHeight(0));
    private Object drawn;
    private static UUID highlighted;

    static boolean highlights(DistrictData.Plan plan) {
        return plan.id().filter(id -> id.equals(highlighted)).isPresent();
    }
    private float height = 120;
    private final DistrictStatsView stats;
    private Object drawnStats;

    DistrictCard(UUID id) {
        this.id = id;
        stats = new DistrictStatsView(id);
        Tokens.name(holder, KEY + "card");
    }

    UUID id() {
        return id;
    }

    /** The card of the district under that spot, if the view knows one there. */
    static Optional<Dock.Content> at(SurfaceCell cell) {
        return ClientDistricts.at(cell).flatMap(DistrictData.Plan::id).map(DistrictCard::new);
    }

    private Optional<DistrictData.Plan> plan() {
        return ClientDistricts.district(id);
    }

    @Override
    public Component title() {
        return plan().map(plan -> DistrictData.Kind.title(plan.kind()))
            .orElseGet(() -> Component.translatable(KEY + "card.title"));
    }

    @Override
    public UIElement body() {
        tick();
        return holder;
    }

    @Override
    public float height() {
        return height;
    }


    @Override
    public boolean standing() {
        return true;
    }

    @Override
    public Optional<Dock.Spot> stands() {
        return plan().flatMap(plan -> plan.surfaces().stream().sorted().findFirst())
            .map(cell -> new Dock.Spot(cell.block(),
                net.minecraft.world.phys.Vec3.atCenterOf(cell.block()).add(0, 1, 0)));
    }

    @Override
    public boolean alive() {
        return plan().isPresent();
    }

    @Override
    public void tick() {
        Optional<DistrictData.Plan> picked = plan();
        if (picked.isEmpty()) {
            return;
        }
        DistrictData.Plan plan = picked.get();
        stats.tick();
        if (stats.signature() != drawnStats) {
            drawnStats = stats.signature();
            drawn = null;
        }
        Object signature = List.of(plan.kind(), plan.realize(), plan.progress(), plan.cells().size(),
            plan.lots().stream().map(lot -> lot.role() + "/" + lot.state()).toList(), ClientDistricts.acts(),
            creative(), plan.maintenance());
        if (!signature.equals(drawn)) {
            drawn = signature;
            holder.clearAllChildren();
            holder.addChildren(card(plan));
        }
    }

    @Override
    public void closed() {
        if (id.equals(highlighted)) {
            highlighted = null;
        }
        DistrictTool.TOOL.selected().filter(id::equals).ifPresent(ignored -> DistrictTool.TOOL.select(null));
    }

    private UIElement card(DistrictData.Plan plan) {
        Optional<DistrictData.Kind> kind = ClientDistricts.kind(plan.kind());
        UIElement stack = Rows.page();
        int rows = 0;
        stack.addChildren(Rows.figure(plan.layer().title(), Component.translatable(KEY + "card.size",
            plan.cells().size(), plan.lots().size())));
        rows++;
        if (!plan.realize().isEmpty()) {
            stack.addChildren(Rows.figure(Component.translatable(KEY + "card.realize"),
                Component.translatable(KEY + "realize." + plan.realize())));
            rows++;
        }
        if (plan.progress().isPresent()) {
            DistrictData.Progress progress = plan.progress().get();
            UIElement line = Rows.row();
            UIElement meter = Rows.meter();
            Rows.meterFill(meter, progress.lots() == 0 ? 0 : 100f * progress.built() / progress.lots(),
                DistrictOverlay.stateColor("built") | 0xFF000000);
            line.addChildren(Rows.name(Component.translatable(KEY + "card.built", progress.built(),
                progress.lots())), meter);
            stack.addChildren(line);
            stack.addChildren(Rows.note(Component.translatable(KEY + "card.progress", progress.filed(),
                progress.waitingStreet(), progress.blockedTotal())));
            rows += 2;
            for (Map.Entry<String, Integer> blocked : progress.blocked().entrySet()) {
                stack.addChildren(Rows.note(Component.translatable(KEY + "card.blocked",
                    DistrictTool.reason(blocked.getKey()), blocked.getValue())));
                rows++;
            }
            if (!progress.step().isEmpty()) {
                stack.addChildren(Rows.note(Component.translatable(KEY + "card.step",
                    DistrictWindow.role(progress.step()))));
                rows++;
            }
        }
        // What the lots stand at, each in the colour the ground shows it in.
        Map<String, Integer> states = new LinkedHashMap<>();
        plan.lots().forEach(lot -> states.merge(lot.state().isEmpty() ? "planned" : lot.state(), 1, Integer::sum));
        if (!states.isEmpty()) {
            stack.addChildren(Rows.heading(Component.translatable(KEY + "card.lots")));
            rows++;
            for (Map.Entry<String, Integer> state : states.entrySet()) {
                UIElement row = Rows.row();
                UIElement swatch = new UIElement().layout(layout -> layout.width(10).height(10).flexShrink(0))
                    .style(style -> style.background(new ColorRectTexture(
                        DistrictOverlay.stateColor(state.getKey()) | 0xFF000000)));
                row.addChildren(swatch, Rows.name(DistrictWindow.lotState(state.getKey())),
                    Rows.value(Component.literal(Integer.toString(state.getValue()))));
                if (state.getKey().equals("unreachable")) {
                    Button highlight = new Button().setText(Component.translatable(KEY + "card.highlight"));
                    highlight.setOnClick(event -> highlighted = id.equals(highlighted) ? null : id);
                    row.addChildren(highlight);
                }
                stack.addChildren(row);
                rows++;

            }
        }
        rows += stats.rows(stack);
        if (kind.isPresent()) {
            Button settings = new Button().setText(Component.translatable(KEY + "knobs"));
            Tokens.name(settings, KEY + "card.settings");
            settings.setOnClick(event -> {
                var current = plan().orElse(plan);
                var selected = kind.get();
                DistrictWindow.WINDOW.settings(selected,
                    KnobValues.restore(selected.schema(current.knobs()), current.knobs()),
                    values -> applySettings(selected, values));
            });
            stack.addChildren(settings);
            rows++;
        }
        for (DistrictData.Maintenance status : plan.maintenance()) {
            stack.addChildren(Rows.note(Component.translatable("folkways.page.build.damage_control_" + status.reason(),
                status.name())));
            rows++;
        }
        List<UIElement> actions = new ArrayList<>();
        String realize = plan.realize();
        if (ClientDistricts.acts()) {
            actions.add(action(realize.equals("paused") ? "resume" : "pause"));
            actions.add(action("retry"));
        }
        Button delete = TwoStep.of(Component.translatable(KEY + "do.delete"), () -> act("delete"));
        Tokens.name(delete, KEY + "do.delete");
        actions.add(delete);
        UIElement strip = Rows.strip().addChildren(Rows.spacer());
        actions.forEach(strip::addChildren);
        strip.layout(layout -> layout.flexWrap(dev.vfyjxf.taffy.style.FlexWrap.WRAP).gapAll(3).flexShrink(0));
        rows += 1 + actions.size() / 3;
        height = rows * ROW;
        ScrollerView scroller = Rows.fills(Rows.box());
        scroller.addScrollViewChild(stack);
        UIElement page = Rows.page().addChildren(scroller, strip);
        page.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
        return page;
    }

    private Button action(String verb) {
        Button press = new Button().setText(Component.translatable(KEY + "do." + verb));
        Tokens.name(press, KEY + "do." + verb);
        press.setOnClick(event -> act(verb));
        return press;
    }

    private void act(String verb) {
        JsonObject body = new JsonObject();
        body.addProperty("id", id.toString());
        body.addProperty("do", verb);
        ClientDistricts.ask("act", body, reply -> {
            if (!DistrictTool.applied(reply)) {
                DistrictTool.TOOL.refuse(DistrictData.string(reply, "reason", "refused"));
            } else if (verb.equals("delete")) {
                Dock.close(this);
            }
        });
    }

    private void applySettings(DistrictData.Kind kind, KnobValues knobs) {
        Optional<DistrictData.Plan> plan = plan();
        if (plan.isEmpty() || plan.get().surfaces().isEmpty()) {
            return;
        }
        SurfaceCell cell = plan.get().surfaces().iterator().next();
        JsonObject args = new JsonObject();
        args.addProperty("id", id.toString());
        args.addProperty("kind", kind.id().toString());
        args.addProperty("cells", Cells.surfaceWritten(Set.of(cell)));
        args.addProperty("knobs", knobs.save(kind.schema(knobs)).toString());
        args.addProperty("erase", false);
        args.addProperty("confirm", false);
        ClientDistricts.ask("paint", args, reply -> {
            if (!DistrictTool.applied(reply)) {
                DistrictTool.TOOL.refuse(DistrictData.string(reply, "reason", "refused"));
            }
        });
    }

    private static boolean creative() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && minecraft.player.isCreative();
    }
}

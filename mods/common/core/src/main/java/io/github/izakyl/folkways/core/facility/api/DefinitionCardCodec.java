package io.github.izakyl.folkways.core.facility.api;

import static io.github.izakyl.folkways.core.facility.api.DefinitionCodec.only;

import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.facility.api.DefinitionCodec.Field;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

final class DefinitionCardCodec {

    private DefinitionCardCodec() {
    }

    static Map<String, Object> ui(Card ui) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("card", Map.of(
            "build", ui.build().stream().map(DefinitionCardCodec::element).toList(),
            "control", ui.control().stream().map(DefinitionCardCodec::element).toList()));
        if (!ui.overlays().isEmpty()) {
            data.put("overlay", ui.overlays().stream().<Object>map(overlay -> {
                if (overlay instanceof Card.Overlay.Range range) {
                    return Map.of("range", range.reading());
                } else if (overlay instanceof Card.Overlay.Path path) {
                    return Map.of("path", path.routine());
                } else {
                    throw new IllegalStateException("unexpected value " + overlay);
                }
            }).toList());
        }
        if (!ui.places().equals(Card.Places.ON_TOP)) {
            Map<String, Object> places = new LinkedHashMap<>();
            Card.Places placement = ui.places();
            if (placement.buildInfo().equals(placement.controlInfo())) {
                placement.buildInfo().ifPresent(at -> places.put("info", point(at)));
            } else {
                placement.buildInfo().ifPresent(at -> places.put("build_info", point(at)));
                placement.controlInfo().ifPresent(at -> places.put("control_info", point(at)));
            }
            if (placement.buildControl().equals(placement.controlControl())) {
                placement.buildControl().ifPresent(at -> places.put("control", point(at)));
            } else {
                placement.buildControl().ifPresent(at -> places.put("build_control", point(at)));
                placement.controlControl().ifPresent(at -> places.put("control_control", point(at)));
            }
            data.put("places", Map.copyOf(places));
        }
        return Map.copyOf(data);
    }

    static Card card(Field ui) {
        Field field = ui.get("card", Map.of());
        var overlays = ui.get("overlay", List.of()).list(DefinitionCardCodec::overlay);
        var places = ui.has("places") ? places(ui.get("places")) : Card.Places.ON_TOP;
        if (!only(field, "build", "control")) {
            throw field.invalid();
        }
        return new Card(field.get("build", List.of()).list(DefinitionCardCodec::element),
            field.get("control", List.of()).list(DefinitionCardCodec::element), overlays, places);
    }

    /** Where the cards stand, each a point {@code [x, y, z]} from the lower corner of the anchor's block. */
    static Card.Places places(Field field) {
        if (!only(field, "info", "control", "build_info", "build_control", "control_info", "control_control")) {
            throw field.invalid();
        }
        return new Card.Places(position(field, "build_info", "info"), position(field, "build_control", "control"),
            position(field, "control_info", "info"), position(field, "control_control", "control"));
    }

    private static Optional<Vec3> position(Field field, String key, String fallback) {
        return field.has(key) ? Optional.of(point(field.get(key)))
            : field.has(fallback) ? Optional.of(point(field.get(fallback))) : Optional.empty();
    }

    private static List<Double> point(Vec3 at) {
        return List.of(at.x, at.y, at.z);
    }

    private static Vec3 point(Field field) {
        List<Double> coords = field.list(Field::number);
        if (coords.size() != 3) {
            throw field.invalid();
        }
        return new Vec3(coords.get(0), coords.get(1), coords.get(2));
    }

    static Card.Overlay overlay(Field field) {
        if (field.has("range") && only(field, "range")) {
            return new Card.Overlay.Range(field.get("range").string());
        }
        if (field.has("path") && only(field, "path")) {
            return new Card.Overlay.Path(field.get("path").string());
        }
        throw field.invalid();
    }

    static Map<String, Object> element(Card.Element element) {
        Map<String, Object> data = new LinkedHashMap<>();
        if (element instanceof Card.Element.Button button) {
            data.put("button", button.routine());
            button.label().ifPresent(label -> data.put("label", label.text()));
            button.icon().ifPresent(icon -> data.put("icon", icon.toString()));
            if (!button.enabledWhen().isEmpty()) {
                data.put("enabled_when", DefinitionCodec.predicateData(button.enabledWhen()));
            }
        } else if (element instanceof Card.Element.Target target) {
            data.put("target", target.routine());
            data.put("pick", target.pick().key());
            target.icon().ifPresent(icon -> data.put("icon", icon.toString()));
            target.label().ifPresent(label -> data.put("label", label.text()));
            if (target.defaultCommand()) {
                data.put("default", true);
            }
            if (!target.throughLiquids()) {
                data.put("through_liquids", false);
            }
            if (!target.enabledWhen().isEmpty()) {
                data.put("enabled_when", DefinitionCodec.predicateData(target.enabledWhen()));
            }
        } else if (element instanceof Card.Element.Toggle toggle) {
            data.put("toggle", toggle.trigger());
            toggle.icon().ifPresent(icon -> data.put("icon", icon.toString()));
        } else if (element instanceof Card.Element.Choice choice) {
            data.put("choice", choice.param());
            data.put("options", choice.options());
            if (!choice.labels().isEmpty()) {
                data.put("labels", choice.labels());
            }
            if (!choice.icons().isEmpty()) {
                data.put("icons", choice.icons());
            }
            choice.icon().ifPresent(icon -> data.put("icon", icon.toString()));
            choice.label().ifPresent(label -> data.put("label", label.text()));
            choice.initial().ifPresent(initial -> data.put("default", initial));
            choice.run().ifPresent(run -> data.put("run", run));
            if (!choice.enabledWhen().isEmpty()) {
                data.put("enabled_when", DefinitionCodec.predicateData(choice.enabledWhen()));
            }
        } else if (element instanceof Card.Element.Hours) {
            throw new IllegalArgumentException("Colony setting on facility");
        } else if (element instanceof Card.Element.Number number) {
            data.put("number", number.param());
            data.put("min", number.min());
            data.put("max", number.max());
            data.put("step", number.step());
            number.icon().ifPresent(icon -> data.put("icon", icon.toString()));
            number.label().ifPresent(label -> data.put("label", label.text()));
            number.initial().ifPresent(initial -> data.put("default", initial));
            if (number.typed()) {
                data.put("typed", true);
            }
        } else if (element instanceof Card.Element.Flag flag) {
            data.put("flag", flag.param());
            flag.icon().ifPresent(icon -> data.put("icon", icon.toString()));
            flag.label().ifPresent(label -> data.put("label", label.text()));
            data.put("default", flag.initial());
        } else if (element instanceof Card.Element.Items items) {
            data.put("items", items.param());
            items.icon().ifPresent(icon -> data.put("icon", icon.toString()));
            items.label().ifPresent(label -> data.put("label", label.text()));
            if (!items.initial().isEmpty()) {
                data.put("default", items.initial().stream().map(ItemFilter::describe).toList());
            }
            if (items.single()) {
                data.put("single", true);
            }
            if (items.blocks()) {
                data.put("blocks", true);
            }
        } else if (element instanceof Card.Element.Lines) {
            data.put("lines", true);
        } else if (element instanceof Card.Element.Rows rows) {
            data.put("rows", rows.source());
            rows.whenEmpty().ifPresent(label -> data.put("empty", label.text()));
        } else if (element instanceof Card.Element.Heading heading) {
            data.put("heading", heading.text().text());
        } else if (element instanceof Card.Element.Note note) {
            data.put("note", note.text().text());
        } else if (element instanceof Card.Element.Readout readout) {
            data.put("readout", readout.reading());
            data.put("as", readout.as().name().toLowerCase(Locale.ROOT));
            readout.label().ifPresent(label -> data.put("label", label.text()));
        }
        return Map.copyOf(data);
    }

    static Card.Element element(Field field) {
        if (field.has("button") && only(field, "button", "icon", "enabled_when", "label")) {
            return new Card.Element.Button(field.get("button").string(), icon(field),
                DefinitionCodec.predicate(field.get("enabled_when", Map.of())), label(field));
        }
        if (field.has("target") && only(field, "target", "pick", "icon", "label", "default", "enabled_when",
                "through_liquids")) {
            Field pick = field.get("pick");
            Card.Pick kind = java.util.Arrays.stream(Card.Pick.values())
                .filter(value -> value.key().equals(pick.string())).findFirst().orElseThrow(pick::invalid);
            return new Card.Element.Target(field.get("target").string(), kind, icon(field), label(field),
                field.get("default", false).bool(), DefinitionCodec.predicate(field.get("enabled_when", Map.of())), Map.of(),
                field.get("through_liquids", true).bool());
        }
        if (field.has("toggle") && only(field, "toggle", "icon")) {
            return new Card.Element.Toggle(field.get("toggle").string(), icon(field));
        }
        if (field.has("choice") && only(field, "choice", "options", "labels", "icons", "icon", "label", "default",
                "run", "enabled_when")) {
            Optional<String> initial = field.has("default")
                ? Optional.of(field.get("default").string()) : Optional.empty();
            Optional<String> run = field.has("run") ? Optional.of(field.get("run").string()) : Optional.empty();
            return new Card.Element.Choice(field.get("choice").string(), field.get("options").list(Field::string),
                field.get("labels", List.of()).list(Field::string), field.get("icons", List.of()).list(Field::string),
                icon(field), label(field), initial, run, DefinitionCodec.predicate(field.get("enabled_when", Map.of())));
        }
        if (field.has("number") && only(field, "number", "min", "max", "step", "icon", "label", "default", "typed")) {
            return new Card.Element.Number(field.get("number").string(), field.get("min").number(),
                field.get("max").number(), field.get("step").number(), icon(field), label(field),
                field.has("default") ? Optional.of(field.get("default").number()) : Optional.empty(),
                field.get("typed", false).bool());
        }
        if (field.has("flag") && only(field, "flag", "icon", "label", "default")) {
            return new Card.Element.Flag(field.get("flag").string(), icon(field), label(field),
                field.get("default", false).bool());
        }
        if (field.has("items") && only(field, "items", "icon", "label", "default", "single", "blocks")) {
            return new Card.Element.Items(field.get("items").string(), icon(field), label(field),
                field.get("default", List.of()).list(each -> ItemFilter.query(each.string()).orElseThrow(each::invalid)),
                field.get("single", false).bool(), field.get("blocks", false).bool());
        }
        if (field.has("lines") && only(field, "lines")) {
            return new Card.Element.Lines();
        }
        if (field.has("rows") && only(field, "rows", "empty")) {
            return new Card.Element.Rows(field.get("rows").string(), field.has("empty")
                ? Optional.of(new Card.Label(field.get("empty").string(), false)) : Optional.empty());
        }
        if (field.has("heading") && only(field, "heading")) {
            return new Card.Element.Heading(new Card.Label(field.get("heading").string(), false));
        }
        if (field.has("note") && only(field, "note")) {
            return new Card.Element.Note(new Card.Label(field.get("note").string(), false));
        }
        if (field.has("readout") && field.has("as") && only(field, "readout", "as", "label")) {
            Field style = field.get("as");
            Card.Style as;
            try {
                as = Card.Style.valueOf(style.string().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw style.invalid();
            }
            return new Card.Element.Readout(field.get("readout").string(), as, label(field));
        }
        throw field.invalid();
    }

    private static Optional<Card.Label> label(Field field) {
        return field.has("label") ? Optional.of(new Card.Label(field.get("label").string(), false))
            : Optional.empty();
    }

    private static Optional<ResourceLocation> icon(Field field) {
        return field.has("icon") ? Optional.of(field.get("icon").id()) : Optional.empty();
    }
}

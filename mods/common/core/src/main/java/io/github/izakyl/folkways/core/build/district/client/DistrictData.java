package io.github.izakyl.folkways.core.build.district.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.build.draft.Face;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * What the client knows of districts, read from what the server tells: the kinds there are and the districts near
 * the player, each with its cells and plan. Fields an older or newer server leaves out read as empty, so the tool
 * draws what it is told and nothing more.
 */
final class DistrictData {

    private static final Pattern NUMBER = Pattern.compile("-?\\d+");

    private DistrictData() {
    }

    enum Layer {
        BASE, RIGHT_OF_WAY, GROUNDWORK;

        static Layer of(String written) {
            return switch (written) {
                case "right_of_way" -> RIGHT_OF_WAY;
                case "groundwork" -> GROUNDWORK;
                default -> BASE;
            };
        }

        String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        Component title() {
            return Component.translatable("folkways.district.layer." + key());
        }
    }

    record Settings(Schema schema, Map<String, Face> faces) {
    }

    record Kind(ResourceLocation id, Layer layer, boolean hasLots, Settings defaults, Map<String, Settings> variants) {

        Schema knobs() {
            return defaults.schema();
        }

        Schema schema(CompoundTag saved) {
            return variants.getOrDefault(saved.getString("style"), defaults).schema();
        }

        Settings settings(io.github.izakyl.folkways.core.build.draft.client.KnobValues values) {
            return variants.isEmpty() ? defaults : variants.getOrDefault(values.choice("style").toString(), defaults);
        }

        Schema schema(io.github.izakyl.folkways.core.build.draft.client.KnobValues values) {
            return settings(values).schema();
        }

        Component title() {
            return title(id);
        }

        static Component title(ResourceLocation id) {
            return Component.translatableWithFallback(
                "folkways.district.kind." + id.getNamespace() + "." + id.getPath().replace('/', '.'), id.getPath());
        }

        boolean drawnAsLine() {
            return layer == Layer.RIGHT_OF_WAY;
        }
    }

    record Lot(int x, int z, int width, int depth, Direction facing, String role, String state,
            Direction normal, Set<SurfaceCell> anchors) {

        boolean contains(int cx, int cz) {
            return normal == Direction.UP ? cx >= x && cx < x + width && cz >= z && cz < z + depth
                : anchors.stream().anyMatch(cell -> cell.x() == cx && cell.z() == cz);
        }

        double centreX() {
            return anchors.stream().mapToInt(SurfaceCell::x).average().orElse(x + (width - 1) / 2.0D) + 0.5D;
        }

        double centreZ() {
            return anchors.stream().mapToInt(SurfaceCell::z).average().orElse(z + (depth - 1) / 2.0D) + 0.5D;
        }
    }

    /** How far realising a district has got, as {@code districts/<id>} reads it; absent on servers that do not say. */
    record Progress(int lots, int built, int filed, int waitingStreet, Map<String, Integer> blocked, String step) {

        int blockedTotal() {
            return blocked.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    record Maintenance(String name, String reason) {
    }

    /** A district's plan as drawn: its cells when told, the lots and the roads through and out of it. */
    record Plan(Optional<UUID> id, ResourceLocation kind, Layer layer, CompoundTag knobs, Set<Long> cells,
            Set<SurfaceCell> surfaces, Set<SurfaceCell> excluded, List<Lot> lots, Set<Long> streets, Set<Long> connections, Set<Long> crossings, String realize,
            Optional<Progress> progress, List<Maintenance> maintenance) {

        boolean covers(int x, int z) {
            long cell = Cells.of(x, z);
            return cells.contains(cell) || streets.contains(cell) || connections.contains(cell);
        }

        Optional<Lot> lotAt(int x, int z) {
            return lots.stream().filter(lot -> lot.contains(x, z)).findFirst();
        }
    }

    // ------------------------------------------------------------------------------------------------- reading

    static List<Kind> kinds(JsonObject reply) {
        List<Kind> kinds = new ArrayList<>();
        for (JsonElement element : array(reply, "kinds")) {
            JsonObject kind = element.getAsJsonObject();
            ResourceLocation id = ResourceLocation.tryParse(string(kind, "id", ""));
            if (id == null) {
                continue;
            }
            Map<String, Settings> variants = new LinkedHashMap<>();
            if (kind.has("variants")) {
                kind.getAsJsonObject("variants").entrySet().forEach(entry ->
                    variants.put(entry.getKey(), schema(entry.getValue().getAsJsonArray())));
            }
            kinds.add(new Kind(id, Layer.of(string(kind, "layer", "base")), !array(kind, "roles").isEmpty(),
                schema(array(kind, "knobs")),
                Map.copyOf(variants)));
        }
        return List.copyOf(kinds);
    }

    private static Settings schema(JsonArray settings) {
        List<Schema.Setting> read = new ArrayList<>();
        Map<String, Face> faces = new LinkedHashMap<>();
        for (JsonElement element : settings) {
            JsonObject setting = element.getAsJsonObject();
            String key = string(setting, "key", "");
            String name = string(setting, "name", "");
            Map<String, Map<String, String>> words = new LinkedHashMap<>();
            if (setting.has("words")) {
                setting.getAsJsonObject("words").entrySet().forEach(language -> {
                    Map<String, String> local = new LinkedHashMap<>();
                    language.getValue().getAsJsonObject().entrySet().forEach(word ->
                        local.put(word.getKey(), word.getValue().getAsString()));
                    words.put(language.getKey(), local);
                });
            }
            List<Face.Option> offered = new ArrayList<>();
            for (JsonElement elementOption : array(setting, "offered")) {
                JsonObject option = elementOption.getAsJsonObject();
                offered.add(new Face.Option(string(option, "key", ""),
                    Optional.ofNullable(ResourceLocation.tryParse(string(option, "icon", "")))));
            }
            faces.put(key, new Face(Map.of(key, offered), words));
            ResourceLocation icon = Optional.ofNullable(ResourceLocation.tryParse(string(setting, "icon", "")))
                .orElse(PlatformIds.vanilla("paper"));
            try {
                switch (string(setting, "type", "")) {
                    case "flag" -> read.add(new Schema.Setting.Flag(key, name, icon,
                        setting.has("default") && setting.get("default").getAsBoolean()));
                    case "count" -> read.add(new Schema.Setting.Count(key, name, icon, integer(setting, "min", 0),
                        integer(setting, "max", 0), integer(setting, "default", 0)));
                    case "choice" -> {
                        List<ResourceLocation> options = new ArrayList<>();
                        for (JsonElement option : array(setting, "options")) {
                            Optional.ofNullable(ResourceLocation.tryParse(option.getAsString()))
                                .ifPresent(options::add);
                        }
                        ResourceLocation fallback = ResourceLocation.tryParse(string(setting, "default", ""));
                        if (!options.isEmpty()) {
                            read.add(new Schema.Setting.Choice(key, name, icon, options,
                                options.contains(fallback) ? fallback : options.get(0)));
                        }
                    }
                    case "items" -> {
                        List<ItemFilter> held = new ArrayList<>();
                        for (JsonElement filter : array(setting, "default")) {
                            ItemFilter.read(filter.getAsString()).ifPresent(held::add);
                        }
                        read.add(new Schema.Setting.Items(key, name, icon, held,
                            setting.has("single") && setting.get("single").getAsBoolean(),
                            setting.has("blocks") && setting.get("blocks").getAsBoolean()));
                    }
                    default -> {
                    }
                }
            } catch (RuntimeException unreadable) {
                // A setting this client cannot read is left out; the server keeps its default.
            }
        }
        return new Settings(new Schema(read), Map.copyOf(faces));
    }

    /**
     * A district as the server tells it: either as the tool's own read of the districts near by (cells and lots as
     * plain integers), or as {@code districts/<id>} reads it (cells counted only, lots and roads as objects).
     */
    static Optional<Plan> plan(JsonElement element, Optional<UUID> fallbackId) {
        if (!element.isJsonObject()) {
            return Optional.empty();
        }
        JsonObject view = element.getAsJsonObject();
        ResourceLocation kind = ResourceLocation.tryParse(string(view, "kind", ""));
        if (kind == null) {
            return Optional.empty();
        }
        Optional<UUID> id = Optional.ofNullable(string(view, "id", null)).flatMap(DistrictData::uuid)
            .or(() -> fallbackId);
        CompoundTag knobs = new CompoundTag();
        if (view.has("knobs") && view.get("knobs").isJsonPrimitive()) {
            try {
                knobs = TagParser.parseTag(view.get("knobs").getAsString());
            } catch (Exception unreadable) {
                // Knobs this client cannot read show as the kind's defaults.
            }
        }
        Layer layer = view.has("layer") ? Layer.of(string(view, "layer", "base"))
            : ClientDistricts.kind(kind).map(Kind::layer).orElse(Layer.BASE);
        List<Lot> lots = new ArrayList<>();
        for (JsonElement lot : array(view, "lots")) {
            lotOf(lot).ifPresent(lots::add);
        }
        List<Maintenance> maintenance = new ArrayList<>();
        for (JsonElement elementOf : array(view, "maintenance")) {
            JsonObject status = elementOf.getAsJsonObject();
            maintenance.add(new Maintenance(string(status, "name", ""), string(status, "reason", "")));
        }
        return Optional.of(new Plan(id, kind, layer, knobs, cells(view.get("cells")),
            surfaces(view.get("surfaces")), surfaces(view.get("excluded")), List.copyOf(lots),
            cells(view.get("streets")), cells(view.get("connections")), cells(view.get("crossings")),
            string(view, "realize", ""), progress(view.get("progress")),
            List.copyOf(maintenance)));
    }

    private static Optional<Lot> lotOf(JsonElement element) {
        if (!element.isJsonObject()) {
            return Optional.empty();
        }
        JsonObject lot = element.getAsJsonObject();
        int[] rect = new int[4];
        JsonElement written = lot.get("rect");
        if (written != null && written.isJsonArray() && written.getAsJsonArray().size() == 4) {
            for (int at = 0; at < 4; at++) {
                rect[at] = written.getAsJsonArray().get(at).getAsInt();
            }
        } else if (written != null && written.isJsonObject()) {
            JsonObject box = written.getAsJsonObject();
            rect = new int[]{integer(box, "x", 0), integer(box, "z", 0), integer(box, "width", 0),
                integer(box, "depth", 0)};
        } else {
            return Optional.empty();
        }
        Direction facing = Optional.ofNullable(Direction.byName(string(lot, "facing", "north")))
            .filter(direction -> direction.getAxis().isHorizontal()).orElse(Direction.NORTH);
        return Optional.of(new Lot(rect[0], rect[1], rect[2], rect[3], facing, string(lot, "role", ""),
            string(lot, "state", ""), Optional.ofNullable(Direction.byName(string(lot, "normal", "up")))
                .orElse(Direction.UP), surfaces(lot.get("anchors"))));
    }

    private static Optional<Progress> progress(JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return Optional.empty();
        }
        JsonObject progress = element.getAsJsonObject();
        Map<String, Integer> blocked = new LinkedHashMap<>();
        if (progress.has("blocked") && progress.get("blocked").isJsonObject()) {
            progress.getAsJsonObject("blocked").entrySet().forEach(entry -> {
                if (entry.getValue().isJsonPrimitive()) {
                    blocked.put(entry.getKey(), entry.getValue().getAsInt());
                }
            });
        }
        String step = "";
        JsonElement written = progress.get("step");
        if (written != null && written.isJsonPrimitive()) {
            step = written.getAsString();
        } else if (written != null && written.isJsonObject()) {
            JsonObject at = written.getAsJsonObject();
            step = at.has("role") ? string(at, "role", "") : at.has("kind") ? string(at, "kind", "") : at.toString();
        }
        return Optional.of(new Progress(integer(progress, "lots", 0), integer(progress, "built", 0),
            integer(progress, "filed", 0), integer(progress, "waiting_street", 0), Map.copyOf(blocked), step));
    }

    /**
     * Cells written any of the ways a reply writes them: a flat array of x and z, cell objects {@code {x, z}}, pairs,
     * {@code "x,z"} strings, or the keys of a map from cells.
     */
    static Set<SurfaceCell> surfaces(JsonElement element) {
        Set<SurfaceCell> result = new HashSet<>();
        if (element != null && element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (int i = 0; i + 3 < array.size(); i += 4) {
                result.add(new SurfaceCell(new BlockPos(array.get(i).getAsInt(), array.get(i + 1).getAsInt(),
                    array.get(i + 2).getAsInt()), Direction.from3DDataValue(array.get(i + 3).getAsInt())));
            }
        }
        return result;
    }

    static Set<Long> cells(JsonElement element) {
        Set<Long> cells = new HashSet<>();
        if (element == null || element.isJsonNull()) {
            return cells;
        }
        if (element.isJsonObject()) {
            element.getAsJsonObject().keySet().forEach(key -> cellOf(key).ifPresent(cells::add));
            return cells;
        }
        if (!element.isJsonArray()) {
            return cells;
        }
        JsonArray array = element.getAsJsonArray();
        if (!array.isEmpty() && array.get(0).isJsonPrimitive() && array.get(0).getAsJsonPrimitive().isNumber()) {
            for (int at = 0; at + 1 < array.size(); at += 2) {
                cells.add(Cells.of(array.get(at).getAsInt(), array.get(at + 1).getAsInt()));
            }
            return cells;
        }
        for (JsonElement cell : array) {
            if (cell.isJsonObject() && cell.getAsJsonObject().has("x") && cell.getAsJsonObject().has("z")) {
                cells.add(Cells.of(cell.getAsJsonObject().get("x").getAsInt(),
                    cell.getAsJsonObject().get("z").getAsInt()));
            } else if (cell.isJsonArray() && cell.getAsJsonArray().size() == 2) {
                cells.add(Cells.of(cell.getAsJsonArray().get(0).getAsInt(), cell.getAsJsonArray().get(1).getAsInt()));
            } else if (cell.isJsonPrimitive()) {
                cellOf(cell.getAsString()).ifPresent(cells::add);
            }
        }
        return cells;
    }

    private static Optional<Long> cellOf(String written) {
        Matcher numbers = NUMBER.matcher(written);
        if (!numbers.find()) {
            return Optional.empty();
        }
        int x = Integer.parseInt(numbers.group());
        if (!numbers.find()) {
            return Optional.empty();
        }
        return Optional.of(Cells.of(x, Integer.parseInt(numbers.group())));
    }

    static Optional<UUID> uuid(String written) {
        try {
            return Optional.of(UUID.fromString(written));
        } catch (IllegalArgumentException unreadable) {
            return Optional.empty();
        }
    }

    static JsonArray array(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : new JsonArray();
    }

    static String string(JsonObject object, String key, String fallback) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : fallback;
    }

    static int integer(JsonObject object, String key, int fallback) {
        JsonElement element = object.get(key);
        try {
            return element != null && element.isJsonPrimitive() ? element.getAsInt() : fallback;
        } catch (NumberFormatException unreadable) {
            return fallback;
        }
    }
}

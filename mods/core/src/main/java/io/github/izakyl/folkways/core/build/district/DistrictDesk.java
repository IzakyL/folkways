package io.github.izakyl.folkways.core.build.district;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.izakyl.folkways.core.build.draft.Face;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The server's side of the district tool in the view from above. It only hands the player's strokes and presses to
 * the colony's state operations ({@code paint_district}, {@code district_action}) with the player as the actor, and
 * reads back what the colony's districts are; it decides nothing itself. Arguments the operation does not declare
 * are left out, so a server that does not preview or act yet says so instead of applying what was only looked at.
 */
final class DistrictDesk {

    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-districts");
    static final String PAINT = "paint_district";
    static final String ACTION = "district_action";
    /** How far from the player the districts are told, in blocks. */
    private static final int NEARBY = 512;

    private DistrictDesk() {
    }

    static void asked(ServerPlayer player, DistrictPackets.Ask ask) {
        Optional<Colony> colony = Books.actingFor(player, ask.colony());
        if (colony.isEmpty()) {
            answer(player, ask, refusal("no_colony"));
            return;
        }
        JsonObject body;
        try {
            body = ask.body().isEmpty() ? new JsonObject() : JsonParser.parseString(ask.body()).getAsJsonObject();
        } catch (RuntimeException unreadable) {
            answer(player, ask, refusal("invalid_arguments"));
            return;
        }
        switch (ask.op()) {
            case "kinds" -> answer(player, ask, kinds());
            case "nearby" -> answer(player, ask, nearby(player, colony.get()));
            case "stats" -> answer(player, ask, DistrictStats.reply(player.serverLevel(), colony.get(), body));
            case "ground" -> answer(player, ask, ground(player.serverLevel(), colony.get(), body));
            case "paint" -> paint(player, colony.get(), body).thenAccept(reply -> answer(player, ask, reply));
            case "act" -> act(player, colony.get(), body).thenAccept(reply -> answer(player, ask, reply));
            default -> answer(player, ask, refusal("invalid_arguments"));
        }
    }

    private static void answer(ServerPlayer player, DistrictPackets.Ask ask, JsonObject reply) {
        player.getServer().execute(() -> PacketDistributor.sendToPlayer(player,
            new DistrictPackets.Answer(ask.request(), ask.op(), reply.toString())));
    }

    private static JsonObject refusal(String reason) {
        JsonObject reply = new JsonObject();
        reply.addProperty("applied", false);
        reply.addProperty("reason", reason);
        return reply;
    }

    // ------------------------------------------------------------------------------------------ the kinds there are

    static JsonObject kinds() {
        JsonObject reply = new JsonObject();
        JsonArray kinds = new JsonArray();
        DistrictKinds.all().values().stream().sorted(java.util.Comparator.comparing(kind -> kind.id().toString()))
            .forEach(kind -> {
                JsonObject entry = new JsonObject();
                entry.addProperty("id", kind.id().toString());
                entry.addProperty("layer", kind.layer().name().toLowerCase(Locale.ROOT));
                String style = DistrictSettings.style(kind, new net.minecraft.nbt.CompoundTag());
                entry.add("knobs", schema(kind, style));
                JsonObject variants = new JsonObject();
                kind.knobs().find("style").filter(Schema.Setting.Choice.class::isInstance)
                    .map(Schema.Setting.Choice.class::cast).ifPresent(choice -> choice.options().forEach(option ->
                        variants.add(option.toString(), schema(kind, option.getPath()))));
                entry.add("variants", variants);
                JsonArray roles = new JsonArray();
                kind.roles().keySet().stream().sorted().forEach(roles::add);
                entry.add("roles", roles);
                kinds.add(entry);
            });
        reply.add("kinds", kinds);
        Set<String> paint = declared(PAINT);
        reply.addProperty("preview", paint.contains("preview"));
        reply.addProperty("realize", paint.contains("realize"));
        reply.addProperty("actions", !declared(ACTION).isEmpty());
        return reply;
    }

    private static JsonArray schema(DistrictKind kind, String style) {
        Schema schema = DistrictSettings.schema(kind, style);
        var patterns = DistrictSettings.patterns(kind, style);
        JsonArray settings = new JsonArray();
        for (Schema.Setting setting : schema.settings()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("key", setting.key());
            entry.addProperty("name", setting.nameKey());
            Face face = kind.knobs().find(setting.key()).isPresent() ? kind.face()
                : patterns.get(setting.key()).face();
            JsonObject words = new JsonObject();
            face.words().forEach((language, dictionary) -> {
                JsonObject local = new JsonObject();
                dictionary.forEach((key, word) -> {
                    if (key.equals(setting.key()) || key.startsWith(setting.key() + ".")) {
                        local.addProperty(key, word);
                    }
                });
                words.add(language, local);
            });
            entry.add("words", words);
            JsonArray offered = new JsonArray();
            for (Face.Option option : face.offered(setting.key())) {
                JsonObject each = new JsonObject();
                each.addProperty("key", option.key());
                option.icon().ifPresent(icon -> each.addProperty("icon", icon.toString()));
                offered.add(each);
            }
            entry.add("offered", offered);
            entry.addProperty("icon", setting.icon().toString());
            switch (setting) {
                case Schema.Setting.Flag flag -> {
                    entry.addProperty("type", "flag");
                    entry.addProperty("default", flag.byDefault());
                }
                case Schema.Setting.Count count -> {
                    entry.addProperty("type", "count");
                    entry.addProperty("min", count.min());
                    entry.addProperty("max", count.max());
                    entry.addProperty("default", count.byDefault());
                }
                case Schema.Setting.Hours ignored -> throw new IllegalArgumentException("Colony-only setting");
                case Schema.Setting.Choice choice -> {
                    entry.addProperty("type", "choice");
                    JsonArray options = new JsonArray();
                    choice.options().forEach(option -> options.add(option.toString()));
                    entry.add("options", options);
                    entry.addProperty("default", choice.byDefault().toString());
                }
                case Schema.Setting.Items items -> {
                    entry.addProperty("type", "items");
                    JsonArray held = new JsonArray();
                    items.byDefault().stream().map(ItemFilter::write).forEach(held::add);
                    entry.add("default", held);
                    entry.addProperty("single", items.single());
                    entry.addProperty("blocks", items.blocks());
                }
            }
            settings.add(entry);
        }
        return settings;
    }

    /** The arguments an operation declares, none when it is not registered. */
    private static Set<String> declared(String operation) {
        return StateRegistry.STATES.operations().specs().stream()
            .filter(spec -> spec.tool().id().equals(operation))
            .findFirst()
            .map(spec -> spec.tool().schema().getAsJsonObject("properties"))
            .map(properties -> properties.keySet().stream().collect(Collectors.toUnmodifiableSet()))
            .orElse(Set.of());
    }

    // ------------------------------------------------------------------------------------------------- operations

    private static CompletableFuture<JsonObject> paint(ServerPlayer player, Colony colony, JsonObject body) {
        Set<String> declared = declared(PAINT);
        boolean preview = body.has("preview") && body.get("preview").getAsBoolean();
        if (preview && !declared.contains("preview")) {
            JsonObject reply = refusal("preview_unavailable");
            reply.addProperty("preview", true);
            return CompletableFuture.completedFuture(reply);
        }
        JsonObject args = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : body.entrySet()) {
            if (declared.contains(entry.getKey())) {
                args.add(entry.getKey(), entry.getValue());
            }
        }
        args.addProperty("dimension", player.level().dimension().location().toString());
        return run(player, colony, PAINT, args).thenApplyAsync(reply -> {
            reply.addProperty("preview", preview);
            if (!preview && applied(reply)) {
                reply.add("nearby", nearby(player, colony).get("districts"));
            }
            return reply;
        }, player.getServer());
    }

    private static CompletableFuture<JsonObject> act(ServerPlayer player, Colony colony, JsonObject body) {
        return run(player, colony, ACTION, body).thenApplyAsync(reply -> {
            reply.add("nearby", nearby(player, colony).get("districts"));
            return reply;
        }, player.getServer());
    }

    private static CompletableFuture<JsonObject> run(ServerPlayer player, Colony colony, String operation,
            JsonObject args) {
        try {
            var plan = StateRegistry.STATES.operations().prepare(StateContext.forPlayer(player, colony),
                operation, args);
            return plan.apply().get().handle((reply, failure) -> failure == null ? reply.data()
                : failed(failure));
        } catch (RuntimeException failure) {
            return CompletableFuture.completedFuture(failed(failure));
        }
    }

    private static JsonObject failed(Throwable failure) {
        ToolReply error = OperationRegistry.error(failure);
        JsonObject data = error.data();
        String code = data.has("code") ? data.get("code").getAsString()
            : data.has("error") ? data.get("error").getAsString() : "invalid_arguments";
        if (code.startsWith("unsupported_action")) {
            code = "unsupported";
        }
        if (!(failure instanceof OperationRegistry.Refused)) {
            LOGGER.debug("district operation failed", failure);
        }
        JsonObject reply = refusal(code);
        if (data.has("message")) {
            reply.addProperty("message", data.get("message").getAsString());
        }
        return reply;
    }

    private static boolean applied(JsonObject reply) {
        return reply.has("applied") && reply.get("applied").getAsBoolean();
    }

    // ------------------------------------------------------------------------------------- the ground under the tool

    /** The most columns one question about the ground may ask after. */
    static final int MOST_GROUND = 4096;

    /**
     * What keeps the columns asked after from being built on, for the tool to mark: each flawed column as its x, z
     * and the index of its flaw among {@code names}. Columns of chunks the server does not hold are left out.
     */
    static JsonObject ground(ServerLevel level, Colony colony, JsonObject body) {
        Set<Cell> cells = new java.util.HashSet<>();
        String written = body.has("cells") ? body.get("cells").getAsString() : "";
        for (String pair : written.isEmpty() ? new String[0] : written.split(";")) {
            String[] parts = pair.split(",");
            if (parts.length != 2 || cells.size() >= MOST_GROUND) {
                return refusal("invalid_arguments");
            }
            try {
                cells.add(new Cell(Integer.parseInt(parts[0]), Integer.parseInt(parts[1])));
            } catch (NumberFormatException unreadable) {
                return refusal("invalid_arguments");
            }
        }
        JsonObject reply = new JsonObject();
        reply.addProperty("applied", true);
        JsonArray names = new JsonArray();
        for (GroundReadiness.Flaw flaw : GroundReadiness.Flaw.values()) {
            names.add(flaw.key());
        }
        reply.add("names", names);
        JsonArray loaded = new JsonArray();
        cells.removeIf(cell -> !level.hasChunkAt(cell.x(), cell.z()));
        cells.forEach(cell -> {
            loaded.add(cell.x());
            loaded.add(cell.z());
        });
        reply.add("loaded", loaded);
        JsonArray flaws = new JsonArray();
        DistrictGroundwork.flaws(level, cells, DistrictGroundwork.held(colony, level)).forEach((cell, flaw) -> {
            flaws.add(cell.x());
            flaws.add(cell.z());
            flaws.add(flaw.ordinal());
        });
        reply.add("flaws", flaws);
        return reply;
    }

    // ------------------------------------------------------------------------------------- the districts near by

    /**
     * The districts in the player's dimension near them: their cells and plan as the colony keeps them, with what the
     * state tree reads of them now (each lot's state, how they are being realised, how far they have got).
     */
    static JsonObject nearby(ServerPlayer player, Colony colony) {
        String dimension = player.level().dimension().location().toString();
        int px = player.getBlockX();
        int pz = player.getBlockZ();
        List<District> near = Districts.all(colony).stream()
            .filter(district -> district.dimension().toString().equals(dimension))
            .filter(district -> district.cells().stream().anyMatch(cell ->
                Math.abs(cell.x() - px) <= NEARBY && Math.abs(cell.z() - pz) <= NEARBY))
            .toList();
        JsonArray districts = new JsonArray();
        for (District district : near) {
            JsonObject view = new JsonObject();
            view.addProperty("id", district.id().toString());
            view.addProperty("kind", district.kind().toString());
            DistrictKinds.find(district.kind()).ifPresent(kind ->
                view.addProperty("layer", kind.layer().name().toLowerCase(Locale.ROOT)));
            view.addProperty("knobs", district.knobs().toString());
            JsonArray surfaces = new JsonArray();
            for (int coordinate : District.packSurfaces(district.cells())) {
                surfaces.add(coordinate);
            }
            view.add("surfaces", surfaces);
            JsonArray excluded = new JsonArray();
            for (int coordinate : District.packSurfaces(district.atlas().excluded())) {
                excluded.add(coordinate);
            }
            view.add("excluded", excluded);
            view.add("cells", packed(district.floorCells()));
            view.add("streets", packed(district.plan().streets()));
            view.add("connections", packed(district.plan().connections()));
            JsonArray crossings = new JsonArray();
            district.plan().crossings().keySet().stream().sorted().forEach(cell -> {
                crossings.add(cell.x());
                crossings.add(cell.z());
            });
            view.add("crossings", crossings);
            var status = DistrictStats.status(colony, district, player.serverLevel());
            JsonArray lots = new JsonArray();
            for (int index = 0; index < district.plan().lots().size(); index++) {
                var lot = district.plan().lots().get(index);
                JsonObject entry = new JsonObject();
                JsonArray rect = new JsonArray();
                rect.add(lot.rect().x());
                rect.add(lot.rect().z());
                rect.add(lot.rect().width());
                rect.add(lot.rect().depth());
                entry.add("rect", rect);
                entry.addProperty("facing", lot.facing().getName());
                entry.addProperty("normal", lot.normal().getName());
                JsonArray anchors = new JsonArray();
                for (int coordinate : District.packSurfaces(lot.anchors())) {
                    anchors.add(coordinate);
                }
                entry.add("anchors", anchors);
                entry.addProperty("role", lot.role());
                entry.addProperty("state", status.lots().get(index));
                lots.add(entry);
            }
            view.add("lots", lots);
            view.addProperty("realize", status.realize());
            view.add("progress", status.progress());
            view.add("maintenance", status.maintenance());
            districts.add(view);
        }
        JsonObject reply = new JsonObject();
        reply.add("districts", districts);
        return reply;
    }

    private static JsonArray packed(Set<Cell> cells) {
        JsonArray packed = new JsonArray();
        new TreeSet<>(cells).forEach(cell -> {
            packed.add(cell.x());
            packed.add(cell.z());
        });
        return packed;
    }
}

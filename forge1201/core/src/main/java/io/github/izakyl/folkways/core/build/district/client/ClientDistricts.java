package io.github.izakyl.folkways.core.build.district.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.izakyl.folkways.core.build.district.DistrictPackets;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.client.Overhead;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;

/**
 * The client's copy of the colony's districts near the player and of the kinds there are, kept while the view from
 * above builds: asked again every two seconds, and at once after anything the tool sends has been applied.
 */
public final class ClientDistricts {

    private static final int REFRESH_TICKS = 40;
    /** How long an answer is waited for before the question is let go. */
    private static final int PATIENCE_TICKS = 200;

    private record Waiting(Consumer<JsonObject> then, int asked) {
    }

    private static final Map<Integer, Waiting> WAITING = new HashMap<>();
    private static int requests;
    private static int ticks;
    private static int refreshIn;
    private static boolean kindsAsked;
    private static UUID colony;

    private static List<DistrictData.Kind> kinds = List.of();
    private static boolean previews;
    private static boolean realizes;
    private static boolean acts;
    private static List<DistrictData.Plan> near = List.of();
    private static long told;

    private ClientDistricts() {
    }

    // ------------------------------------------------------------------------------------------------ what is known

    static List<DistrictData.Kind> kinds() {
        return kinds;
    }

    static Optional<DistrictData.Kind> kind(ResourceLocation id) {
        return kinds.stream().filter(kind -> kind.id().equals(id)).findFirst();
    }

    /** Whether the server previews a paint without saving it. */
    static boolean previews() {
        return previews;
    }

    /** Whether the server takes how a paint is realised. */
    static boolean realizes() {
        return realizes;
    }

    /** Whether the server pauses, resumes, finishes and deletes districts. */
    static boolean acts() {
        return acts;
    }

    static List<DistrictData.Plan> near() {
        return near;
    }

    /** Changes whenever the districts near by are told again. */
    static long told() {
        return told;
    }

    static Optional<DistrictData.Plan> district(UUID id) {
        return near.stream().filter(plan -> plan.id().filter(id::equals).isPresent()).findFirst();
    }

    /** The district whose cells hold that cell. */
    static Optional<DistrictData.Plan> at(io.github.izakyl.folkways.core.build.district.SurfaceCell cell) {
        return near.stream().filter(plan -> plan.surfaces().contains(cell))
            .findFirst();
    }

    static Optional<UUID> colony() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null ? Optional.empty() : Books.heldColony(minecraft.player);
    }

    /** Whether the view from above is building now, where districts are drawn and painted. */
    static boolean building() {
        return Overhead.activeScreen() && OverheadTools.mode().equals(OverheadTools.BUILD);
    }

    // ------------------------------------------------------------------------------------------------- asking

    /** Asks the server; {@code then} hears the answer on the client thread, or nothing if none comes in time. */
    static boolean ask(String op, JsonObject body, Consumer<JsonObject> then) {
        Optional<UUID> held = colony();
        if (held.isEmpty() || Minecraft.getInstance().getConnection() == null) {
            return false;
        }
        int request = ++requests;
        WAITING.put(request, new Waiting(then, ticks));
        PacketDistributor.sendToServer(new DistrictPackets.Ask(held.get(), request, op, body.toString()));
        return true;
    }

    public static void answered(DistrictPackets.Answer answer) {
        JsonObject reply;
        try {
            reply = JsonParser.parseString(answer.body()).getAsJsonObject();
        } catch (RuntimeException unreadable) {
            return;
        }
        switch (answer.op()) {
            case "kinds" -> {
                kinds = DistrictData.kinds(reply);
                previews = reply.has("preview") && reply.get("preview").getAsBoolean();
                realizes = reply.has("realize") && reply.get("realize").getAsBoolean();
                acts = reply.has("actions") && reply.get("actions").getAsBoolean();
            }
            case "nearby" -> told(reply.get("districts"));
            default -> {
                if (reply.has("nearby")) {
                    told(reply.get("nearby"));
                }
            }
        }
        Waiting waiting = WAITING.remove(answer.request());
        if (waiting != null) {
            waiting.then().accept(reply);
        }
    }

    private static void told(JsonElement districts) {
        if (districts == null || !districts.isJsonArray()) {
            return;
        }
        List<DistrictData.Plan> read = new ArrayList<>();
        districts.getAsJsonArray().forEach(element ->
            DistrictData.plan(element, Optional.empty()).filter(plan -> plan.id().isPresent()).ifPresent(read::add));
        near = List.copyOf(read);
        told++;
    }

    /** Asks for the districts near by now, rather than at the next refresh. */
    static void refresh() {
        refreshIn = 0;
    }

    /** Asks for the kinds again, as after a data pack reload. */
    static void askKinds() {
        kindsAsked = ask("kinds", new JsonObject(), reply -> { });
    }

    static void tick() {
        ticks++;
        WAITING.entrySet().removeIf(entry -> ticks - entry.getValue().asked() > PATIENCE_TICKS);
        Optional<UUID> held = colony();
        if (held.isEmpty()) {
            if (colony != null) {
                reset();
            }
            return;
        }
        if (!held.get().equals(colony)) {
            reset();
            colony = held.get();
        }
        if (!Overhead.activeScreen()) {
            return;
        }
        if (!kindsAsked) {
            askKinds();
        }
        if (--refreshIn <= 0) {
            refreshIn = REFRESH_TICKS;
            ask("nearby", new JsonObject(), reply -> { });
        }
    }

    static void reset() {
        WAITING.clear();
        kinds = List.of();
        near = List.of();
        kindsAsked = false;
        previews = false;
        realizes = false;
        acts = false;
        refreshIn = 0;
        colony = null;
        told++;
    }
}

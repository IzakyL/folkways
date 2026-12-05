package io.github.izakyl.folkways.core.build.district.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import net.minecraft.network.chat.Component;

/**
 * What the server reads of the ground the district tool looks at: which columns are not ready to build on and why.
 * Columns are asked after as the tool comes near them, a batch at a time, and asked again once their reading is a few
 * seconds old, so ground cleared or felled shows as ready without the tool being picked up again.
 */
final class ClientGround {

    /** The ways ground is not ready, as the server names them, in the order it tells them. */
    static final List<String> FLAWS = List.of("water", "tree", "debris", "steep", "uneven");
    /** How long a reading stands before it is asked for again. */
    private static final int STALE_TICKS = 60;
    /** How many columns one question asks after, below what the server takes. */
    private static final int BATCH = 2048;
    /** How many readings are kept before the oldest are let go. */
    private static final int MOST_KEPT = 65_536;

    /** A column's reading: its flaw, by index, or -1 for ready ground; and when it was read. */
    private record Reading(int flaw, int at) {
    }

    private static final Map<Long, Reading> READINGS = new LinkedHashMap<>();
    private static boolean asking;
    private static int ticks;

    private ClientGround() {
    }

    /** The flaw of a column read lately, if it has one. */
    static Optional<String> flaw(long cell) {
        Reading reading = READINGS.get(cell);
        return reading == null || reading.flaw() < 0 ? Optional.empty() : Optional.of(FLAWS.get(reading.flaw()));
    }

    /** Asks after the columns not read, or read too long ago, among those the tool looks at now. */
    static void want(Set<Long> cells) {
        ticks++;
        if (asking || cells.isEmpty()) {
            return;
        }
        List<Long> asked = new ArrayList<>();
        for (long cell : cells) {
            Reading reading = READINGS.get(cell);
            if (reading == null || ticks - reading.at() > STALE_TICKS) {
                asked.add(cell);
                if (asked.size() >= BATCH) {
                    break;
                }
            }
        }
        if (asked.isEmpty()) {
            return;
        }
        StringJoiner written = new StringJoiner(";");
        asked.forEach(cell -> written.add(Cells.x(cell) + "," + Cells.z(cell)));
        JsonObject body = new JsonObject();
        body.addProperty("cells", written.toString());
        int seen = ticks;
        asking = ClientDistricts.ask("ground", body, reply -> read(asked, seen, reply));
    }

    private static void read(List<Long> asked, int seen, JsonObject reply) {
        asking = false;
        if (!DistrictTool.applied(reply) || !reply.has("flaws")) {
            return;
        }
        List<String> names = new ArrayList<>();
        DistrictData.array(reply, "names").forEach(name -> names.add(name.getAsString()));
        Map<Long, Integer> flawed = new HashMap<>();
        JsonArray flaws = reply.getAsJsonArray("flaws");
        for (int i = 0; i + 2 < flaws.size(); i += 3) {
            int index = flaws.get(i + 2).getAsInt();
            int known = index < names.size() ? FLAWS.indexOf(names.get(index)) : -1;
            if (known >= 0) {
                flawed.put(Cells.of(flaws.get(i).getAsInt(), flaws.get(i + 1).getAsInt()), known);
            }
        }
        Set<Long> loaded = new java.util.HashSet<>();
        var read = reply.getAsJsonArray("loaded");
        if (read == null) {
            return;
        }
        for (int i = 0; i + 1 < read.size(); i += 2) {
            loaded.add(Cells.of(read.get(i).getAsInt(), read.get(i + 1).getAsInt()));
        }
        for (long cell : asked) {
            READINGS.remove(cell);
            if (loaded.contains(cell)) {
                READINGS.put(cell, new Reading(flawed.getOrDefault(cell, -1), seen));
            }
        }
        var oldest = READINGS.keySet().iterator();
        while (READINGS.size() > MOST_KEPT && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }

    /** How many columns of each flaw lie among those, most told first. */
    static Map<String, Integer> tally(Set<Long> cells) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        FLAWS.forEach(flaw -> counts.put(flaw, 0));
        cells.forEach(cell -> flaw(cell).ifPresent(flaw -> counts.merge(flaw, 1, Integer::sum)));
        counts.values().removeIf(count -> count == 0);
        return counts;
    }

    /** A flaw's name as the player reads it. */
    static Component name(String flaw) {
        return Component.translatable("folkways.district.ground." + flaw);
    }

    /** The colour a flaw is marked on the ground in. */
    static int color(String flaw) {
        return switch (flaw) {
            case "water" -> 0x4FA3E0;
            case "tree" -> 0x7DBE4A;
            case "debris" -> 0xC08A52;
            case "steep" -> 0xE0563F;
            default -> 0xF2C14E;
        };
    }

    static void reset() {
        READINGS.clear();
        asking = false;
    }
}

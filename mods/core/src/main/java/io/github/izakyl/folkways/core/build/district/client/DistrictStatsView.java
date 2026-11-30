package io.github.izakyl.folkways.core.build.district.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * The figures part of a district's card: who lives there, which facilities stand there and what was made there, as
 * the server reads them from the world. It asks again every little while the card is shown; the server answers from
 * its cache until something there changes.
 */
final class DistrictStatsView {
    private static final String KEY = "folkways.district.card.stats.";
    private static final int ASK_TICKS = 100;

    private record Group(ResourceLocation kind, boolean held, int count, int invalid) {
    }

    private record Made(ResourceLocation item, long count) {
    }

    private record Stats(int residents, int facilities, int invalid, List<Group> groups, List<Made> made) {
    }

    private final UUID id;
    private Stats stats;
    private long askedAt = Long.MIN_VALUE / 2;
    private boolean asking;

    DistrictStatsView(UUID id) {
        this.id = id;
    }

    /** What the card compares to know whether to draw again. */
    Object signature() {
        return stats;
    }

    void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return;
        }
        long now = minecraft.level.getGameTime();
        // An answer that never came is asked for again, a while later.
        if (now >= askedAt && now - askedAt < (asking ? ASK_TICKS * 4L : ASK_TICKS)) {
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("id", id.toString());
        askedAt = now;
        asking = ClientDistricts.ask("stats", body, reply -> {
            asking = false;
            if (DistrictTool.applied(reply)) {
                stats = read(reply);
            }
        });
    }

    /** Adds the figures to the card and returns how many rows they take. */
    int rows(UIElement stack) {
        if (stats == null) {
            return 0;
        }
        int rows = 0;
        stack.addChildren(Rows.heading(Component.translatable(KEY + "title")));
        stack.addChildren(Rows.figure(Component.translatable(KEY + "residents"),
            Component.literal(Integer.toString(stats.residents()))));
        stack.addChildren(Rows.figure(Component.translatable(KEY + "facilities"),
            stats.invalid() == 0 ? Component.literal(Integer.toString(stats.facilities()))
                : Component.translatable(KEY + "facilities.invalid", stats.facilities(), stats.invalid())));
        rows += 3;
        for (Group group : stats.groups()) {
            UIElement row = Rows.row();
            Component count = group.invalid() == 0 ? Component.literal(Integer.toString(group.count()))
                : Component.translatable(KEY + "facilities.invalid", group.count(), group.invalid());
            row.addChildren(Rows.name(kindName(group)), Rows.value(count));
            stack.addChildren(row);
            rows++;
        }
        if (stats.made().isEmpty()) {
            stack.addChildren(Rows.note(Component.translatable("folkways.card.made.none")));
            rows++;
        } else {
            stack.addChildren(Rows.note(Component.translatable("folkways.card.made")));
            rows++;
            for (Made made : stats.made()) {
                ItemStack item = BuiltInRegistries.ITEM.get(made.item()).getDefaultInstance();
                UIElement row = Rows.row();
                row.addChildren(Rows.icon(item), Rows.name(item.getHoverName()),
                    Rows.value(Component.literal(Long.toString(made.count()))));
                stack.addChildren(row);
                rows++;
            }
        }
        return rows;
    }

    // As the colony book names the kind: a drawn facility by its delegation, any other by its listing kind.
    private static Component kindName(Group group) {
        ResourceLocation kind = group.kind();
        return group.held()
            ? Component.translatable("folkways.delegation." + kind.getNamespace() + "." + kind.getPath())
            : Component.translatableWithFallback(
                "folkways.book.facilities.kind." + kind.getNamespace() + "." + kind.getPath(), kind.toString());
    }

    private static Stats read(JsonObject reply) {
        List<Group> groups = new ArrayList<>();
        for (JsonElement element : DistrictData.array(reply, "groups")) {
            if (element.isJsonObject()) {
                JsonObject group = element.getAsJsonObject();
                ResourceLocation kind = ResourceLocation.tryParse(DistrictData.string(group, "kind", ""));
                if (kind != null) {
                    groups.add(new Group(kind, group.has("held") && group.get("held").getAsBoolean(),
                        DistrictData.integer(group, "count", 0), DistrictData.integer(group, "invalid", 0)));
                }
            }
        }
        List<Made> made = new ArrayList<>();
        for (JsonElement element : DistrictData.array(reply, "made")) {
            if (element.isJsonObject()) {
                JsonObject entry = element.getAsJsonObject();
                ResourceLocation item = ResourceLocation.tryParse(DistrictData.string(entry, "item", ""));
                if (item != null && entry.has("count")) {
                    made.add(new Made(item, entry.get("count").getAsLong()));
                }
            }
        }
        return new Stats(DistrictData.integer(reply, "residents", 0), DistrictData.integer(reply, "facilities", 0),
            DistrictData.integer(reply, "invalid", 0), List.copyOf(groups), List.copyOf(made));
    }
}

package io.github.izakyl.folkways.vanilla.compost;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.control.SlotSnapshot;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.vanilla.farming.CropSeeds;
import io.github.izakyl.folkways.vanilla.farming.FarmPresence;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;

/**
 * Per-colony compost preferences. The switch is the composting scope's setting; reserves follow farm plot capacity
 * unless overridden.
 */
public final class CompostSettings {
    public static final ResourceLocation ID = PlatformIds.of("folkways_vanilla", "compost_settings");
    public static final int MAX_RESERVE = 1_000_000;
    /** Whether residents compost surplus seeds at all; the composting scope's own setting. */
    static final Schema.Setting.Flag ENABLED = new Schema.Setting.Flag("enabled",
        "folkways.settings.compost.enabled", PlatformIds.vanilla("composter"), true);
    static final Schema SCHEMA = new Schema(List.of(ENABLED));
    private static final String OVERRIDES = "reserves";

    private CompostSettings() { }

    public static boolean enabled(Colony colony) {
        return Fronts.of(colony).settings(CompostContent.ID).flag(ENABLED.key());
    }

    public static int reserve(Colony colony, Item item) {
        CompoundTag overrides = colony.kept(ID).getCompound(OVERRIDES);
        String key = BuiltInRegistries.ITEM.getKey(SeedReserves.canonical(item)).toString();
        if (overrides.contains(key, Tag.TAG_INT)) return clamp(overrides.getInt(key));
        return clamp((int) Math.min(MAX_RESERVE, FarmPresence.seedCapacity(colony, item).orElse(0)));
    }

    /**
     * Whether none of a kind is composted: a seed no farm plot grows and with no reserve of its own. Its reserve stays
     * zero, so nothing goes out of its way to gather more of it.
     */
    public static boolean keepsAll(Colony colony, Item item) {
        return !overridden(colony, item) && FarmPresence.seedCapacity(colony, item).isEmpty();
    }

    public static boolean overridden(Colony colony, Item item) {
        CompoundTag overrides = colony.kept(ID).getCompound(OVERRIDES);
        return overrides.contains(BuiltInRegistries.ITEM.getKey(SeedReserves.canonical(item)).toString(), Tag.TAG_INT);
    }

    public static void enabled(Colony colony, boolean enabled) {
        ColonyFront.of(colony).setSetting(CompostContent.ID, ENABLED.key(), new ColonySettings.Value.Flag(enabled));
    }

    public static void reserve(Colony colony, Item item, int count) {
        CompoundTag tag = colony.kept(ID).copy();
        CompoundTag overrides = tag.getCompound(OVERRIDES).copy();
        overrides.putInt(BuiltInRegistries.ITEM.getKey(SeedReserves.canonical(item)).toString(), clamp(count));
        tag.put(OVERRIDES, overrides);
        colony.keep(ID, tag);
    }

    public static void reset(Colony colony, Item item) {
        CompoundTag tag = colony.kept(ID).copy();
        CompoundTag overrides = tag.getCompound(OVERRIDES).copy();
        clear(overrides, item);
        tag.put(OVERRIDES, overrides);
        colony.keep(ID, tag);
    }

    /** Only seeds in real stores/packs or configured/current crops appear, never the entire catalogue. */
    public static List<Item> discovered(Colony colony, MinecraftServer server) {
        Set<Item> catalogue = SeedSupport.catalogue(server);
        Set<Item> found = new LinkedHashSet<>();
        var snapshot = colony.inventory().snapshot();
        if (!snapshot.coverage().complete()) {
            colony.inventory().ensureObserved();
        }
        snapshot.stores().values().stream().filter(store -> store.usability().usable())
            .flatMap(store -> store.entries().stream()).map(entry -> entry.prototype().getItem())
            .filter(catalogue::contains).forEach(found::add);
        snapshot.residents().values().forEach(resident -> inspect(resident.pack(), catalogue, found));
        for (var level : server.getAllLevels()) {
            for (var sowing : CropSeeds.sowing(colony, level)) {
                catalogue.stream().filter(item -> Goods.matches(item.getDefaultInstance(), sowing.seed())).forEach(found::add);
            }
            for (var zone : Fronts.of(colony).zonesIn(level)) {
                if (!zone.delegation().equals(FarmingContent.PLOT)) { continue; }
                found.addAll(CropSeeds.forCrop(level, zone.cells().stream().findFirst().orElse(BlockPos.ZERO),
                    zone.settings().choice(FarmingContent.CROP)));
            }
        }
        return found.stream().filter(catalogue::contains).map(item -> SeedReserves.alternatives(item).stream()
            .filter(catalogue::contains).findFirst().orElse(item)).distinct()
            .sorted(Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).toString())).toList();
    }

    private static void inspect(List<SlotSnapshot> inventory, Set<Item> catalogue, Set<Item> found) {
        for (var slot : inventory) {
            var stack = slot.stackCopy();
            if (!stack.isEmpty() && catalogue.contains(stack.getItem())) { found.add(stack.getItem()); }
        }
    }

    private static void clear(CompoundTag overrides, Item item) {
        overrides.remove(BuiltInRegistries.ITEM.getKey(SeedReserves.canonical(item)).toString());
    }

    private static int clamp(int count) { return net.minecraft.util.Mth.clamp(count, 0, MAX_RESERVE); }
}

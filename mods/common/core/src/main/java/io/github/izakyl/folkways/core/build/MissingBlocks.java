package io.github.izakyl.folkways.core.build;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class MissingBlocks {

    private MissingBlocks() {
    }

    public static List<ResourceLocation> palette(CompoundTag file) {
        return palette(file, BuiltInRegistries.BLOCK::containsKey);
    }

    static List<ResourceLocation> palette(CompoundTag file, Predicate<ResourceLocation> registered) {
        var missing = new TreeSet<ResourceLocation>();
        collect(file.getList("palette", Tag.TAG_COMPOUND), registered, missing);
        ListTag palettes = file.getList("palettes", Tag.TAG_LIST);
        for (int index = 0; index < palettes.size(); index++) {
            collect(palettes.getList(index), registered, missing);
        }
        return List.copyOf(missing);
    }

    private static void collect(ListTag palette, Predicate<ResourceLocation> registered,
            Collection<ResourceLocation> missing) {
        for (int index = 0; index < palette.size(); index++) {
            ResourceLocation id = ResourceLocation.tryParse(palette.getCompound(index).getString("Name"));
            if (id != null && !registered.test(id)) {
                missing.add(id);
            }
        }
    }

    public static Component warning(Collection<ResourceLocation> missing) {
        var groups = new TreeMap<String, List<String>>();
        missing.stream().sorted().forEach(id ->
            groups.computeIfAbsent(id.getNamespace(), ignored -> new ArrayList<>()).add(id.toString()));
        String grouped = String.join("; ", groups.entrySet().stream()
            .map(entry -> String.join(", ", entry.getValue()) + " (" + entry.getKey() + ")").toList());
        return missing.isEmpty() ? Component.empty() : Component.translatable("folkways.build.missing", grouped)
            .withStyle(ChatFormatting.YELLOW);
    }
}

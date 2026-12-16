package io.github.izakyl.folkways.core.build.draft.client;

import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.PatternPackets;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.library.FileNames;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.script.api.Profile;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;

/** Capture the offered and local libraries once per editor session, including imported helpers. */
public record DesignLibrary(List<Pattern> patterns, Map<ResourceLocation, String> sources,
        Map<ResourceLocation, String> districts) {

    public static DesignLibrary read() {
        var districts = new LinkedHashMap<>(PatternPackets.districts());
        LocalPatterns.walk(DistrictKinds.SHELF, ".star", "", (id, path) -> {
            try {
                districts.put(id, Files.readString(path));
            } catch (IOException failure) {
                com.mojang.logging.LogUtils.getLogger().warn("Cannot read {}", path, failure);
            }
        });
        return new DesignLibrary(LocalPatterns.available(), LocalPatterns.sources(), Map.copyOf(districts));
    }

    public Pattern pattern(ResourceLocation id, String source) {
        List<String> errors = new ArrayList<>();
        return Pattern.parse(id, source, key -> Optional.ofNullable(sources.get(key)), errors::add)
            .orElseThrow(() -> new IllegalArgumentException(errors.isEmpty() ? "draw(site)" : String.join("\n", errors)));
    }

    public DistrictKind district(ResourceLocation id, String source) {
        return DistrictKind.parse(id, source, key -> Optional.ofNullable(districts.getOrDefault(key, sources.get(key))));
    }

    private static String stem(String name) {
        String stem = name.strip();
        if (stem.isEmpty() || stem.length() > 64 || stem.startsWith(".") || stem.endsWith(".")
                || stem.chars().anyMatch(c -> Character.isISOControl(c) || "/\\:*?\"<>|".indexOf(c) >= 0)) {
            throw new IllegalArgumentException(stem);
        }
        return stem;
    }

    public static String readPattern(String name) throws IOException {
        Path path = Patterns.SHELF.path().resolve(stem(name) + ".star");
        if (Files.size(path) > 4L * Profile.MAX_PATTERN_SOURCE) {
            throw new IllegalArgumentException(name);
        }
        return Files.readString(path);
    }

    private static Path target(Shelves.Shelf shelf, String name, String suffix) throws IOException {
        String stem = stem(name);
        String prefix = shelf == Templates.BLUEPRINTS ? Templates.BLUEPRINT : "";
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Shelves.NAMESPACE, prefix + FileNames.encodePath(stem));
        if ((shelf == Templates.BLUEPRINTS && Templates.offeredFiles().containsKey(id))
                || (shelf == Patterns.SHELF && Patterns.sources().containsKey(id))
                || (shelf == DistrictKinds.SHELF && PatternPackets.districts().containsKey(id))) {
            throw new FileAlreadyExistsException(stem + suffix);
        }
        return Files.createDirectories(shelf.path()).resolve(stem + suffix);
    }

    public static Path save(String name, boolean district, String source) throws IOException {
        if (source.length() > Profile.MAX_PATTERN_SOURCE) {
            throw new IllegalArgumentException(Integer.toString(source.length()));
        }
        return Files.writeString(target(district ? DistrictKinds.SHELF : Patterns.SHELF, name, ".star"),
            source, StandardOpenOption.CREATE_NEW);
    }

    public static Path save(String name, CompoundTag file) throws IOException {
        Path path = target(Templates.BLUEPRINTS, name, ".nbt");
        try (var output = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
            NbtIo.writeCompressed(file, output);
        }
        return path;
    }
}

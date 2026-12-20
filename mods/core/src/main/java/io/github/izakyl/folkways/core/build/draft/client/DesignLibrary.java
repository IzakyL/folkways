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
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
        Map<ResourceLocation, String> districts, Map<ResourceLocation, Document> localPatterns,
        Map<ResourceLocation, Document> localDistricts) {

    public DesignLibrary(List<Pattern> patterns, Map<ResourceLocation, String> sources,
            Map<ResourceLocation, String> districts) {
        this(patterns, sources, districts, Map.of(), Map.of());
    }

    /** A snapshot of an actual client file. A server can also offer a local: id. */
    public record Document(String name, boolean district, String source) {
        public ResourceLocation id() {
            return ResourceLocation.fromNamespaceAndPath(Shelves.NAMESPACE, FileNames.encodePath(name));
        }
    }

    public Optional<Document> document(ResourceLocation id, boolean district) {
        return Optional.ofNullable((district ? localDistricts : localPatterns).get(id));
    }

    private static String nameOf(Shelves.Shelf shelf, Path file) {
        String relative = shelf.path().relativize(file).toString().replace(file.getFileSystem().getSeparator(), "/");
        return relative.substring(0, relative.length() - ".star".length());
    }

    public static DesignLibrary read() {
        var localDistricts = new LinkedHashMap<ResourceLocation, Document>();
        var districts = new LinkedHashMap<>(PatternPackets.districts());
        LocalPatterns.walk(DistrictKinds.SHELF, ".star", "", (id, path) -> {
            try {
                String source = Files.readString(path);
                districts.put(id, source);
                localDistricts.put(id, new Document(nameOf(DistrictKinds.SHELF, path), true, source));
            } catch (IOException failure) {
                com.mojang.logging.LogUtils.getLogger().warn("Cannot read {}", path, failure);
            }
        });
        var files = new LinkedHashMap<ResourceLocation, Path>();
        var patterns = LocalPatterns.available(files);
        var sources = LocalPatterns.sources();
        var localPatterns = new LinkedHashMap<ResourceLocation, Document>();
        files.forEach((id, path) -> localPatterns.put(id,
            new Document(nameOf(Patterns.SHELF, path), false, sources.get(id))));
        return new DesignLibrary(patterns, sources, Map.copyOf(districts), Map.copyOf(localPatterns),
            Map.copyOf(localDistricts));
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

    public static Document readDocument(String name) throws IOException {
        String relative = name.strip();
        return new Document(relative, false, readSource(Patterns.SHELF.path(), relative));
    }

    // An existing file may be nested. No component can point out of its own shelf.
    static Path existing(Path folder, String name) throws IOException {
        if (name.contains("\\") || name.contains(":")) {
            throw new IllegalArgumentException(name);
        }
        Path file = folder;
        String[] segments = name.split("/", -1);
        for (int i = 0; i < segments.length; i++) {
            String segment = segments[i];
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                throw new IllegalArgumentException(name);
            }
            file = file.resolve(i == segments.length - 1 ? segment + ".star" : segment);
            if (Files.isSymbolicLink(file)) {
                throw new IOException(file.toString());
            }
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(file.toString());
        }
        return file;
    }

    private static String readSource(Path folder, String name) throws IOException {
        Path path = existing(folder, name);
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

    public static synchronized Document save(String name, boolean district, String source, Document original)
            throws IOException {
        if (source.length() > Profile.MAX_PATTERN_SOURCE) {
            throw new IllegalArgumentException(Integer.toString(source.length()));
        }
        var shelf = district ? DistrictKinds.SHELF : Patterns.SHELF;
        if (original != null && original.district() == district && original.name().equals(name)) {
            replace(shelf.path(), original, source);
        } else {
            name = stem(name);
            Files.writeString(target(shelf, name, ".star"), source, StandardOpenOption.CREATE_NEW);
        }
        return new Document(name, district, source);
    }

    static void replace(Path folder, Document original, String source) throws IOException {
        Path path = existing(folder, original.name());
        Path temporary = Files.createTempFile(path.getParent(), ".edit-", ".tmp");
        try {
            Files.writeString(temporary, source);
            if (!original.source().equals(readSource(folder, original.name()))) {
                throw new FileAlreadyExistsException(path.toString());
            }
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static Path save(String name, CompoundTag file) throws IOException {
        Path path = target(Templates.BLUEPRINTS, name, ".nbt");
        try (var output = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
            NbtIo.writeCompressed(file, output);
        }
        return path;
    }
}

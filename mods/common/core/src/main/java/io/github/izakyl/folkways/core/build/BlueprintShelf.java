package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.library.FileNames;
import io.github.izakyl.folkways.core.library.Shelves;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;

/** Ownership is stored with captured structures; older shelf files remain public and read-only. */
public final class BlueprintShelf {
    public static final int MAX_UPLOAD_BYTES = 2 * 1024 * 1024;
    private static final String OWNER = "folkways_owner";
    private static final String SHARED = "folkways_shared_colony";
    private static final String KEY = "folkways.blueprints.";

    private BlueprintShelf() {
    }

    public static Optional<UUID> owner(CompoundTag file) {
        return file.hasUUID(OWNER) ? Optional.of(file.getUUID(OWNER)) : Optional.empty();
    }

    public static Optional<UUID> shared(CompoundTag file) {
        return file.hasUUID(SHARED) ? Optional.of(file.getUUID(SHARED)) : Optional.empty();
    }

    public static boolean visible(CompoundTag file, UUID player, java.util.function.Predicate<UUID> member) {
        return owner(file).map(id -> id.equals(player) || shared(file).filter(member).isPresent()).orElse(true);
    }

    static CompoundTag owned(CompoundTag file, UUID player) {
        CompoundTag copy = file.copy();
        copy.putUUID(OWNER, player);
        copy.remove(SHARED);
        return copy;
    }

    static String path(ResourceLocation id) {
        return FileNames.decodePath(id.getPath().substring(Templates.BLUEPRINT.length()));
    }

    static boolean loose(ResourceLocation id) {
        return id.getNamespace().equals(Shelves.NAMESPACE) && Templates.isBlueprint(id)
            && LibraryPath.of(path(id)).isPresent();
    }

    static Path file(String name, String suffix) {
        return Templates.BLUEPRINTS.path().resolve(name + suffix);
    }

    static boolean fromPack(String name) {
        String path = FileNames.encodePath(name);
        return Templates.fromPack(PlatformIds.of(Shelves.NAMESPACE, Templates.BLUEPRINT + path))
            || Templates.fromPack(PlatformIds.of(Shelves.NAMESPACE, path));
    }

    static boolean occupied(String name) {
        return fromPack(name) || Files.exists(file(name, ".nbt")) || Files.exists(file(name, ".star"))
            || Files.exists(Templates.SHELF.path().resolve(name + ".nbt"));
    }

    static String renamed(String old, String name) {
        if (LibraryPath.of(name).filter(valid -> valid.segments().size() == 1).isEmpty()) {
            throw new Refusal("name_invalid");
        }
        return old.substring(0, old.lastIndexOf('/') + 1) + name;
    }

    static void edit(ResourceLocation id, CompoundTag file, UUID player, UUID colony, Action action, String name)
            throws IOException {
        if (!loose(id) || fromPack(path(id)) || owner(file).filter(player::equals).isEmpty()) {
            throw new Refusal("not_owner");
        }
        String old = path(id);
        switch (action) {
            case RENAME -> rename(old, renamed(old, name), true);
            case DELETE -> delete(old, true);
            case SHARE, UNSHARE -> {
                CompoundTag changed = file.copy();
                if (action == Action.SHARE) {
                    changed.putUUID(SHARED, colony);
                } else {
                    changed.remove(SHARED);
                }
                try (var stream = Files.newOutputStream(file(old, ".nbt"))) {
                    NbtIo.writeCompressed(changed, stream);
                }
            }
            default -> throw new Refusal("not_owner");
        }
    }

    static void rename(String old, String next, boolean piece) throws IOException {
        if (old.equals(next)) {
            return;
        }
        if (occupied(next)) {
            throw new Refusal("name_taken");
        }
        Files.move(file(old, ".nbt"), file(next, ".nbt"));
        moveIfPresent(file(old, ".star"), file(next, ".star"));
        if (piece) {
            moveIfPresent(Templates.SHELF.path().resolve(old + ".nbt"), Templates.SHELF.path().resolve(next + ".nbt"));
        }
    }

    private static void moveIfPresent(Path old, Path next) throws IOException {
        if (Files.exists(old)) {
            Files.move(old, next);
        }
    }

    static void delete(String old, boolean piece) throws IOException {
        Files.delete(file(old, ".nbt"));
        Files.deleteIfExists(file(old, ".star"));
        if (piece) {
            Files.deleteIfExists(Templates.SHELF.path().resolve(old + ".nbt"));
        }
    }

    enum Action { RENAME, DELETE, SHARE, UNSHARE, IMPORT }

    static final class Refusal extends IllegalArgumentException {
        final String key;

        Refusal(String suffix) {
            super(KEY + suffix);
            key = KEY + suffix;
        }
    }
}

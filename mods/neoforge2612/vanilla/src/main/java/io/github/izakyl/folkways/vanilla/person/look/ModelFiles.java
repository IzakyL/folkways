package io.github.izakyl.folkways.vanilla.person.look;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.neoforged.fml.jarcontents.JarContents;

/** The model reader walks directories. NeoForge exposes both development roots and packed mod jars. */
final class ModelFiles {
    // The model library retains paths for later reads, so mount each installed archive once per game.
    private static final Map<Path, Path> ROOTS = new HashMap<>();

    private ModelFiles() {
    }

    static synchronized Optional<Path> find(JarContents contents, String[] path) {
        String resource = String.join("/", path);
        for (Path root : contents.getContentRoots()) {
            Path directory = ROOTS.computeIfAbsent(root, ModelFiles::mount);
            if (directory != null) {
                Path candidate = directory.resolve(resource).normalize();
                if (candidate.startsWith(directory) && Files.exists(candidate)) {
                    return Optional.of(candidate);
                }
            }
        }
        return Optional.empty();
    }

    private static Path mount(Path root) {
        if (Files.isDirectory(root)) {
            return root;
        }
        try {
            return FileSystems.newFileSystem(root).getPath("/");
        } catch (IOException exception) {
            org.slf4j.LoggerFactory.getLogger("folkways-models").warn(
                "Could not read model assets from {}", root, exception);
            return null;
        }
    }
}

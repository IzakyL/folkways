package io.github.izakyl.folkways.core.build.draft.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.build.draft.client.DesignLibrary.Document;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class DesignLibraryTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void localNamespaceAloneDoesNotMakeAnOfferedFileEditable() {
        Document client = new Document("farm/barn", false, "client");
        var id = client.id();
        assertEquals("local:farm/barn", id.toString());
        var offered = new DesignLibrary(List.of(), Map.of(id, "server"), Map.of(id, "district"));
        assertTrue(offered.document(id, false).isEmpty());
        var own = new DesignLibrary(List.of(), Map.of(id, client.source()), offered.districts(),
            Map.of(id, client), Map.of());
        assertEquals(client, own.document(id, false).orElseThrow());
        assertTrue(own.document(id, true).isEmpty());
    }

    @Test
    public void nestedFileCanOnlyBeReplacedWhileItsContentsStillMatch() throws IOException {
        var root = folder.getRoot().toPath();
        var path = Files.createDirectory(root.resolve("farm")).resolve("小屋.star");
        Files.writeString(path, "before");
        Document original = new Document("farm/小屋", false, "before");
        DesignLibrary.replace(root, original, "after");
        assertEquals("after", Files.readString(path));
        assertThrows(FileAlreadyExistsException.class, () -> DesignLibrary.replace(root, original, "stale"));
        assertEquals("after", Files.readString(path));
        try (var files = Files.list(path.getParent())) {
            assertEquals(List.of(path), files.toList());
        }
        Files.delete(path);
        assertThrows(IOException.class, () -> DesignLibrary.replace(root, original, "stale"));
    }

    @Test
    public void rejectsPathsOutsideTheShelf() throws IOException {
        var root = folder.newFolder("pattern").toPath();
        for (String name : List.of("../other", "/other", "..\\other", "C:/other", "farm/../other")) {
            assertThrows(IllegalArgumentException.class, () -> DesignLibrary.existing(root, name));
        }
    }
}

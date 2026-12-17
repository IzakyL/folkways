package io.github.izakyl.folkways.assistant.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.UUID;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class AssistantTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void historyStaysWithinPlayerAndWorld() throws IOException {
        var root = temporary.getRoot().toPath();
        var player = new UUID(1, 2);
        var session = new UUID(3, 4);
        var history = new SessionHistory(root, "world:a", player);
        history.save(session, JsonParser.parseString("""
            {"title":"Stored question","entries":[],"turns":1,"scratch":{}}
            """).getAsJsonObject());
        assertEquals("Stored question", history.list().get(0).title());
        assertNull(new SessionHistory(root, "world:b", player).read(session));
        assertNull(new SessionHistory(root, "world:a", new UUID(5, 6)).read(session));
    }
}

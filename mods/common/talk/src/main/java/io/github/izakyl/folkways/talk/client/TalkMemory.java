package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.core.base.GameRuntime;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class TalkMemory {

    private static final Path FILE = GameRuntime.configDir().resolve("folkways-talk-memory.json");
    private static final Path USAGE_FILE = GameRuntime.configDir().resolve("folkways-talk-usage.json");
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "folkways-talk-memory");
        thread.setDaemon(true);
        return thread;
    });
    private static JsonObject data;
    private static CompletableFuture<Usage> usage;

    private record Usage(String day, int count) {
    }

    private TalkMemory() {
    }

    static synchronized void initializeUsage() {
        if (usage == null) {
            usage = CompletableFuture.supplyAsync(TalkMemory::readUsage, IO);
        }
    }

    static synchronized boolean takeDailyRequest(int cap) {
        initializeUsage();
        if (!usage.isDone()) {
            return false;
        }
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        Usage current = usage.getNow(new Usage("", 0));
        int count = today.equals(current.day()) ? current.count() : 0;
        if (count >= cap) {
            return false;
        }
        Usage next = new Usage(today, count + 1);
        usage = CompletableFuture.completedFuture(next);
        IO.execute(() -> writeUsage(next));
        return true;
    }

    private static Usage readUsage() {
        try {
            if (Files.exists(USAGE_FILE)) {
                var saved = JsonParser.parseString(Files.readString(USAGE_FILE)).getAsJsonObject();
                return new Usage(saved.get("day").getAsString(), Math.max(0, saved.get("count").getAsInt()));
            }
        } catch (IOException | RuntimeException invalid) {
            // An unreadable counter starts a fresh local budget.
        }
        return new Usage("", 0);
    }

    private static void writeUsage(Usage value) {
        JsonObject saved = new JsonObject();
        saved.addProperty("day", value.day());
        saved.addProperty("count", value.count());
        try {
            Files.createDirectories(USAGE_FILE.getParent());
            Files.writeString(USAGE_FILE, saved.toString(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Usage still limits requests for this client session.
        }
    }

    static CompletableFuture<JsonArray> load(String world, UUID first, UUID second) {
        return CompletableFuture.supplyAsync(() -> {
            JsonObject store = data();
            String key = key(world, first, second);
            return store.has(key) && store.get(key).isJsonArray() ? store.getAsJsonArray(key).deepCopy()
                : new JsonArray();
        }, IO);
    }

    static void remember(String world, UUID first, UUID second, List<TalkOutput.Line> lines) {
        IO.execute(() -> {
            JsonObject store = data();
            String key = key(world, first, second);
            JsonArray history = store.has(key) && store.get(key).isJsonArray()
                ? store.getAsJsonArray(key) : new JsonArray();
            JsonArray exchange = new JsonArray();
            lines.forEach(line -> exchange.add(line.text()));
            history.add(exchange);
            while (history.size() > 5) {
                history.remove(0);
            }
            store.add(key, history);
            while (store.size() > 200) {
                store.remove(store.keySet().iterator().next());
            }
            try {
                Files.createDirectories(FILE.getParent());
                Files.writeString(FILE, store.toString(), StandardCharsets.UTF_8);
            } catch (IOException ignored) {
                // Dialogue memory is optional; templates and new conversations still work.
            }
        });
    }

    private static JsonObject data() {
        if (data == null) {
            try {
                data = Files.exists(FILE) ? JsonParser.parseString(Files.readString(FILE)).getAsJsonObject()
                    : new JsonObject();
            } catch (IOException | RuntimeException invalid) {
                data = new JsonObject();
            }
        }
        return data;
    }

    private static String key(String world, UUID first, UUID second) {
        String a = first.toString();
        String b = second.toString();
        String value = world + "|" + (a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}

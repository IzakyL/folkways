package io.github.izakyl.folkways.core.base;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;

/** Fabric keeps one JSON document per shared settings class. Values are checked at declaration time. */
public final class ConfigBuilder {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path path;
    private final JsonObject data;
    private final ArrayDeque<String> sections = new ArrayDeque<>();
    private boolean loaded;

    public ConfigBuilder() {
        this(configDirectory().resolve("folkways").resolve(
            StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).getCallerClass().getSimpleName() + ".json"));
    }

    private static Path configDirectory() {
        // Plain JVM tests have no game directory. Keep their settings under the test task.
        String directory = System.getProperty("folkways.configDir");
        return directory == null ? FabricLoader.getInstance().getConfigDir() : Path.of(directory);
    }

    ConfigBuilder(Path path) {
        this.path = path;
        try {
            data = Files.exists(path) ? JsonParser.parseString(Files.readString(path)).getAsJsonObject() : new JsonObject();
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    public void push(String section) {
        sections.addLast(section);
    }

    public void pop() {
        sections.removeLast();
    }

    // UI hints for the native Forge config screen have no JSON equivalent.
    public ConfigBuilder translation(String key) {
        return this;
    }

    public ConfigBuilder comment(String... lines) {
        return this;
    }

    public Supplier<Boolean> define(String name, boolean fallback) {
        return option(name, fallback, raw -> (Boolean) raw);
    }

    public <E extends Enum<E>> Supplier<E> defineEnum(String name, E fallback) {
        return option(name, fallback, raw -> Enum.valueOf(fallback.getDeclaringClass(), (String) raw));
    }

    public <N extends Number & Comparable<N>> Supplier<N> defineInRange(String name, N fallback, N min, N max) {
        return option(name, fallback, raw -> {
            if (!(raw instanceof Number number) || !Double.isFinite(number.doubleValue())) {
                throw new IllegalArgumentException("Expected a finite number");
            }
            @SuppressWarnings("unchecked")
            N value = (N) JSON.fromJson(JSON.toJsonTree(number), fallback.getClass());
            if (value.compareTo(min) < 0 || value.compareTo(max) > 0 || value.doubleValue() != number.doubleValue()) {
                throw new IllegalArgumentException("Expected a number in [" + min + ", " + max + "]");
            }
            return value;
        });
    }

    public <T> Supplier<List<? extends T>> defineList(String name, List<T> fallback,
            Supplier<T> example, Predicate<Object> valid) {
        return list(name, fallback, valid, false);
    }

    public <T> Supplier<List<? extends T>> defineListAllowEmpty(String name, List<T> fallback,
            Supplier<T> example, Predicate<Object> valid) {
        return list(name, fallback, valid, true);
    }

    @SuppressWarnings("unchecked")
    private <T> Supplier<List<? extends T>> list(String name, List<T> fallback, Predicate<Object> valid, boolean empty) {
        return option(name, fallback, raw -> {
            if (!(raw instanceof List<?> values) || (!empty && values.isEmpty()) || !values.stream().allMatch(valid)) {
                throw new IllegalArgumentException("Invalid list");
            }
            return List.copyOf((List<T>) values);
        });
    }

    private <T> Supplier<T> option(String name, T fallback, Function<Object, T> decode) {
        String key = sections.isEmpty() ? name : String.join(".", sections) + "." + name;
        if (!data.has(key)) {
            data.add(key, JSON.toJsonTree(fallback));
        }
        try {
            T value = decode.apply(JSON.fromJson(data.get(key), Object.class));
            if (value == null) throw new IllegalArgumentException("Null value");
            return new Value<>(key, value);
        } catch (RuntimeException error) {
            throw new IllegalArgumentException("Invalid " + key + " in " + path, error);
        }
    }

    public void finish() {
        if (!sections.isEmpty()) throw new IllegalStateException("Unclosed config section");
        if (!Files.exists(path)) write();
        loaded = true;
    }

    public ConfigBuilder spec() {
        return this;
    }

    public boolean isLoaded() {
        return loaded;
    }

    public <T> T read(Supplier<T> value) {
        return value.get();
    }

    public synchronized void save(Supplier<Boolean> option, boolean enabled) {
        Value<Boolean> value = (Value<Boolean>) option;
        data.addProperty(value.key, enabled);
        try {
            write();
            value.current = enabled;
        } catch (RuntimeException error) {
            data.addProperty(value.key, value.current);
            throw error;
        }
    }

    private void write() {
        try {
            Files.createDirectories(path.getParent());
            Path temporary = Files.createTempFile(path.getParent(), "settings", ".tmp");
            try {
                Files.writeString(temporary, JSON.toJson(data));
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static final class Value<T> implements Supplier<T> {
        final String key;
        volatile T current;

        Value(String key, T current) {
            this.key = key;
            this.current = current;
        }

        @Override
        public T get() {
            return current;
        }
    }
}

package io.github.izakyl.folkways.core.state.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Detached edits to a server-thread snapshot; no operation is applied until the caller commits it. */
public final class StateDraft {

    @FunctionalInterface
    public interface Charge<E extends Exception> {

        void steps(long steps) throws E;
    }

    @FunctionalInterface
    public interface Input<E extends Exception> {

        JsonElement value() throws E;
    }

    public record Reading(JsonElement value, ToolReply reply) {
    }

    private final StateRegistry registry;
    private final StateRegistry.Snapshot snapshot;
    private final Map<String, JsonElement> writes = new LinkedHashMap<>();

    public StateDraft(StateRegistry registry, StateRegistry.Snapshot snapshot) {
        this.registry = registry;
        this.snapshot = snapshot;
    }

    public String canonicalPath(String path) {
        return snapshot.canonicalPath(path);
    }

    private StateRegistry.Field nestedField(String path) {
        var nested = registry.field(path);
        return nested != null && (!path.contains("/parameters/") || valueAt(nested.path()).isJsonObject())
                ? nested : null;
    }

    public <E extends Exception> Reading read(String path, Charge<E> charge) throws E {
        path = snapshot.canonicalPath(path);
        var field = nestedField(path);
        if (field != null) {
            return new Reading(child(parent(field, false, charge), field.keys().get(field.keys().size() - 1)), null);
        }
        registry.checkRead(path);
        ToolReply reply = facilityRemoved(path) ? null : snapshot.reply(path);
        if (reply != null) {
            JsonObject data = reply.data();
            if (path.startsWith("residents/")) {
                for (String shown : List.of("name", "facilities", "equipment", "hours", "engage")) {
                    JsonElement staged = writes.get(path + "/" + shown);
                    if (staged != null) {
                        data = data.deepCopy();
                        data.add(shown, staged);
                        reply = new ToolReply(data, reply.texts(), reply.ghosts());
                    }
                }
            }
            return new Reading(data, reply);
        }
        JsonElement value = valueAt(path);
        if (path.startsWith("buildings/") && value.isJsonObject() && writes.containsKey(path + "/name")) {
            value = value.deepCopy();
            value.getAsJsonObject().add("name", writes.get(path + "/name"));
        }
        return new Reading(value, null);
    }

    private <E extends Exception> JsonElement parent(StateRegistry.Field field, boolean copy, Charge<E> charge)
            throws E {
        JsonElement parent = valueAt(field.path());
        if (copy) {
            parent = parent.deepCopy();
        }
        List<String> keys = field.keys();
        for (String key : keys.subList(0, keys.size() - 1)) {
            charge.steps(1L + key.length());
            parent = child(parent, key);
        }
        return parent;
    }

    /** Stage a set or delete; the input is evaluated only after the same validation as a script write. */
    public <E extends Exception> void write(String path, boolean delete, Input<E> input, Charge<E> charge,
            Runnable intent) throws E {
        path = snapshot.canonicalPath(path);
        String root = facilityRoot(path);
        if (root != null && !root.equals(path) && JsonNull.INSTANCE.equals(writes.get(root))) {
            throw new OperationRegistry.Refused("unknown_facility");
        }
        var field = nestedField(path);
        if (field != null) {
            JsonElement definition = valueAt(field.path()).deepCopy();
            JsonElement parent = definition;
            List<String> keys = field.keys();
            for (String key : keys.subList(0, keys.size() - 1)) {
                charge.steps(1L + key.length());
                parent = child(parent, key);
            }
            intent.run();
            if (!parent.isJsonObject()) {
                throw new OperationRegistry.Refused("unknown_state_path");
            }
            String key = keys.get(keys.size() - 1);
            if (delete) {
                if (!field.deletable()) {
                    throw new OperationRegistry.Refused("state_delete_unsupported");
                }
                parent.getAsJsonObject().remove(key);
            } else {
                JsonElement value = input.value();
                if (!field.valid().test(parent.getAsJsonObject(), value)) {
                    throw new OperationRegistry.Refused("invalid_arguments");
                }
                parent.getAsJsonObject().add(key, value);
            }
            writes.put(field.path(), registry.stage(field.path(), valueAt(field.path()), definition));
            return;
        }
        intent.run();
        JsonElement value = delete ? JsonNull.INSTANCE : input.value();
        JsonElement staged = registry.stage(path, snapshot.get(path), valueAt(path), value);
        if (value.isJsonNull() && path.equals(root)) {
            String prefix = root + "/";
            writes.keySet().removeIf(key -> key.startsWith(prefix));
        }
        if (value.isJsonNull() && snapshot.get(path).isJsonNull() && writes.containsKey(path)) {
            writes.remove(path);
        } else {
            writes.put(path, staged);
        }
    }

    private static JsonElement child(JsonElement parent, String key) {
        return parent.isJsonObject() && parent.getAsJsonObject().has(key)
                ? parent.getAsJsonObject().get(key) : JsonNull.INSTANCE;
    }

    public <E extends Exception> TreeSet<String> list(String path, boolean glob, List<String> extraRoots,
            Charge<E> charge) throws E {
        var paths = new TreeSet<String>();
        paths.addAll(List.of("blocks", "buildings", "builds", "equipment_profiles", "facilities", "facility_groups", "nodes", "resident_groups", "residents", "routines", "scripts", "surveys", "ways"));
        paths.addAll(extraRoots);
        charge.steps(snapshot.pathCount() + writes.size());
        paths.addAll(snapshot.paths());
        paths.addAll(writes.keySet());
        var result = new TreeSet<String>();
        String[] pattern = path.isEmpty() ? new String[0] : path.split("/", -1);
        for (String entry : paths) {
            charge.steps(1L + entry.length());
            if (writes.containsKey(entry) && writes.get(entry).isJsonNull()) {
                continue;
            }
            if (facilityRemoved(entry) || replacedParameters(entry)) {
                continue;
            }
            addMatches(entry, pattern, glob, result);
            if (entry.endsWith("/definition") && valueAt(entry) instanceof JsonObject definition) {
                String prefix = entry.substring(0, entry.lastIndexOf('/'));
                addMatches(prefix + "/runs", pattern, glob, result);
                for (String collection : List.of("parameters", "triggers", "routines")) {
                    addMatches(prefix + "/" + collection, pattern, glob, result);
                    if (definition.get(collection) instanceof JsonObject children) {
                        for (var child : children.entrySet()) {
                            charge.steps(1L + child.getKey().length());
                            String childPath = prefix + "/" + collection + "/" + StateRegistry.segment(child.getKey());
                            addMatches(childPath, pattern, glob, result);
                            if (collection.equals("triggers") && child.getValue() instanceof JsonObject trigger) {
                                for (String field : List.of("enabled", "retries", "backoff")) {
                                    if (trigger.has(field)) {
                                        addMatches(childPath + "/" + field, pattern, glob, result);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return result;
    }

    public static void addMatches(String path, String[] pattern, boolean glob, TreeSet<String> result) {
        String[] segments = path.split("/");
        if (segments.length < pattern.length + (glob ? 0 : 1)) {
            return;
        }
        for (int i = 0; i < pattern.length; i++) {
            if (!pattern[i].equals(segments[i]) && !(glob && pattern[i].equals("*"))) {
                return;
            }
        }
        result.add(glob ? String.join("/", java.util.Arrays.copyOf(segments, pattern.length))
                : segments[pattern.length]);
    }

    private JsonElement valueAt(String path) {
        if (writes.containsKey(path)) {
            return writes.get(path);
        }
        if (facilityRemoved(path) || replacedParameters(path)) {
            return JsonNull.INSTANCE;
        }
        return snapshot.get(path);
    }

    private boolean facilityRemoved(String path) {
        String root = facilityRoot(path);
        return root != null && (JsonNull.INSTANCE.equals(writes.get(root))
                || JsonNull.INSTANCE.equals(writes.get(root + "/definition")));
    }

    private boolean replacedParameters(String path) {
        String root = facilityRoot(path);
        return root != null && path.startsWith(root + "/parameters/") && writes.containsKey(root + "/definition");
    }

    private static String facilityRoot(String path) {
        if (!path.startsWith("facilities/")) {
            return null;
        }
        int end = path.indexOf('/', "facilities/".length());
        return end < 0 ? path : path.substring(0, end);
    }

    public List<StateRegistry.Change> changes() {
        return writes.entrySet().stream()
                .map(entry -> new StateRegistry.Change(entry.getKey(), snapshot.get(entry.getKey()), entry.getValue()))
                .filter(change -> !change.before().equals(change.after())).toList();
    }
}

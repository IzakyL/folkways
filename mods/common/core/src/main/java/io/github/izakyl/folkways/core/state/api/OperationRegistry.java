package io.github.izakyl.folkways.core.state.api;

import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.front.api.Ghost;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;

public class OperationRegistry {

    public record Spec(ToolSpec tool, String category, boolean destructive, boolean explicitApproval) {

        public Spec(ToolSpec tool, String category, boolean destructive) {
            this(tool, category, destructive, false);
        }
    }

    /** raise, where not null, applies the change at once in creative instead of handing it to the colony. */
    public record Plan(Component summary, JsonObject changes, String state, Supplier<CompletableFuture<ToolReply>> apply,
            List<Ghost> ghosts, Supplier<CompletableFuture<ToolReply>> raise) {

        public Plan(Component summary, JsonObject changes, String state, Supplier<CompletableFuture<ToolReply>> apply,
                List<Ghost> ghosts) {
            this(summary, changes, state, apply, ghosts, null);
        }

        public Plan(Component summary, JsonObject changes, String state, Supplier<CompletableFuture<ToolReply>> apply) {
            this(summary, changes, state, apply, List.of());
        }
    }

    @FunctionalInterface
    public interface AsyncPreparation {

        CompletableFuture<Plan> prepare(StateContext context, JsonObject args, Supplier<StateContext> current);
    }

    protected record Entry(Spec spec, BiFunction<StateContext, JsonObject, Plan> prepare,
            AsyncPreparation prepareAsync, boolean visible) {
    }

    public static final class Refused extends IllegalArgumentException {

        public final String code;

        public final Component explanation;

        public Refused(String code) {
            this(code, code, null);
        }

        public Refused(String code, Component explanation) {
            this(code, code, explanation);
        }

        public Refused(String error, String code, Component explanation) {
            super(error);
            this.code = code;
            this.explanation = explanation;
        }
    }

    public static final OperationRegistry ACTIONS = new OperationRegistry();

    private final Map<String, Entry> entries;

    public OperationRegistry() {
        entries = new TreeMap<>();
    }

    protected OperationRegistry(OperationRegistry shared) {
        entries = shared.entries;
    }

    public void register(Spec spec, BiFunction<StateContext, JsonObject, Plan> prepare) {
        register(spec, prepare, (context, args, current) ->
                CompletableFuture.completedFuture(prepare.apply(context, args)));
    }

    public void register(Spec spec, BiFunction<StateContext, JsonObject, Plan> prepare,
            AsyncPreparation prepareAsync) {
        entries.put(spec.tool().id(), new Entry(spec, prepare, prepareAsync, true));
    }

    /** Register an operation used by the script host without publishing a standalone action. */
    public void registerInternal(Spec spec, BiFunction<StateContext, JsonObject, Plan> prepare) {
        entries.put(spec.tool().id(), new Entry(spec, prepare, (context, args, current) ->
                CompletableFuture.completedFuture(prepare.apply(context, args)), false));
    }

    public List<Spec> specs() {
        return entries.values().stream().filter(Entry::visible).map(Entry::spec).toList();
    }

    protected Entry entry(String name, JsonObject args) {
        Entry entry = entries.get(name);
        if (entry == null) {
            throw new Refused("unsupported_action_charter_razing_upload_and_creative_are_excluded");
        }
        var errors = SchemaValidator.validate(entry.spec().tool().schema(), args);
        if (!errors.isEmpty()) {
            throw new Refused("invalid_arguments", Component.literal(name + ": " + QueryRegistry.describeSchemaErrors(errors)));
        }
        return entry;
    }

    public static ToolReply error(Throwable failure) {
        while (failure.getCause() != null) {
            failure = failure.getCause();
        }
        if (failure instanceof Refused refused) {
            ToolReply reply = ToolReply.error(refused.getMessage());
            reply.data().addProperty("code", refused.code);
            if (refused.explanation != null) {
                JsonObject text = new JsonObject();
                text.addProperty("$text", 0);
                reply.data().add("refusal", text);
                return new ToolReply(reply.data(), List.of(refused.explanation));
            }
            return reply;
        }
        return ToolReply.invalid(failure instanceof IllegalArgumentException ? failure.getMessage() : null);
    }

    public void arguments(String name, JsonObject args) {
        entry(name, args);
    }

    public Plan prepare(StateContext context, String name, JsonObject args) {
        return entry(name, args).prepare().apply(context, args);
    }

    public CompletableFuture<Plan> prepareAsync(StateContext context, String name, JsonObject args,
            Supplier<StateContext> current) {
        return entry(name, args).prepareAsync().prepare(context, args, current);
    }
}

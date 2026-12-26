package io.github.izakyl.folkways.core.state.api;

import com.google.gson.JsonElement;
import io.github.izakyl.folkways.core.script.api.ScriptSteps;
import io.github.izakyl.folkways.core.script.api.ScriptValues;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ResourceLocationException;
import net.starlark.java.eval.Dict;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Starlark;
import net.starlark.java.eval.StarlarkCallable;
import net.starlark.java.eval.StarlarkList;
import net.starlark.java.eval.StarlarkThread;
import net.starlark.java.eval.Tuple;

public class StateBindings {

    protected final StateDraft draft;
    private final StateContext context;
    private final ScriptValues input = ScriptValues.output(ToolReply.MAX_BYTES);

    public StateBindings(StateContext context, StateDraft draft) {
        this.context = context;
        this.draft = draft;
    }

    public Map<String, Object> bindings() {
        Map<String, Object> bindings = new LinkedHashMap<>();
        for (String name : List.of("ls", "get", "set", "delete", "glob")) {
            bindings.put(name, primitive(name));
        }
        return bindings;
    }

    protected void charge() throws EvalException {
    }

    protected void chargeIntent() {
    }

    protected void failure(String code) {
    }

    protected ScriptValues encoder(String path) {
        return input;
    }

    protected boolean hasColony() {
        return context.colony() != null;
    }

    protected Object access(String field, String path, Tuple args, StarlarkThread thread)
            throws EvalException, InterruptedException {
        if (!hasColony()) {
            throw new OperationRegistry.Refused("not_member");
        }
        if (field.equals("ls") || field.equals("glob")) {
            return StarlarkList.copyOf(thread.mutability(), list(path, field.equals("glob"), thread));
        }
        if (field.equals("get")) {
            var reading = draft.read(path, steps -> ScriptSteps.charge(thread, steps));
            return reading.reply() == null ? ScriptValues.readPlain(reading.value(), thread)
                    : ScriptValues.readOutput(reading.value(), reading.reply().texts(), thread);
        }
        draft.write(path, field.equals("delete"), () -> plain(args.get(1), encoder(path)),
                steps -> ScriptSteps.charge(thread, steps), this::chargeIntent);
        return Starlark.NONE;
    }

    private StarlarkCallable primitive(String field) {
        return new StarlarkCallable() {

            @Override
            public String getName() {
                return field;
            }

            @Override
            public Object call(StarlarkThread thread, Tuple args, Dict<String, Object> kwargs)
                    throws EvalException, InterruptedException {
                charge();
                int arity = field.equals("set") ? 2 : 1;
                if (args.size() != arity || !kwargs.isEmpty() || !(args.get(0) instanceof String path)) {
                    throw Starlark.errorf("%s takes a string path%s", getName(), arity == 2 ? " and a value" : "");
                }
                ScriptSteps.charge(thread, 1L + path.length());
                try {
                    path = draft.canonicalPath(path);
                    return access(field, path, args, thread);
                } catch (OperationRegistry.Refused refusal) {
                    failure(refusal.getMessage());
                    throw Starlark.errorf("%s(%s): %s", getName(), path, refusal.getMessage());
                } catch (IllegalArgumentException | ResourceLocationException invalid) {
                    failure("invalid_arguments");
                    throw Starlark.errorf("%s: %s", getName(), invalid.getMessage());
                }
            }
        };
    }

    private static JsonElement plain(Object value, ScriptValues encoder) throws EvalException {
        JsonElement result = encoder.write(value);
        if (result.isJsonNull() || encoder.hasText()) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        return result;
    }

    protected List<String> list(String path, boolean glob, StarlarkThread thread)
            throws EvalException, InterruptedException {
        return List.copyOf(draft.list(path, glob, List.of(), steps -> ScriptSteps.charge(thread, steps)));
    }
}

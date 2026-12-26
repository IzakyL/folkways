package io.github.izakyl.folkways.assistant.tool.internal;

import io.github.izakyl.folkways.assistant.tool.api.ActionRegistry;
import io.github.izakyl.folkways.core.script.api.Profile;
import io.github.izakyl.folkways.core.script.api.ScriptSteps;
import io.github.izakyl.folkways.core.script.api.ScriptValues;
import io.github.izakyl.folkways.core.state.api.StateBindings;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateDraft;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.StarlarkList;
import net.starlark.java.eval.StarlarkThread;
import net.starlark.java.eval.Tuple;

final class ScriptState extends StateBindings {

    @FunctionalInterface
    interface Budget {

        void charge() throws EvalException;
    }

    private final Budget budget;
    private final ScriptClientMount client;
    private final String[] code;
    private int count;

    ScriptState(StateContext context, StateRegistry registry, StateRegistry.Snapshot snapshot, Budget budget,
            String[] code, ScriptClientMount client) {
        super(context, new StateDraft(registry, snapshot));
        this.budget = budget;
        this.code = code;
        this.client = client;
    }

    void bind(Map<String, Object> bindings) {
        bindings.putAll(bindings());
    }

    @Override
    protected void charge() throws EvalException {
        budget.charge();
    }

    @Override
    protected void failure(String error) {
        code[0] = error;
    }

    @Override
    protected ScriptValues encoder(String path) {
        return path.startsWith("builds/")
                ? ScriptValues.output(6 * Profile.MAX_PATTERN_SOURCE + ToolReply.MAX_BYTES) : super.encoder(path);
    }

    @Override
    protected Object access(String field, String path, Tuple args, StarlarkThread thread)
            throws EvalException, InterruptedException {
        boolean glob = field.equals("glob");
        if (path.equals("client") || path.startsWith("client/")) {
            if (!glob) {
                return client.access(field, path, args, thread);
            }
            if (!hasColony()) {
                var matches = new TreeSet<String>();
                client.glob(path.split("/", -1), matches, thread);
                return StarlarkList.copyOf(thread.mutability(), matches);
            }
        }
        return super.access(field, path, args, thread);
    }

    @Override
    protected void chargeIntent() {
        if (++count > ScriptHost.MAX_INTENTS) {
            throw new ActionRegistry.Refused("too_many_intents");
        }
    }

    @Override
    protected List<String> list(String path, boolean glob, StarlarkThread thread)
            throws EvalException, InterruptedException {
        var result = draft.list(path, glob, List.of("client"), steps -> ScriptSteps.charge(thread, steps));
        if (glob) {
            client.glob(path.isEmpty() ? new String[0] : path.split("/", -1), result, thread);
        }
        return List.copyOf(result);
    }

    List<StateRegistry.Change> changes() {
        return draft.changes();
    }
}

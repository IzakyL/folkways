package io.github.izakyl.folkways.core.shell.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.GenericStack;
import java.util.List;

abstract class PatternOutputs implements IPatternDetails {
    abstract List<GenericStack> outputs();

    @Override
    public final GenericStack[] getOutputs() {
        return outputs().toArray(GenericStack[]::new);
    }
}

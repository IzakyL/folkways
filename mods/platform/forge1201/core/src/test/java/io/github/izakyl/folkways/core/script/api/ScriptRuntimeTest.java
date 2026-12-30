package io.github.izakyl.folkways.core.script.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

public final class ScriptRuntimeTest {
    private static final ResourceLocation ID = new ResourceLocation("example", "test");

    @Test
    public void standardLibraryLoadsOnWorker() {
        var runtime = new ScriptRuntime(Profile.agent().withMemoryLimits(16L << 20, 128L << 20));
        var result = ScriptRuntime.result(runtime.submit(() -> runtime.load(ID, """
            load("@std//math", "sqrt")
            answer = int(sqrt(1764))
            """, ignored -> Optional.empty())));
        assertEquals("42", result.module().getGlobal("answer").toString());
        assertEquals(1, result.libraries().size());
    }

    @Test
    public void repeatedStringCannotExceedAllocationLimit() {
        var runtime = new ScriptRuntime(Profile.agent().withMemoryLimits(64 * 1024, 128L << 20));
        var fault = assertThrows(ScriptFault.class, () ->
            runtime.load(ID, "large = 'x' * 1000000", ignored -> Optional.empty()));
        assertEquals(ScriptFault.Kind.MEMORY, fault.kind());
    }
}

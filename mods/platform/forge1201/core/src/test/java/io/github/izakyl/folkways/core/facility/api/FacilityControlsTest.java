package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

import static org.junit.Assert.*;

public class FacilityControlsTest {

    @Test
    public void nestedSignalsRetainTheirTypesAndRawData() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("counter", 7);
        Value value = new Value.Sequence(List.of(Value.PULSE, Value.of(true), Value.of(1.5),
            Value.of(1, 2, 3), new Value.Text("text"), new Value.Data(tag), new Value.Items(List.of())));
        Value object = DefinitionValues.object(Map.of("signals", value));
        tag.putInt("counter", 8);
        Value saved = Value.load(object.save());
        assertEquals(object, saved);
        assertEquals(value, DefinitionValues.fields(saved).get("signals"));
        Value.Data data = (Value.Data) ((Value.Sequence) value).values().get(5);
        assertEquals(7.0, ((Map<?, ?>) DefinitionValues.readout(data)).get("counter"));
    }

    @Test
    public void signalValidationChecksEachAxisAndToleratesHalfAStepOfFeedback() {
        assertEquals(new BlockPos(-2, 3, 5), Value.blockPosition(Value.of(-2, 3, 5)).orElseThrow());
        assertTrue(Value.blockPosition(Value.of(-2, 3.5, 5)).isEmpty());
        assertTrue(Value.blockPosition(Value.of(-2, 3)).isEmpty());
        assertTrue(SignalType.BLOCK_POSITION.agrees(Value.of(-2, 3, 5), Value.of(-2, 3.5, 5)));
        assertFalse(SignalType.BLOCK_POSITION.agrees(Value.of(-2, 3, 5), Value.of(-2, 3.51, 5)));
        assertTrue(SignalType.PULSE.agrees(Value.PULSE, Value.of(false)));
        assertTrue(SignalType.BOOL.check(Value.PULSE).isPresent());
    }

    @Test
    public void triggerSettingsAndBackoffSurviveReload() {
        var retry = new Trigger.Retry(6, 35);
        var conditional = new Trigger.Condition("pump", Map.of("powered", Value.of(true)),
            Optional.empty(), 60, 80, 2, Optional.empty(), retry);
        for (Trigger trigger : List.of(conditional, new Trigger.Schedule("pump", 9000, retry),
                new Trigger.Manual("pump", retry), new Trigger.Demand("pump"), new Trigger.Standing("pump"))) {
            assertEquals(trigger, Trigger.load(trigger.save()));
        }
        assertEquals(140L, Trigger.load(conditional.save()).retry().delay(2));
    }
}

package io.github.izakyl.folkways.vanilla.shiproom;

import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.control.Reading;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

record WinchControl(WorldPos anchor, String part, WinchBlockEntity drum) implements Signal {
    static void install() {
        Controls.register(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "winch"),
            Controls.SPECIFIC, (level, pos) -> level.getBlockEntity(pos.block(level)) instanceof WinchBlockEntity drum
                ? List.of(new WinchControl(pos, "lower", drum), new WinchControl(pos, "raise", drum)) : List.of());
    }

    @Override
    public SignalType type() {
        return SignalType.PULSE;
    }

    @Override
    public Cost cost() {
        return Cost.REMOTE;
    }

    @Override
    public Write write(ServerLevel level, Mob writer, Value value) {
        if (!(value instanceof Value.Pulse)) return Write.REFUSED;
        if (drum.moving()) return Write.BUSY;
        return drum.start(part.equals("raise")) ? Write.WRITTEN : Write.REFUSED;
    }

    @Override
    public Map<String, Reading> readings() {
        return Map.of(
            "state", level -> Optional.of(new Value.Text(drum.state())),
            "length", level -> Optional.of(Value.of(drum.length())),
            "riders", level -> Optional.of(Value.of(drum.riders().size())),
            "basket", Reading.worldPoint(level -> {
                var floor = drum.floor();
                return Optional.of(Value.of(floor.x, floor.y, floor.z));
            }));
    }
}

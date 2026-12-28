package io.github.izakyl.folkways.vanilla.droppod;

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

record GateControl(WorldPos anchor, LauncherBlockEntity gate) implements Signal {
    static void install() {
        Controls.register(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "drop_pod_launcher"),
            Controls.SPECIFIC, (level, pos) -> pos.in(level)
                && level.getBlockEntity(pos.block(level)) instanceof LauncherBlockEntity launcher
                && DropPodLauncher.lower(launcher.getBlockState())
                ? List.of(new GateControl(pos, launcher)) : List.of());
    }

    @Override
    public String part() {
        return "fire";
    }

    @Override
    public SignalType type() {
        return SignalType.PULSE;
    }

    @Override
    public Write write(ServerLevel level, Mob writer, Value value) {
        if (writer == null || !(value instanceof Value.Pulse) || !gate.loaded() || gate.blocked()) return Write.REFUSED;
        gate.fire();
        return gate.loaded() ? Write.REFUSED : Write.WRITTEN;
    }

    @Override
    public Map<String, Reading> readings() {
        return Map.of(
            "loaded", level -> Optional.of(Value.of(gate.loaded())),
            "blocked_below", level -> Optional.of(Value.of(gate.blocked())),
            "kind", level -> Optional.of(new Value.Text(gate.pod().map(pod -> pod.kind().id).orElse(""))),
            "payload", level -> Optional.of(new Value.Text(gate.pod().map(pod -> pod.getFirstPassenger() == null
                ? pod.cargo() : pod.getFirstPassenger().getUUID().toString()).orElse(""))),
            "landing", Reading.worldPoint(level -> {
                var point = gate.landing();
                return Optional.of(Value.of(point.x, point.y, point.z));
            }));
    }
}

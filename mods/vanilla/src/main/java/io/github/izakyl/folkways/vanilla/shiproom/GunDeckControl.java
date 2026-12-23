package io.github.izakyl.folkways.vanilla.shiproom;

import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.control.Control;
import io.github.izakyl.folkways.core.facility.api.control.Reading;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.work.api.BlockSeats;
import io.github.izakyl.folkways.core.work.api.Seating;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

record GunDeckControl(WorldPos anchor, String part, GunDirectorBlockEntity director) implements Signal {
    private static final SignalType.Real AXIS = new SignalType.Real(-30_000_000, 30_000_000, 0);
    private static final SignalType POINT = new SignalType.Vector(List.of(AXIS, AXIS, AXIS));

    static void install() {
        Controls.register(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "gun_deck"),
            Controls.SPECIFIC, (level, pos) -> level.getBlockEntity(pos.block(level)) instanceof GunDirectorBlockEntity gun
                ? List.of(new GunDeckControl(pos, "fire", gun), new GunDeckControl(pos, "aim", gun)) : List.of());
    }

    @Override
    public SignalType type() {
        return part.equals("aim") ? POINT : SignalType.PULSE;
    }

    @Override
    public int pressTimeout() {
        return 1240;
    }

    @Override
    public Write press(ServerLevel level, Mob writer, Consumer<Write> settled) {
        return press(level, writer, Value.PULSE, settled);
    }

    @Override
    public Write press(ServerLevel level, Mob writer, Value target, Consumer<Write> settled) {
        var result = write(level, writer, target);
        if (result == Write.WRITTEN) director.whenReady(settled);
        return result;
    }

    @Override
    public Object leaseKey() {
        return anchor;
    }

    @Override
    public Optional<Component> unavailable(ServerLevel level) {
        return director.mount(level).isPresent() ? Optional.empty()
            : Optional.of(Component.translatable("folkways.facility.invalid.gun_mount"));
    }

    // A Create seat only has an entity once boarded. Approach its footings, then take it on entry.
    @Override
    public Optional<Stances> stance(ServerLevel level) {
        return Control.reach(level, director.seat(level).orElse(anchor));
    }

    @Override
    public boolean enter(Mob writer) {
        // An operator at a covering post stays in that post's seat.
        if (writer == null) return false;
        if (writer.isPassenger()) return true;
        var level = (ServerLevel) writer.level();
        var seat = director.seat(level).orElse(null);
        if (seat == null) return true;
        var cell = seat.block(level);
        var adapter = BlockSeats.at(level, cell).orElseThrow();
        if (!adapter.sit(level, cell, writer)) return false;
        director.gunner = writer.getUUID();
        return Seating.sit(level, writer, new Stances.Seat(writer.getVehicle().getUUID(), 0));
    }

    @Override
    public void leave(Mob writer) {
        if (writer != null && writer.getUUID().equals(director.gunner)) {
            director.gunner = null;
            Seating.rise(writer);
        }
    }

    @Override
    public Write write(ServerLevel level, Mob writer, Value value) {
        if (writer == null || check(value).isPresent()) return Write.REFUSED;
        if (director.busy()) return Write.BUSY;
        return director.mount(level).map(mount -> value instanceof Value.Vector point
            ? director.aim(level, mount, writer, point) : director.fire(level, mount, writer)).orElse(Write.REFUSED);
    }

    @Override
    public Map<String, Reading> readings() {
        return Map.of(
            "loaded", level -> director.mount(level).map(at -> Value.of(GunMount.loaded(level, at))),
            "ammo", level -> director.gun(level).map(gun -> Value.of(gun.ammo())),
            "aim", Reading.worldPoint(level -> director.gun(level).flatMap(GunMount::impact)),
            "reach", level -> director.gun(level).map(gun -> Value.of(gun.reach())),
            "busy", level -> Optional.of(Value.of(director.busy())));
    }
}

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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

record BombBayControl(WorldPos anchor, BombRackBlockEntity rack) implements Signal {
    static void install(IEventBus bus) {
        Controls.register(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "bomb_bay"),
            Controls.SPECIFIC, (level, pos) -> level.getBlockEntity(pos.block(level)) instanceof BombRackBlockEntity rack
                ? List.of(new BombBayControl(pos, rack)) : List.of());
        bus.addListener(RegisterCapabilitiesEvent.class, event ->
            event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,
                ShipRoomContent.BOMB_RACK_ENTITY.get(), (rack, side) -> rack.inventory));
        if (FMLEnvironment.dist.isClient()) BombRackRenderer.install(bus);
    }

    @Override
    public String part() {
        return "release";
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
        return value instanceof Value.Pulse && rack.release(level) ? Write.WRITTEN : Write.REFUSED;
    }

    @Override
    public Map<String, Reading> readings() {
        return Map.of(
            "loaded", level -> Optional.of(Value.of(rack.bombs() > 0)),
            "bombs", level -> Optional.of(Value.of(rack.bombs())),
            "impact", Reading.worldPoint(level -> {
                var point = rack.impact(level);
                return Optional.of(Value.of(point.x, point.y, point.z));
            }));
    }
}

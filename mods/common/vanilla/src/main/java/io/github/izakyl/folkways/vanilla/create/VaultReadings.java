package io.github.izakyl.folkways.vanilla.create;

import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.control.Reading;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.shell.create.VaultSlots;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

public record VaultReadings(WorldPos anchor) implements Signal {
    public static void install() {
        var cargo = PlatformIds.of("folkways_vanilla", "cargo_hold");
        Controls.register(cargo, Controls.SPECIFIC, (level, pos) -> controller(level, pos.block(level))
            ? List.of(new VaultReadings(pos)) : List.of());
    }

    @Override
    public String part() {
        return "hold";
    }

    @Override
    public Map<String, Reading> readings() {
        return Map.of("items", world -> total(world, anchor, false),
            "capacity", world -> total(world, anchor, true));
    }

    private static boolean controller(ServerLevel level, BlockPos cell) {
        return level.getBlockEntity(cell) instanceof ItemVaultBlockEntity vault && vault.isController();
    }

    private static Optional<Value> total(ServerLevel level, WorldPos pos, boolean capacity) {
        long count = VaultSlots.total(level, pos.block(level), capacity);
        return count < 0 ? Optional.empty() : Optional.of(Value.of(count));
    }

    @Override
    public SignalType type() {
        return SignalType.DATA;
    }

    @Override
    public boolean direct() {
        return false;
    }

    @Override
    public Write write(ServerLevel level, Mob writer, Value value) {
        return Write.REFUSED;
    }
}

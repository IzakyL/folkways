package io.github.izakyl.folkways.airline;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.LandingSites;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

final class AirportPanel {
    private final BlockPos fixed;
    private BlockPos selected;
    private BlockPos requested;
    private Airport lastAirport;
    private boolean lastScanning;
    private long lastFacilities = -40;
    private CompoundTag lastReading = new CompoundTag();

    AirportPanel(BlockPos fixed) {
        this.fixed = fixed;
    }

    void connect(PanelSession session) {
        ServerPlayer player = session.player();
        session.watch("airport", () -> reading(player));
        session.action("rename", request -> applyRename(player, request));
        session.action("rescan", () -> selected(player).ifPresent(pos -> Airports.request(player.serverLevel(), pos)));
        if (fixed == null) {
            session.action("previous", () -> change(player, -1));
            session.action("next", () -> change(player, 1));
        }
    }

    private List<BlockPos> held(ServerPlayer player, ServerLevel level) {
        return Pages.colonyOf(player).map(colony -> colony.view(level).blocks(AirportColony.TOWER).stream()
            .filter(pos -> Airports.validTower(level, pos)).map(pos -> Airports.at(level, pos)
                .map(Airport::tower).orElse(pos)).distinct().sorted(BlockPos::compareTo).toList()).orElseGet(List::of);
    }

    private Optional<BlockPos> selected(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (fixed != null) {
            return Airports.validTower(level, fixed) && player.distanceToSqr(fixed.getCenter()) <= 64
                ? Optional.of(fixed) : Optional.empty();
        }
        List<BlockPos> towers = held(player, level);
        if (selected == null || !towers.contains(selected)) {
            selected = towers.isEmpty() ? null : towers.get(0);
        }
        return Optional.ofNullable(selected);
    }

    private void change(ServerPlayer player, int direction) {
        List<BlockPos> towers = held(player, player.serverLevel());
        if (!towers.isEmpty()) {
            int index = Math.max(0, towers.indexOf(selected));
            selected = towers.get(Math.floorMod(index + direction, towers.size()));
        }
    }

    boolean applyRename(ServerPlayer player, CompoundTag request) {
        if (!request.contains("tower") || !request.contains("before") || !request.contains("name")) {
            return false;
        }
        Optional<Airport> current = selected(player).flatMap(pos -> Airports.at(player.serverLevel(), pos));
        if (current.isEmpty() || current.get().tower().asLong() != request.getLong("tower")
                || !current.get().name().equals(request.getString("before"))) {
            return false;
        }
        return rename(player, request.getString("name"));
    }

    boolean rename(ServerPlayer player, String next) {
        Optional<BlockPos> tower = selected(player);
        ServerLevel level = player.serverLevel();
        if (tower.isEmpty() || !canRename(player, tower.get())) {
            return false;
        }
        Airports.rename(level, tower.get(), next);
        return true;
    }

    private static boolean canRename(ServerPlayer player, BlockPos pos) {
        if (!Airports.validTower(player.serverLevel(), pos)) {
            return false;
        }
        WorldPos cell = WorldPos.of(player.serverLevel(), pos);
        for (Colony colony : Colonies.all(player.level().getServer())) {
            if (colony.claimAt(cell).isPresent()) {
                return Books.keeps(player, colony.id());
            }
        }
        return true;
    }

    CompoundTag reading(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Optional<BlockPos> tower = selected(player);
        if (tower.isEmpty()) {
            return new CompoundTag();
        }
        if (!tower.get().equals(requested)) {
            Airports.request(level, tower.get());
            requested = tower.get();
        }
        Airport airport = Airports.at(level, tower.get()).orElseThrow();
        boolean scanning = Airports.scanning(level, tower.get());
        if (!airport.equals(lastAirport) || scanning != lastScanning) {
            lastAirport = airport;
            lastScanning = scanning;
            lastReading = AirportData.write(airport);
            lastFacilities = -40;
            lastReading.putBoolean("scanning", scanning);
            lastReading.putBoolean("pending", AirportRegistry.of(level).pending(tower.get()));
            lastReading.putBoolean("incomplete", airport.flaws().stream()
                .anyMatch(problem -> problem.kind() == AirportFlaw.UNLOADED));
        }
        if (level.getGameTime() - lastFacilities >= 40) {
            lastFacilities = level.getGameTime();
            var accessories = new ListTag();
            String prefix = WorldSpaces.at(level, airport.tower())
                + "/runway/";
            for (var site : LandingSites.in(level)) {
                if (!site.id().startsWith(prefix)) {
                    continue;
                }
                for (var catapult : site.catapults()) {
                    CompoundTag row = new CompoundTag();
                    row.putLong("threshold", site.position().block(level).below().asLong());
                    row.putString("start", catapult.start().cell().toShortString());
                    row.putString("controller", catapult.controller().cell().toShortString());
                    row.putInt("length", catapult.length());
                    row.putInt("power", catapult.power());
                    row.putDouble("speed", catapult.shuttleExitSpeed());
                    accessories.add(row);
                }
            }
            lastReading = lastReading.copy();
            lastReading.put("catapults", accessories);
        }
        return lastReading;
    }
}

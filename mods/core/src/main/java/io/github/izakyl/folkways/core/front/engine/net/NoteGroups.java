package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

final class NoteGroups {
    private NoteGroups() {
    }

    static List<Placards.Note> assign(Level level, Colony colony, List<Placards.Note> notes) {
        if (notes.isEmpty()) {
            return notes;
        }
        List<Footprint> buildings = new ArrayList<>();
        for (var building : Buildings.all(colony)) {
            building.stored(level).ifPresent(cells -> BoundingBox.encapsulatingPositions(cells).ifPresent(bounds -> {
                Component name = building.name().isBlank() ? Component.translatable("folkways.cards.group.building")
                    : Component.literal(building.name());
                buildings.add(new Footprint(new Placards.Group(building.id(), name), bounds, cells));
            }));
        }

        // Keep note order while numbering only the ships that need a card, in UUID order.
        var result = new ArrayList<>(notes);
        var ships = new TreeMap<UUID, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            var building = buildings.stream().filter(b -> b.contains(note.site())).findFirst();
            if (building.isPresent()) {
                result.set(i, grouped(note, building.get().group));
            } else {
                var frame = WorldSpaces.containing(level, note.site());
                if (frame.isPresent()) {
                    ships.computeIfAbsent(frame.get().id(), ignored -> new ArrayList<>()).add(i);
                }
            }
        }
        int index = 0;
        for (var ship : ships.entrySet()) {
            var name = Component.translatable("folkways.cards.group.ship", letter(index++));
            var group = new Placards.Group(ship.getKey(), name);
            for (int i : ship.getValue()) {
                result.set(i, grouped(notes.get(i), group));
            }
        }
        return result;
    }

    private static Placards.Note grouped(Placards.Note note, Placards.Group group) {
        return new Placards.Note(note.id(), note.site(), note.at(), note.controlAt(), note.build(), note.control(),
            note.warns(), Optional.of(group));
    }

    static String letter(int index) {
        return index < 26 ? Character.toString('A' + index) : Integer.toString(index + 1);
    }

    private static final class Footprint {
        private final Placards.Group group;
        private final BoundingBox bounds;
        private final List<BlockPos> cells;
        private Set<BlockPos> positions;

        Footprint(Placards.Group group, BoundingBox bounds, List<BlockPos> cells) {
            this.group = group;
            this.bounds = bounds;
            this.cells = cells;
        }

        boolean contains(BlockPos site) {
            if (!bounds.isInside(site)) {
                return false;
            }
            if (positions == null) {
                positions = new HashSet<>(cells);
            }
            return positions.contains(site);
        }
    }
}

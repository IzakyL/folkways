package io.github.izakyl.folkways.core.work.internal;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.KitRules;
import io.github.izakyl.folkways.core.colony.api.PackKeeps;
import io.github.izakyl.folkways.core.colony.api.PackPlans;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfile;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Licences;
import io.github.izakyl.folkways.core.resident.api.TaskTools;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Amount;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class Kit {

    private final Set<ItemSpec> specs;
    private final List<Amount> kept;
    private final List<PackPlans.Planned> planned;
    private final UUID resident;

    private Kit(Set<ItemSpec> specs, List<Amount> kept, List<PackPlans.Planned> planned, UUID resident) {
        this.specs = specs;
        this.kept = kept;
        this.planned = planned;
        this.resident = resident;
    }

    public static Kit of(Colony colony, Body body) {
        List<EquipmentProfile.Entry> carried = colony.service(EquipmentProfiles.ID, EquipmentProfiles.class)
            .flatMap(profiles -> profiles.assigned(body.id())).map(EquipmentProfile::carried).orElseGet(List::of);
        Licences can = body.licences();
        Set<ItemSpec> wanted = new LinkedHashSet<>();
        for (Vocation vocation : Vocations.all()) {
            if (can.of(vocation).isPresent() && !body.kind().worksBarehanded(vocation.id())) {
                for (ItemSpec tool : vocation.kit()) {
                    if (carried.stream().noneMatch(entry ->
                        !Collections.disjoint(Goods.members(tool), Goods.members(entry.items())))) {
                        allowed(colony, vocation, tool).ifPresent(wanted::add);
                    }
                }
            }
        }
        return new Kit(Set.copyOf(wanted), PackKeeps.of(colony, body), PackPlans.of(colony, body), body.id());
    }

    // The part of a kit's tool the colony lets its residents take up; nothing, when it allows none of it.
    private static Optional<ItemSpec> allowed(Colony colony, Vocation vocation, ItemSpec tool) {
        Set<Item> named = new LinkedHashSet<>();
        collect(tool, named);
        List<ItemSpec> kept = named.stream()
            .filter(item -> KitRules.allows(colony, vocation, item)
                && !io.github.izakyl.folkways.core.work.support.Tools.sharedItem(item.getDefaultInstance()))
            .map(item -> ItemSpec.of(BuiltInRegistries.ITEM.getKey(item)))
            .toList();
        if (kept.size() == named.size()) {
            return Optional.of(tool);
        }
        return kept.isEmpty() ? Optional.empty() : Optional.of(ItemSpec.anyOf(kept));
    }

    private static void collect(ItemSpec tool, Set<Item> into) {
        tool.item().map(BuiltInRegistries.ITEM::get).ifPresent(into::add);
        tool.tag().ifPresent(tag -> BuiltInRegistries.ITEM.getTagOrEmpty(tag).forEach(held -> into.add(held.value())));
        tool.anyOf().forEach(one -> collect(one, into));
    }

    public List<ItemSpec> specs() {
        return List.copyOf(specs);
    }

    public static long carried(Body body, ItemSpec spec) {
        return Goods.countIn(body.pack(), spec);
    }

    /** Whether the resident could use this as a tool of its trades or has it on loan, spares included. */
    public boolean holds(ItemStack stack) {
        if (stack.isEmpty() || TaskTools.holds(resident, stack)) {
            return true;
        }
        for (ItemSpec spec : specs) {
            if (Goods.matches(stack, spec)) {
                return true;
            }
        }
        return false;
    }

    public List<ItemStack> inPack(Body body) {
        return inPack(body.pack().contents());
    }

    public List<ItemStack> inPack(List<ItemStack> contents) {
        List<ItemStack> found = new ArrayList<>();
        for (ItemStack stack : contents) {
            if (holds(stack)) {
                found.add(stack.copy());
            }
        }
        return List.copyOf(found);
    }

    /** What the pack holds beyond what the resident keeps there, `planned` naming the part work already has. */
    public record Cargo(List<ItemStack> stacks, List<PackPlans.Planned> planned) {
    }

    public List<ItemStack> cargoIn(Body body) {
        return cargoIn(body.pack().contents());
    }

    public List<ItemStack> cargoIn(List<ItemStack> contents) {
        return split(contents).stacks();
    }

    /** The cargo no work is known to need: what may be put away or given to new work. */
    public List<ItemStack> looseIn(Body body) {
        Cargo cargo = split(body.pack().contents());
        return without(cargo.stacks(), cargo.planned());
    }

    private static List<ItemStack> without(List<ItemStack> stacks, List<PackPlans.Planned> planned) {
        long[] left = planned.stream().mapToLong(PackPlans.Planned::count).toArray();
        List<ItemStack> loose = new ArrayList<>();
        for (ItemStack stack : stacks) {
            int off = 0;
            for (int at = 0; at < left.length && off < stack.getCount(); at++) {
                if (left[at] > 0 && Goods.matches(stack, planned.get(at).goods())) {
                    int used = (int) Math.min(left[at], stack.getCount() - off);
                    left[at] -= used;
                    off += used;
                }
            }
            if (off < stack.getCount()) {
                loose.add(stack.copyWithCount(stack.getCount() - off));
            }
        }
        return List.copyOf(loose);
    }

    // The goods of work under way come first: a tool on loan, then what a ledger holds for its work. Of the rest the
    // resident keeps one tool of each kind its trades use and the goods named for it. All of it is counted off the
    // first stacks that match, so one cell may hold some of each.
    public Cargo split(List<ItemStack> contents) {
        List<ItemStack> found = new ArrayList<>();
        List<PackPlans.Planned> booked = new ArrayList<>();
        Set<ItemSpec> tools = new LinkedHashSet<>(specs);
        long[] due = planned.stream().mapToLong(PackPlans.Planned::count).toArray();
        long[] left = kept.stream().mapToLong(Amount::count).toArray();
        for (ItemStack stack : contents) {
            if (stack.isEmpty()) {
                continue;
            }
            var loan = TaskTools.loanOf(resident, stack);
            if (loan.isPresent()) {
                booked.add(new PackPlans.Planned(loan.get(), Goods.specOf(stack), stack.getCount()));
                found.add(stack.copy());
                continue;
            }
            if (TaskTools.holds(resident, stack)) {
                continue;
            }
            int used = 0;
            for (int at = 0; at < due.length && used < stack.getCount(); at++) {
                if (due[at] > 0 && Goods.matches(stack, planned.get(at).goods())) {
                    int off = (int) Math.min(due[at], stack.getCount() - used);
                    due[at] -= off;
                    used += off;
                    booked.add(new PackPlans.Planned(planned.get(at).owner(), Goods.specOf(stack), off));
                }
            }
            int free = stack.getCount() - used;
            // A single tool may serve several trades.
            int keeps = free > 0 && tools.removeIf(tool -> Goods.matches(stack, tool)) ? 1 : 0;
            for (int at = 0; at < left.length && keeps < free; at++) {
                if (left[at] > 0 && Goods.matches(stack, kept.get(at).spec())) {
                    int off = (int) Math.min(left[at], free - keeps);
                    left[at] -= off;
                    keeps += off;
                }
            }
            if (keeps < stack.getCount()) {
                found.add(stack.copyWithCount(stack.getCount() - keeps));
            }
        }
        return new Cargo(List.copyOf(found), List.copyOf(booked));
    }
}

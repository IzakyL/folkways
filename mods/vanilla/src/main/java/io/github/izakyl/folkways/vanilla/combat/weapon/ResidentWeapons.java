package io.github.izakyl.folkways.vanilla.combat.weapon;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Loadouts;
import io.github.izakyl.folkways.core.combat.api.ShotPlanning;
import io.github.izakyl.folkways.core.combat.api.Trajectories;
import io.github.izakyl.folkways.core.combat.api.WeaponAdapter;
import io.github.izakyl.folkways.core.combat.api.WeaponAttack;
import io.github.izakyl.folkways.core.combat.api.WeaponRules;
import io.github.izakyl.folkways.core.combat.api.Weapons;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.ToolNeed;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.solve.api.Ballistics;
import io.github.izakyl.folkways.vanilla.patrol.PatrolContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

public final class ResidentWeapons {
    private static final ResourceLocation PATROLLING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "patrolling");
    private static final ToolNeed LEGACY_MELEE = new ToolNeed.Tagged(Tags.Items.MELEE_WEAPON_TOOLS);

    public static final WeaponAdapter BOW = new NativeAdapter(NativeWeaponAttack.Kind.BOW, 15);
    public static final WeaponAdapter CROSSBOW = new NativeAdapter(NativeWeaponAttack.Kind.CROSSBOW, 8);
    public static final WeaponAdapter MELEE = new NativeAdapter(NativeWeaponAttack.Kind.MELEE, 4.5);

    private record Candidate(WeaponAdapter adapter, ItemStack stack, ItemSpec items) {
        boolean ranged() {
            return Loadouts.using(stack).map(provider -> provider.ranged(stack)).orElseGet(adapter::ranged);
        }

        double range(Worker worker) {
            double reach = Loadouts.using(stack)
                .map(provider -> provider.range(stack))
                .orElseGet(() -> adapter.range(worker, stack));
            return WeaponRules.range(worker, stack, reach + (ranged() ? 0 : MountedMelee.reach(worker.body())));
        }
    }

    private ResidentWeapons() {
    }

    public static boolean planned(Colony colony, Worker worker, Entity target) {
        return planned(colony, worker, target, false);
    }

    public static boolean planned(Colony colony, Worker worker, Entity target, boolean rangedOnly) {
        var candidate = adapter(worker, target, rangedOnly).filter(Candidate::ranged);
        if (candidate.isEmpty()) {
            return !rangedOnly;
        }
        var body = worker.body();
        var level = (ServerLevel) body.level();
        Vec3 to = target.getBoundingBox().getCenter();
        ItemStack weapon = candidate.get().stack();
        if (!(weapon.getItem() instanceof ProjectileWeaponItem)) {
            return ShotPlanning.avoidsColony(level, colony, body, List.of(body.getEyePosition(), to), .35, 0);
        }
        Vec3 muzzle = body.getEyePosition().subtract(0, .1, 0);
        Vec3 offset = target.position().add(0, target.getBbHeight() / 3, 0).subtract(muzzle);
        double horizontal = offset.horizontalDistance();
        var aim = new Ballistics.Aim(Math.toDegrees(Math.atan2(offset.z, offset.x)) - 90,
            Math.toDegrees(Math.atan2(offset.y + horizontal * .2, horizontal)));
        var charged = weapon.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        boolean firework = charged.getItems().stream().anyMatch(stack -> stack.is(Items.FIREWORK_ROCKET));
        double speed = weapon.getItem() instanceof CrossbowItem ? CrossbowItem.MOB_ARROW_POWER : 3;
        var flight = new Ballistics.Model(speed, firework ? 0 : .05, firework ? 1 : .99);
        var path = Trajectories.trace(level, new Trajectories.Launch(muzzle, aim, flight), to);
        return path.endsAtMark() && ShotPlanning.avoidsColony(level, colony, body, path.points(), .35,
            charged.getItems().size() > 1 ? Math.tan(Math.toRadians(10)) : .0173, firework ? 5 : 0);
    }

    public static void install() {
        Weapons.registerFallback(ResourceLocation.withDefaultNamespace("bow"), BOW);
        Weapons.registerFallback(ResourceLocation.withDefaultNamespace("crossbow"), CROSSBOW);
        Weapons.registerFallback(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "melee"), MELEE);
    }

    public static List<ItemStack> carried(ResidentEntity body) {
        List<ItemStack> stacks = new ArrayList<>();
        if (body.weaponDrawn()) {
            stacks.add(body.getMainHandItem());
        }
        stacks.addAll(body.pack().contents());
        return List.copyOf(stacks);
    }

    /** Explicit physical cleanup used by work nodes after stopping their attack. */
    public static void holster(Worker worker) {
        if (worker.body() instanceof ResidentEntity resident) {
            resident.holsterWeapon();
        }
    }

    public static boolean armed(Worker worker) {
        if (!(worker.body() instanceof ResidentEntity)) {
            return barehanded(worker) || !worker.held(LEGACY_MELEE).isEmpty();
        }
        return permitted(worker) && !awaitingSupply(worker)
            && (profile(worker).isEmpty() || adapter(worker, null).isPresent() || barehanded(worker));
    }

    public static boolean awaitingSupply(Worker worker) {
        return supplies(worker).filter(value -> value.awaitingWeapon(worker.resident().id())).isPresent();
    }

    public static boolean ranged(Worker worker) {
        if (!(worker.body() instanceof ResidentEntity)) {
            return false;
        }
        return adapter(worker, null).filter(candidate -> candidate.ranged()).isPresent();
    }

    public static double range(Worker worker) {
        if (!(worker.body() instanceof ResidentEntity)) {
            return 4.5;
        }
        return adapter(worker, null).map(candidate -> candidate.range(worker))
            .orElseGet(() -> 4.5 + MountedMelee.reach(worker.body()));
    }

    /** The carried weapon that would be selected for this duty, without drawing it from the pack. */
    public static Optional<ItemStack> presentation(Worker worker, Entity target) {
        if (!(worker.body() instanceof ResidentEntity body)) {
            return Optional.empty();
        }
        if (body.hasActiveAttack() || !permitted(worker)) {
            return Optional.of(ItemStack.EMPTY);
        }
        Optional<Candidate> desired = adapter(worker, target);
        for (int slot = 0; slot < worker.pack().getContainerSize(); slot++) {
            ItemStack stack = worker.pack().getItem(slot);
            for (WeaponAdapter adapter : Weapons.adapters()) {
                if (WeaponRules.permitsApproach(worker, target, stack)
                    && selectable(worker, stack, adapter, desired, false)) {
                    return Optional.of(stack);
                }
            }
        }
        return Optional.of(ItemStack.EMPTY);
    }

    public static Optional<WeaponAttack> open(Worker worker) {
        // Other ResidentKinds retain Core ToolUse combat until their own native hand ownership is
        // adapted.
        if (!(worker.body() instanceof ResidentEntity)) {
            return Optional.empty();
        }
        if (!permitted(worker)) {
            return Optional.empty();
        }
        return open(worker, null);
    }

    private static boolean barehanded(Worker worker) {
        return ResidentKinds.barehanded(worker.resident().kind(), Optional.of(Vocations.required(PATROLLING)));
    }

    private static Optional<PatrolSupplies> supplies(Worker worker) {
        return worker.body() instanceof ResidentEntity resident && resident.level() instanceof ServerLevel level
            ? resident.colonyId()
            .flatMap(id -> Colonies.of(level.getServer(), id))
            .flatMap(PatrolContent::suppliesOf)
            : Optional.empty();
    }

    public static boolean permitted(Worker worker) {
        return supplies(worker).map(supplies -> supplies.profiles().assigned(worker.resident().id()).isPresent()).orElse(true);
    }

    public static boolean ranged(Worker worker, Entity target) {
        return adapter(worker, target).filter(candidate -> candidate.ranged()).isPresent();
    }

    public static boolean indirect(Worker worker, Entity target) {
        return adapter(worker, target)
            .flatMap(candidate -> Loadouts.using(candidate.stack())
                .map(provider -> provider.indirect(candidate.stack())))
            .orElse(false);
    }

    public static boolean longRange(Worker worker, Entity target) {
        return adapter(worker, target).filter(Candidate::ranged)
            .flatMap(candidate -> Loadouts.using(candidate.stack())
                .map(provider -> provider.longRange(candidate.stack())))
            .orElse(false);
    }

    public static double range(Worker worker, Entity target) {
        return adapter(worker, target).map(candidate -> candidate.range(worker))
            .orElseGet(() -> 4.5 + MountedMelee.reach(worker.body()));
    }

    public static Optional<WeaponAttack> open(Worker worker, Entity target) {
        return Optional.ofNullable(select(worker, target, null));
    }

    /** Holster the old weapon before opening another; only the current work node advances either attack. */
    public static WeaponAttack select(Worker worker, Entity target, WeaponAttack current) {
        if (current != null && !WeaponRules.permits(
            worker, target, worker.body().getMainHandItem())) {
            current.stop();
            holster(worker);
            current = null;
        }
        if (worker.body() instanceof ResidentEntity body && current == null && body.hasActiveAttack()) {
            return null;
        }
        Optional<Candidate> desired = adapter(worker, target);
        WeaponAttack selected = select(worker, target, current, desired, false);
        return selected != null || !permitted(worker) || profile(worker).isPresent() || !barehanded(worker)
            ? selected : WeaponRules.permits(
                worker, target, ItemStack.EMPTY) ? NativeWeaponAttack.barehanded(worker) : null;
    }

    public static WeaponAttack selectRanged(Worker worker, Entity target, WeaponAttack current) {
        return select(worker, target, current, adapter(worker, target, true), true);
    }

    public static double rangedRange(Worker worker, Entity target) {
        return adapter(worker, target, true).map(candidate -> candidate.range(worker)).orElse(0.0);
    }

    public static boolean rangedIndirect(Worker worker, Entity target) {
        return adapter(worker, target, true).flatMap(candidate -> Loadouts.using(candidate.stack())
            .map(provider -> provider.indirect(candidate.stack()))).orElse(false);
    }

    private static WeaponAttack select(Worker worker, Entity target, WeaponAttack current, Optional<Candidate> desired,
                                        boolean rangedOnly) {
        if (!(worker.body() instanceof ResidentEntity body) || !permitted(worker)) {
            if (current != null) {
                current.stop();
                holster(worker);
            }
            return null;
        }
        if (current != null && current.state() != WeaponAttack.State.STOPPED
            && body.isActiveAttack(current)
            && WeaponRules.permits(worker, target, body.getMainHandItem())
            && (profile(worker).isEmpty() || desired.filter(candidate ->
                candidate.adapter().accepts(body.getMainHandItem())
                    && Goods.matches(body.getMainHandItem(), candidate.items())).isPresent())) {
            return current;
        }
        if (current != null) {
            current.stop();
            holster(worker);
        }
        for (int slot = 0; slot < worker.pack().getContainerSize(); slot++) {
            ItemStack stack = worker.pack().getItem(slot);
            for (WeaponAdapter adapter : Weapons.adapters()) {
                if (!WeaponRules.permits(worker, target, stack)
                    || !selectable(worker, stack, adapter, desired, rangedOnly)) {
                    continue;
                }
                Optional<WeaponAttack> opened = adapter.open(worker, stack);
                if (opened.isPresent()) {
                    return opened.get();
                }
            }
        }
        colony(body).ifPresent(colony -> colony.inventoryFeedback().changedResident(body.id()));
        supplies(worker).ifPresent(value -> value.weaponFailed(body.id()));
        return null;
    }

    private static boolean selectable(Worker worker, ItemStack stack, WeaponAdapter adapter,
                                      Optional<Candidate> desired, boolean rangedOnly) {
        return adapter.accepts(stack) && (!rangedOnly || adapter.ranged())
            && (desired.isEmpty() || desired.get().adapter().equals(adapter)
                && Goods.matches(stack, desired.get().items()))
            && (profile(worker).isEmpty() || desired.isPresent())
            && adapter.usable(worker, stack)
            && Loadouts.using(stack).map(provider -> provider.usable(worker, stack)).orElse(true);
    }

    private static Optional<Candidate> adapter(Worker worker, Entity target) {
        return adapter(worker, target, false);
    }

    private static Optional<Candidate> adapter(Worker worker, Entity target, boolean rangedOnly) {
        List<Candidate> candidates = new ArrayList<>(candidates(worker));
        candidates.removeIf(candidate -> !WeaponRules.permitsApproach(
            worker, target, candidate.stack()));
        if (rangedOnly) {
            candidates.removeIf(candidate -> !candidate.ranged());
        }
        if (target == null) {
            return candidates.stream().findFirst();
        }
        double distance = worker.body().distanceTo(target);
        boolean sight = worker.body().hasLineOfSight(target);
        return candidates.stream()
            .min(
            Comparator.comparingInt(
            candidate -> {
                double meleeReach = candidate.ranged() ? 4.5 + MountedMelee.reach(worker.body()) : candidate.range(worker);
                if (distance <= meleeReach) {
                    return candidate.ranged() ? 1 : 0;
                }
                if (!candidate.ranged()) {
                    return 2;
                }
                boolean indirect = Loadouts.using(candidate.stack())
                    .map(provider -> provider.indirect(candidate.stack())).orElse(false);
                return sight || indirect ? distance <= candidate.range(worker) ? 0 : 1 : 3;
            }));
    }

    private static Optional<Colony> colony(ResidentEntity body) {
        return body.level() instanceof ServerLevel level
            ? body.colonyId().flatMap(id -> Colonies.of(level.getServer(), id)) : Optional.empty();
    }

    private static Optional<LoadoutProfile> profile(Worker worker) {
        return supplies(worker).flatMap(value -> value.profiles().assigned(worker.resident().id()));
    }

    private static List<Candidate> candidates(Worker worker) {
        List<Candidate> result = new ArrayList<>();
        profile(worker).ifPresent(profile -> {
            for (LoadoutProfile.Entry entry : profile.entries()) {
                if (entry.kind() != LoadoutProfile.Kind.WEAPON) {
                    continue;
                }
                for (ItemStack stack : LoadoutProfile.samples(entry.items())) {
                    // Prefer an adapter this body can use now (an extension may refuse a mounted rider),
                    // so a declined extension falls back to the next adapter instead of disarming the profile.
                    List<WeaponAdapter> accepting = Weapons.adapters().stream()
                        .filter(adapter -> adapter.accepts(stack)).toList();
                    accepting.stream().filter(adapter -> adapter.usable(worker, stack)).findFirst()
                        .or(() -> accepting.stream().findFirst())
                        .ifPresent(adapter -> result.add(new Candidate(adapter, stack, entry.items())));
                }
            }
        });
        return result;
    }

    private record NativeAdapter(NativeWeaponAttack.Kind kind, double range) implements WeaponAdapter {
        @Override
        public boolean ranged() {
            return kind != NativeWeaponAttack.Kind.MELEE;
        }

        @Override
        public boolean usable(Worker worker, ItemStack stack) {
            if (!accepts(stack)) {
                return false;
            }
            if (!ranged() || kind == NativeWeaponAttack.Kind.CROSSBOW && CrossbowItem.isCharged(stack)) {
                return true;
            }
            ProjectileWeaponItem item = (ProjectileWeaponItem) stack.getItem();
            for (int slot = 0; slot < worker.pack().getContainerSize(); slot++) {
                ItemStack ammunition = worker.pack().getItem(slot);
                if (!ammunition.isEmpty() && item.getAllSupportedProjectiles(stack).test(ammunition)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean accepts(ItemStack stack) {
            return !stack.isEmpty()
                && switch (kind) {
                    case BOW -> stack.is(Items.BOW);
                    case CROSSBOW -> stack.is(Items.CROSSBOW);
                    case MELEE -> stack.is(Tags.Items.MELEE_WEAPON_TOOLS);
                };
        }

        @Override
        public Optional<WeaponAttack> open(Worker worker) {
            for (int slot = 0; slot < worker.pack().getContainerSize(); slot++) {
                ItemStack stack = worker.pack().getItem(slot);
                if (usable(worker, stack)) {
                    return open(worker, stack);
                }
            }
            return Optional.empty();
        }

        @Override
        public Optional<WeaponAttack> open(Worker worker, ItemStack weapon) {
            if (!(worker.body() instanceof ResidentEntity resident)
                || resident.hasActiveAttack() || resident.weaponDrawn()
                || worker.pack() != resident.pack()
                || !resident.isAlive()
                || resident.isRemoved()
                || !(resident.level() instanceof ServerLevel level)
                || !level.getServer().isSameThread()
                || !usable(worker, weapon)) {
                return Optional.empty();
            }
            int selected = -1;
            for (int slot = 0; slot < worker.pack().getContainerSize(); slot++) {
                if (worker.pack().getItem(slot) == weapon && accepts(weapon)) {
                    selected = slot;
                    break;
                }
            }
            if (selected < 0) {
                return Optional.empty();
            }
            if (!resident.drawWeapon(selected)) {
                return Optional.empty();
            }
            NativeWeaponAttack attack = new NativeWeaponAttack(worker, this, kind);
            resident.beginAttack(attack);
            return Optional.of(attack);
        }
    }
}

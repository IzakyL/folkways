package io.github.izakyl.folkways.vanilla.shiproom;

import io.github.izakyl.folkways.core.combat.api.Gunnery;
import io.github.izakyl.folkways.core.combat.api.Trajectories;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.DefinitionCodec;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.facility.api.control.Readings;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.solve.api.Ballistics;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** A snapshot of the optional CBC adapter, valid only for this tick. */
record GunMount(ServerLevel level, WorldPos at, Signal aim, Map<?, ?> data) {
    private static final ResourceLocation ASSEMBLED = ResourceLocation.parse("folkways_core:cbc/assembled");
    private static final ResourceLocation LOADED = ResourceLocation.parse("folkways_core:cbc/loaded");
    private static final ResourceLocation CHUTE = ResourceLocation.parse("create:chute");
    // CBC solid shot with one powder charge, before the mount has a flight reading.
    private static final Ballistics.Model DEFAULT = new Ballistics.Model(2, .05, .99);

    static boolean assembled(ServerLevel level, WorldPos at) {
        return Readings.of(ASSEMBLED, at).flatMap(it -> it.read(level)).filter(Value.of(true)::equals).isPresent()
            && Controls.signal(level, at, "fire").filter(it -> it.valid(level)).isPresent();
    }

    static boolean loaded(ServerLevel level, WorldPos at) {
        return Readings.of(LOADED, at).flatMap(it -> it.read(level)).filter(Value.of(true)::equals).isPresent();
    }

    static Optional<GunMount> read(ServerLevel level, WorldPos at) {
        return Controls.signal(level, at, "aim").flatMap(aim -> Optional.ofNullable(aim.readings().get("ballistics"))
            .flatMap(it -> it.read(level)).map(value -> new GunMount(level, at, aim, (Map<?, ?>) DefinitionCodec.value(value))));
    }

    private Ballistics.Model model() {
        return data.get("flight") instanceof Map<?, ?> flight ? Gunnery.model(flight) : DEFAULT;
    }

    double reach() {
        var angle = new Ballistics.Aim(0, 45);
        var model = model();
        return Ballistics.land(model, angle, 0).map(Ballistics.Landing::point)
            .orElseGet(() -> Ballistics.position(model, angle, Ballistics.MAX_TICKS)).horizontalDistance();
    }

    /** Where a shot fired as the cannon stands now strikes; empty when its flight leaves the loaded world. */
    Optional<Value> impact() {
        var weapon = Gunnery.Weapon.of(data);
        var bore = Gunnery.vector(data.get("facing"), "facing");
        var path = Trajectories.trace(level, new Trajectories.Launch(weapon.pivot().add(bore.scale(weapon.muzzle())),
            Gunnery.bearing(bore), model()));
        if (!path.endsAtMark()) return Optional.empty();
        var point = path.points().getLast();
        return Optional.of(Value.of(point.x, point.y, point.z));
    }

    Optional<Value> angles(Value.Vector point) {
        var xyz = point.values();
        var target = new Vec3(xyz.get(0), xyz.get(1), xyz.get(2));
        return Gunnery.aim(Gunnery.Weapon.of(data), model(), target, false).map(Value::of);
    }

    private String kind(ItemStack stack) {
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (data.get("munitions") instanceof Map<?, ?> items && items.get(id.toString()) instanceof Map<?, ?> item) {
            if ("projectile".equals(item.get("kind")) && !Double.valueOf(1).equals(item.get("size"))) return "";
            return (String) item.get("kind");
        }
        return "";
    }

    private boolean chute(BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).equals(CHUTE);
    }

    Optional<ItemPort> readyRack() {
        return GunDirectorBlockEntity.nearest(level, at, pos -> !chute(pos.block(level))
            && Ports.itemAt(level, pos).isPresent()).flatMap(pos -> Ports.itemAt(level, pos));
    }

    // Only follow a continuous column. An unrelated hold under the deck is not a magazine.
    int ammo() {
        var rack = readyRack().orElse(null);
        if (rack == null) return 0;
        int count = projectiles(rack);
        var cell = rack.anchor().block(level).below();
        for (int depth = 0; depth <= 16 && level.isLoaded(cell); depth++, cell = cell.below()) {
            var pos = WorldPos.of(level, cell);
            if (!pos.sameRealm(at)) break;
            if (chute(cell)) continue;
            if (depth > 0) count += Ports.itemAt(level, pos).map(this::projectiles).orElse(0);
            break;
        }
        return count;
    }

    private int projectiles(ItemPort rack) {
        return rack.contents(level).stream().filter(stack -> kind(stack).equals("projectile"))
            .mapToInt(ItemStack::getCount).sum();
    }

    /** The quick-firing port takes one item at a time. Stop loading once CBC reports loaded. */
    List<ItemStack> load(ItemPort rack, List<ItemStack> bore) {
        var contents = rack.contents(level);
        var charge = contents.stream().filter(stack -> switch (kind(stack)) {
            case "charge", "cartridge" -> true;
            default -> false;
        }).findFirst().orElse(ItemStack.EMPTY);
        if (charge.isEmpty()) return List.of();
        if (bore.stream().anyMatch(stack -> kind(stack).equals("projectile"))) return List.of(charge.copyWithCount(1));
        return contents.stream().filter(stack -> kind(stack).equals("projectile")).findFirst()
            .map(shell -> List.of(shell.copyWithCount(1), charge.copyWithCount(1))).orElse(List.of());
    }
}

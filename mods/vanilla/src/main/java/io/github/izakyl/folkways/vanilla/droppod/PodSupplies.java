package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Loadouts;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Pack;
import io.github.izakyl.folkways.vanilla.combat.weapon.ResidentWeapons;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import java.util.Comparator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/** One pass at impact. The landed container keeps anything the crew can't use or carry. */
final class PodSupplies {
    private static final int RANGE = 8;

    private PodSupplies() {
    }

    static void restock(ServerLevel level, Colony colony, DropPodEntity pod) {
        var crew = level.getEntitiesOfClass(ResidentEntity.class, pod.getBoundingBox().inflate(RANGE),
            body -> body.isAlive() && body.distanceToSqr(pod) <= RANGE * RANGE
                && body.colonyId().filter(colony.id()::equals).isPresent());
        crew.sort(Comparator.comparingDouble(body -> body.distanceToSqr(pod)));
        for (var body : crew) {
            if (pod.supplies().isEmpty()) break;
            var profile = EquipmentProfiles.of(colony).assigned(body.id());
            for (ItemStack weapon : ResidentWeapons.carried(body)) {
                var provider = Loadouts.using(weapon);
                if (provider.isEmpty()) continue;
                provider.get().ammunition(weapon).ifPresent(ammo -> {
                    int target = profile.stream().flatMap(kit -> kit.carried().stream())
                        .filter(entry -> entry.items().equals(ammo)).mapToInt(entry -> entry.target())
                        .findFirst().orElseGet(() -> provider.get().suggestedAmount(weapon));
                    fill(pod.supplies(), body.pack(), ammo, target - provider.get().roundsLoaded(weapon, ammo));
                });
            }
            for (var ration : LivingContent.rations(colony, body)) {
                fill(pod.supplies(), body.pack(), ration.spec(), ration.count());
            }
        }
    }

    private static void fill(Container supplies, Pack pack, ItemSpec goods, long target) {
        long missing = target - Goods.countIn(pack, goods);
        for (int slot = 0; slot < supplies.getContainerSize() && missing > 0; slot++) {
            ItemStack stack = supplies.getItem(slot);
            if (!Goods.matches(stack, goods)) continue;
            int offered = (int) Math.min(missing, stack.getCount());
            int moved = offered - pack.insert(stack.copyWithCount(offered)).getCount();
            if (moved > 0) {
                supplies.removeItem(slot, moved);
                missing -= moved;
            }
        }
    }
}

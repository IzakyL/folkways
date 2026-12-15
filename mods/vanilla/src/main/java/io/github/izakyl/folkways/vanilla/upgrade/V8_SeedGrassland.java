package io.github.izakyl.folkways.vanilla.upgrade;

import io.github.izakyl.folkways.core.base.persist.upgrade.Step;
import io.github.izakyl.folkways.core.base.persist.upgrade.Surface;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Withdraw the removed Cookery grassland claims and their saved parameters. */
public final class V8_SeedGrassland implements Step {
    @Override
    public int target() {
        return 8;
    }

    @Override
    public Surface surface() {
        return Surface.COLONY_REGISTRY;
    }

    @Override
    public void apply(CompoundTag raw) {
        for (Tag value : raw.getList("colonies", Tag.TAG_COMPOUND)) {
            CompoundTag colony = (CompoundTag) value;
            CompoundTag keeps = colony.getCompound("keeps");
            CompoundTag facilities = keeps.getCompound("folkways_core:facilities");
            CompoundTag holdings = facilities.getCompound("holdings");
            CompoundTag operators = keeps.getCompound("folkways_core:operators");
            ListTag held = colony.getCompound("claims").getList("held", Tag.TAG_COMPOUND);
            held.removeIf(entry -> {
                CompoundTag claim = (CompoundTag) entry;
                if (!claim.getString("owner").equals("folkways_vanilla:seed_grass")) {
                    return false;
                }
                String id = claim.getUUID("id").toString();
                holdings.remove(id);
                operators.getCompound("facilities").remove(id);
                // A resident assigned only to a removed facility must be free to work elsewhere.
                CompoundTag residents = operators.getCompound("residents");
                for (String resident : List.copyOf(residents.getAllKeys())) {
                    CompoundTag assigned = residents.getCompound(resident);
                    assigned.remove(id);
                    if (assigned.isEmpty()) {
                        residents.remove(resident);
                    }
                }
                return true;
            });
            CompoundTag settings = facilities.getCompound("colony");
            settings.remove("folkways_vanilla:cookery_seeds");
            settings.getCompound("folkways_vanilla:cookery").remove("wear_hat");
            keeps.remove("folkways_vanilla:cookery_seeds");
        }
    }
}

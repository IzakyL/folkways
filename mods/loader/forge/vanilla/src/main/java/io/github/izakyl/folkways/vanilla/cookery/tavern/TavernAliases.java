package io.github.izakyl.folkways.vanilla.cookery.tavern;

import net.minecraft.core.registries.Registries;
import net.minecraftforge.registries.MissingMappingsEvent;

final class TavernAliases {
    private TavernAliases() {
    }

    static void remap(MissingMappingsEvent event) {
        for (var mapping : event.getMappings(Registries.BLOCK_ENTITY_TYPE, "folkways_cookery")) {
            if (mapping.getKey().getPath().equals("tavern_counter")) {
                mapping.remap(TavernCounters.COUNTER.get());
            }
        }
    }
}

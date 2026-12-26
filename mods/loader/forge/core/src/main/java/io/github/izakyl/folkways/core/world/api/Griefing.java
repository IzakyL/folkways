package io.github.izakyl.folkways.core.world.api;

import net.minecraft.world.level.GameRules;
import net.minecraftforge.event.entity.EntityMobGriefingEvent;

final class Griefing {

    private Griefing() {
    }

    static boolean allowed(EntityMobGriefingEvent event) {
        return switch (event.getResult()) {
            case ALLOW -> true;
            case DENY -> false;
            case DEFAULT -> event.getEntity() != null
                && event.getEntity().level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
        };
    }
}

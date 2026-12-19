package io.github.izakyl.folkways.core.command;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.card.net.CardSync;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.command.combat.command.CommandContent;
import io.github.izakyl.folkways.core.command.combat.command.CommandDefenseControl;
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import io.github.izakyl.folkways.core.command.combat.control.SelectionControlContent;
import io.github.izakyl.folkways.core.command.combat.group.GroupContent;
import io.github.izakyl.folkways.core.command.combat.ui.CombatContent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/** Resident commands, squads and RTS interaction installed by Vanilla. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class RtsIntegration {
    private RtsIntegration() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(CommandContent::declare);
        modBus.addListener(GroupContent::declare);
        modBus.addListener(SelectionControlContent::declare);
        modBus.addListener(CommandDefenseControl::declare);
        modBus.addListener(CombatContent::register);
        CardSync.looking(player -> CurrentColony.of(player)
            .flatMap(colony -> colony.service(Commands.SELECTION, CombatSelectionOwnership.class))
            .map(ownership -> ownership.selectedFacilities(player)).orElse(java.util.List.of()));
    }

    @SubscribeEvent
    public static void left(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            CommandContent.left(level, event.getEntity());
            SelectionControlContent.left(level, event.getEntity());
        }
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SelectionControlContent.loggedOut(player);
        }
    }
}

package io.github.izakyl.folkways.core.shell.golems.resident;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingGetProjectileEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class Golems {
    static final String REGISTER_GOALS = "registerGoals";

    private Golems() {
    }

    public static void register(IEventBus modBus) {
        GolemHandsStore.register(modBus);
    }

    public static void install() {
        NeoForge.EVENT_BUS.addListener(EnrolledGolems::onCollectInventory);
        EnrolledGolems.listen();
        NeoForge.EVENT_BUS.addListener((EntityTickEvent.Pre event) -> EnrolledGolems.beforeTick(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract event) -> {
            if (EnrolledGolems.interacted(event.getTarget(), event.getItemStack())) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,
            (LivingDeathEvent event) -> EnrolledGolems.died(event.getEntity()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,
            (LivingDropsEvent event) -> EnrolledGolems.dropped(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((LivingGetProjectileEvent event) ->
            EnrolledGolems.projectile(event.getEntity(), event.getProjectileWeaponItemStack())
                .ifPresent(event::setProjectileItemStack));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                EnrolledGolems.tracked(event.getTarget(), player);
            }
        });
    }
}

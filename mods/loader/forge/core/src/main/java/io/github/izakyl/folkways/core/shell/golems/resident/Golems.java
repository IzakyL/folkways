package io.github.izakyl.folkways.core.shell.golems.resident;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingGetProjectileEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;

public final class Golems {
    static final String REGISTER_GOALS = "m_8099_";

    private Golems() {
    }

    public static void register() {
        GolemHandsStore.register();
    }

    public static void install() {
        MinecraftForge.EVENT_BUS.addListener(EnrolledGolems::onCollectInventory);
        EnrolledGolems.listen();
        MinecraftForge.EVENT_BUS.addListener((LivingEvent.LivingTickEvent event) ->
            EnrolledGolems.beforeTick(event.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract event) -> {
            if (EnrolledGolems.interacted(event.getTarget(), event.getItemStack())) {
                event.setCanceled(true);
            }
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,
            (LivingDeathEvent event) -> EnrolledGolems.died(event.getEntity()));
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,
            (LivingDropsEvent event) -> EnrolledGolems.dropped(event.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((LivingGetProjectileEvent event) ->
            EnrolledGolems.projectile(event.getEntity(), event.getProjectileWeaponItemStack())
                .ifPresent(event::setProjectileItemStack));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                EnrolledGolems.tracked(event.getTarget(), player);
            }
        });
    }
}

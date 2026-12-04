package io.github.izakyl.folkways.vanilla.droppod.liberate;

import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.vanilla.droppod.DropPodEntity;
import io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity;
import io.github.izakyl.folkways.vanilla.droppod.PodPayload;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class LiberatePayload {
    private static final ThreadLocal<Vec3> LANDING = new ThreadLocal<>();

    private LiberatePayload() {
    }

    public static Vec3 landing() {
        return LANDING.get();
    }

    public static boolean intercept(ServerLevel level, Vec3 target, String id, UUID owner, UUID delivery,
                                    float directionX, float directionZ, float yaw, String round, UUID entity) {
        if (landing() != null || owner == null) return false;
        var colonies = Charters.joined(level.getServer(), owner).stream().map(c -> c.id()).toList();
        var body = level.getEntity(owner);
        var residentColony = body == null ? java.util.Optional.<UUID>empty() : Bodies.colonyOf(body);
        var candidates = new ArrayList<LauncherBlockEntity>();
        for (var candidate : level.getAllEntities()) {
            if (candidate instanceof DropPodEntity pod && pod.docked()
                && pod.owner().filter(colony -> colonies.contains(colony) || residentColony.filter(colony::equals).isPresent()).isPresent()) {
                pod.launcher().filter(LauncherBlockEntity::loaded)
                    .filter(launcher -> launcher.passenger().isEmpty() && !launcher.blocked()).ifPresent(candidates::add);
            }
        }
        candidates.sort(Comparator.comparingDouble(block -> block.world(3).distanceToSqr(target)));
        CompoundTag arguments = new CompoundTag();
        arguments.putString("id", id);
        arguments.putUUID("owner", owner);
        if (delivery != null) arguments.putUUID("delivery", delivery);
        if (entity != null) arguments.putUUID("entity", entity);
        if (round != null) arguments.putString("round", round);
        arguments.putFloat("x", directionX);
        arguments.putFloat("z", directionZ);
        arguments.putFloat("yaw", yaw);
        for (var launcher : candidates) {
            if (launcher.launch(target, new PodPayload.Supply(arguments)).accepted()) return true;
        }
        return false;
    }

    public static void deliver(ServerLevel level, Vec3 target, CompoundTag arguments) {
        if (!io.github.izakyl.folkways.core.shell.api.OptionalIntegrations.CREATE_LIBERATE.enabled()) return;
        LANDING.set(target);
        try {
            Class<?> beacon = Class.forName("net.everla.createliberate.blockentity.StratagemBeaconBlockEntity");
            beacon.getMethod("triggerEffectAt", Level.class, Vec3.class, String.class, UUID.class, UUID.class,
                float.class, float.class, float.class, String.class, UUID.class).invoke(null, level, target,
                arguments.getString("id"), uuid(arguments, "owner"), uuid(arguments, "delivery"),
                arguments.getFloat("x"), arguments.getFloat("z"), arguments.getFloat("yaw"),
                arguments.contains("round") ? arguments.getString("round") : null, uuid(arguments, "entity"));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not deliver payload", failure);
        } finally {
            LANDING.remove();
        }
    }

    private static UUID uuid(CompoundTag tag, String key) {
        return tag.hasUUID(key) ? tag.getUUID(key) : null;
    }
}

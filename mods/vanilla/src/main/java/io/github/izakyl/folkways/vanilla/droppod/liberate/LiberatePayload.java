package io.github.izakyl.folkways.vanilla.droppod.liberate;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class LiberatePayload {
    private static final Map<String, Optional<ResourceLocation>> ICONS = new ConcurrentHashMap<>();
    private static final ThreadLocal<Vec3> LANDING = new ThreadLocal<>();

    private LiberatePayload() {
    }

    public static Vec3 landing() {
        return LANDING.get();
    }

    private static final String TYPE = "net.everla.createliberate.stratagem.StratagemType";

    private static Object type(String id) throws ReflectiveOperationException {
        Class<?> cls = Class.forName(TYPE);
        return Boolean.TRUE.equals(cls.getMethod("isValidId", String.class).invoke(null, id))
            ? cls.getMethod("byId", String.class).invoke(null, id) : null;
    }

    public static Optional<ResourceLocation> icon(String id) {
        if (id.isEmpty()) return Optional.empty();
        return ICONS.computeIfAbsent(id, LiberatePayload::resolveIcon);
    }

    private static Optional<ResourceLocation> resolveIcon(String id) {
        try {
            Object type = type(id);
            if (type != null) {
                String path = (String) type.getClass().getMethod("getCommandIconPath").invoke(type);
                if (path != null && path.endsWith(".png")) {
                    return Optional.ofNullable(ResourceLocation.tryBuild("createliberate",
                        path.substring(0, path.length() - 4)));
                }
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return Optional.empty();
    }

    public static net.minecraft.network.chat.Component name(String id) {
        try {
            Object type = type(id);
            if (type != null) return net.minecraft.network.chat.Component.translatable(
                (String) type.getClass().getMethod("getTranslationKey").invoke(type));
        } catch (ReflectiveOperationException ignored) {
        }
        return net.minecraft.network.chat.Component.literal(id);
    }

    public static String matching(net.minecraft.world.item.ItemStack stack,
                                  io.github.izakyl.folkways.vanilla.droppod.PodBlock.Kind kind) {
        var key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!key.getNamespace().equals("createliberate")) return "";
        try {
            Class<?> cls = Class.forName(TYPE);
            for (Object type : cls.getEnumConstants()) {
                String category = ((Enum<?>) cls.getMethod("getCategory").invoke(type)).name();
                boolean correct = switch (kind) {
                    case CREW -> false;
                    case BOMBARD -> category.equals("ORBITAL");
                    case EMPLACEMENT -> category.equals("DEFENSIVE");
                    case ARMORY -> category.equals("SUPPORT_WEAPON") || category.equals("EQUIPMENT");
                };
                if (!correct) continue;
                String item = (String) cls.getMethod("getPermissionItemId").invoke(type);
                if (key.getPath().equals(item) || key.toString().equals(item)) {
                    return (String) cls.getMethod("getId").invoke(type);
                }
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return "";
    }

    public static void deliver(ServerLevel level, Vec3 point, String id, UUID colony) {
        CompoundTag arguments = new CompoundTag();
        arguments.putString("id", id);
        var owner = level.players().stream().filter(player -> colony != null
            && io.github.izakyl.folkways.core.colony.api.Colonies.of(level.getServer(), colony)
                .filter(c -> io.github.izakyl.folkways.core.colony.charter.Charters.member(level.getServer(), c, player.getUUID()))
                .isPresent()).findFirst();
        owner.or(() -> level.players().stream().findFirst()).ifPresent(player -> arguments.putUUID("owner", player.getUUID()));
        deliver(level, point, arguments);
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

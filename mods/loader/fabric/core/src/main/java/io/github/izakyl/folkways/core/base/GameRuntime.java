package io.github.izakyl.folkways.core.base;

import com.mojang.authlib.GameProfile;
import java.nio.file.Path;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

public final class GameRuntime {
    private static volatile MinecraftServer current;

    private GameRuntime() {
    }

    public static void install() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> current = server);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (current == server) {
                current = null;
            }
        });
    }

    public static MinecraftServer currentServer() {
        return current;
    }

    public static ServerPlayer fakePlayer(ServerLevel level, GameProfile profile) {
        return FakePlayer.get(level, profile);
    }

    public static SoundType soundType(BlockState state, ServerLevel level, BlockPos cell, Entity emitter) {
        return state.getSoundType();
    }

    public static boolean canDrown(Mob body, FluidState fluid) {
        return fluid.is(FluidTags.WATER) && !body.canBreatheUnderwater();
    }

    public static EquipmentSlot wornAt(ItemStack stack) {
        return VanillaSlot.of(stack);
    }

    public static Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    public static Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    public static boolean runsNormally(MinecraftServer server) {
        return GameVersion.runsNormally(server);
    }

    public static String componentJson(Component text, RegistryAccess registries) {
        return GameVersion.componentJson(text, registries);
    }

    public static boolean isLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    public static ArtifactVersion modVersion(String modId) {
        var metadata = FabricLoader.getInstance().getModContainer(modId).orElseThrow().getMetadata();
        return new DefaultArtifactVersion(metadata.getVersion().getFriendlyString());
    }

    public static String displayName(String namespace) {
        return FabricLoader.getInstance().getModContainer(namespace)
            .map(mod -> mod.getMetadata().getName()).orElse(namespace);
    }
}

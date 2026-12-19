package io.github.izakyl.folkways.core.base;

import com.mojang.authlib.GameProfile;
import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.apache.maven.artifact.versioning.ArtifactVersion;

public final class GameRuntime {
    private GameRuntime() {
    }

    /** May return null before the server starts or after shutdown. */
    public static MinecraftServer currentServer() {
        return ServerLifecycleHooks.getCurrentServer();
    }

    public static ServerPlayer fakePlayer(ServerLevel level, GameProfile profile) {
        return FakePlayerFactory.get(level, profile);
    }

    public static SoundType soundType(BlockState state, ServerLevel level, BlockPos cell, Entity emitter) {
        return state.getSoundType(level, cell, emitter);
    }

    public static boolean canDrown(Mob body, FluidState fluid) {
        return body.canDrownInFluidType(fluid.getFluidType());
    }

    public static EquipmentSlot wornAt(ItemStack stack) {
        EquipmentSlot custom = stack.getEquipmentSlot();
        return custom != null ? custom : VanillaSlot.of(stack);
    }

    public static Path gameDir() {
        return FMLPaths.GAMEDIR.get();
    }

    public static Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    public static boolean runsNormally(MinecraftServer server) {
        return GameVersion.runsNormally(server);
    }

    public static String componentJson(Component text, RegistryAccess registries) {
        return GameVersion.componentJson(text, registries);
    }

    public static boolean isLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    public static ArtifactVersion modVersion(String modId) {
        return ModList.get().getModContainerById(modId).orElseThrow().getModInfo().getVersion();
    }

    public static String displayName(String namespace) {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(namespace)
            ? mods.getModContainerById(namespace).map(mod -> mod.getModInfo().getDisplayName()).orElse(namespace)
            : namespace;
    }
}

package io.github.izakyl.folkways.assistant.mixin;

import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MinecraftServer.class)
public interface ServerLevelsAccessor {
    @Accessor("storageSource")
    LevelStorageSource.LevelStorageAccess folkways$storage();

    @Accessor("levels")
    Map<ResourceKey<Level>, ServerLevel> folkways$levels();
}

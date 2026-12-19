package io.github.izakyl.folkways.assistant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class AssistantData {
    private AssistantData() {
    }

    public static String language(ServerPlayer player) {
        return player.clientInformation().language();
    }

    public static String toJson(Component text, HolderLookup.Provider registries) {
        return Component.Serializer.toJson(text, registries);
    }

    public static Component fromJson(String text, HolderLookup.Provider registries) {
        return Component.Serializer.fromJson(text, registries);
    }

    public static CompoundTag save(ServerLevel level, BlockEntity block) {
        return block.saveWithFullMetadata(level.registryAccess());
    }

    public static BlockEntity load(ServerLevel level, BlockPos pos, BlockState state, CompoundTag data) {
        return BlockEntity.loadStatic(pos, state, data, level.registryAccess());
    }
}

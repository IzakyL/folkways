package io.github.izakyl.folkways.airline;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

abstract class TowerInteraction extends Block {
    TowerInteraction(Properties properties) {
        super(properties);
    }

    abstract InteractionResult openTower(Level level, BlockPos pos, Player player);

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        return openTower(level, pos, player);
    }
}

package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import javax.annotation.Nullable;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

public final class Immigration {
    private Immigration() {
    }

    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("folkways")
            .then(Commands.literal("recruit").requires(source -> source.hasPermission(2)).executes(context -> {
                ServerLevel level = context.getSource().getLevel();
                Vec3 position = context.getSource().getPosition();
                return Colonies.get(level).nearest(BlockPos.containing(position))
                    .filter(colony -> admit(level, colony, position, null))
                    .isPresent() ? 1 : 0;
            })));
    }

    public static void bed(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getItemStack().is(FolkwaysCoreMod.COLONY_BOOK.get())) {
            return;
        }
        BlockPos clicked = event.getPos();
        BlockState state = event.getLevel().getBlockState(clicked);
        if (!(state.getBlock() instanceof BedBlock)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerLevel level = player.serverLevel();
            BlockPos bed = state.getValue(BedBlock.PART) == BedPart.HEAD
                ? clicked : clicked.relative(state.getValue(BedBlock.FACING));
            if (player.isSpectator() || !player.mayBuild() || !level.hasChunkAt(bed)
                || !level.mayInteract(player, bed) || !player.blockPosition().closerThan(bed, 8)) {
                return;
            }
            Colonies.get(level).nearest(bed)
                .filter(colony -> colony.canManage(player) && colony.resident(bed) == null)
                .ifPresent(colony -> admit(level, colony, Vec3.atBottomCenterOf(bed.above()), bed));
        }
    }

    private static boolean admit(ServerLevel level, Colony colony, Vec3 position, @Nullable BlockPos bed) {
        ResidentEntity resident = FolkwaysVanillaMod.RESIDENT.get().create(level);
        if (resident == null) {
            return false;
        }
        resident.moveTo(position.x, position.y, position.z, 0, 0);
        if (!level.noCollision(resident) || !level.addFreshEntity(resident)) {
            return false;
        }
        if (!resident.join(colony, bed)) {
            resident.discard();
            return false;
        }
        if (bed != null) {
            colony.house(bed, resident.getUUID());
        }
        return true;
    }
}

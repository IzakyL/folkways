package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Settlements;
import io.github.izakyl.folkways.core.forge.ColonyBook;
import io.github.izakyl.folkways.core.front.ForgePanel;
import io.github.izakyl.folkways.core.front.engine.item.BookGestures;
import io.github.izakyl.folkways.core.front.engine.item.ColonyBookItem;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.supply.SupplyBox;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;

public final class Workshops {
    private static final ResourceLocation SITES = new ResourceLocation(FolkwaysVanillaMod.ID, "workshops");
    private static final String OWNER = SITES.toString();

    private Workshops() {
    }

    public static void registerTargets() {
        ForgePanel.markTarget((level, pos) -> level.hasChunkAt(pos) && supported(level, site(level, pos)));
    }

    public static void commands(RegisterCommandsEvent event) {
        for (boolean add : new boolean[]{true, false}) {
            event.getDispatcher().register(Commands.literal("folkways")
                .then(Commands.literal(add ? "workshop" : "unworkshop")
                    .requires(source -> source.hasPermission(2))
                    .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(context -> {
                        ServerLevel level = context.getSource().getLevel();
                        BlockPos pos = site(level, BlockPosArgument.getLoadedBlockPos(context, "pos"));
                        return Settlements.get(level).nearest(pos)
                            .filter(sites -> change(level, sites.colony(), pos, add)).isPresent() ? 1 : 0;
                    }))));
        }
    }

    public static void mark(LeftClickBlock event) {
        Level level = event.getLevel();
        if (!event.getItemStack().is(FolkwaysCoreMod.COLONY_BOOK.get())
                || ColonyBookItem.gesture(event.getItemStack()) != BookGestures.DEFAULT
                || !level.hasChunkAt(event.getPos())) {
            return;
        }
        BlockPos pos = site(level, event.getPos());
        if (!supported(level, pos)) {
            return;
        }
        event.setCanceled(true);
        if (event.getAction() != LeftClickBlock.Action.START || !(event.getEntity() instanceof ServerPlayer player)
                || player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, pos)
                || !player.blockPosition().closerThan(pos, 8)) {
            return;
        }
        if (ColonyBook.markChosenColony(player, pos)) {
            return;
        }
        boolean add = !player.isShiftKeyDown();
        Settlements.get(player.serverLevel()).nearest(pos)
            .filter(sites -> sites.canManage(player) && change(player.serverLevel(), sites.colony(), pos, add))
            .ifPresent(colony -> player.displayClientMessage(Component.translatable(
                add ? "folkways_vanilla.forge.workshop" : "folkways_vanilla.forge.unworkshop",
                pos.toShortString()), true));
    }

    private static BlockPos site(Level level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof CropBlock ? pos.below() : pos;
    }

    private static boolean supported(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.STONECUTTER) || state.is(Blocks.SMITHING_TABLE)
            || state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)
            || level.getBlockEntity(pos) instanceof SupplyBox
            || level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity;
    }

    static Set<BlockPos> sites(Colony colony) {
        return Arrays.stream(colony.kept(SITES).getLongArray("positions"))
            .mapToObj(BlockPos::of).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    static boolean owns(Colony colony, BlockEntity station) {
        var data = station.getPersistentData();
        return data.hasUUID(OWNER) && data.getUUID(OWNER).equals(colony.id());
    }

    private static boolean change(ServerLevel level, Colony colony, BlockPos pos, boolean add) {
        Set<BlockPos> sites = sites(colony);
        if (add) {
            if (!supported(level, pos)) {
                return false;
            }
            sites.add(pos);
        } else if (!sites.remove(pos)) {
            return false;
        }
        var station = level.getBlockEntity(pos);
        if (station instanceof AbstractFurnaceBlockEntity || station instanceof SupplyBox) {
            if (add) {
                station.getPersistentData().putUUID(OWNER, colony.id());
            } else if (owns(colony, station)) {
                station.getPersistentData().remove(OWNER);
            }
            station.setChanged();
        }
        CompoundTag bag = new CompoundTag();
        bag.putLongArray("positions", sites.stream().mapToLong(BlockPos::asLong).toArray());
        colony.keep(SITES, bag);
        return true;
    }
}

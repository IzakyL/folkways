package io.github.izakyl.folkways.core.forge;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.ForgeSites;
import io.github.izakyl.folkways.core.colony.api.Settlements;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.forge.ColonyCommands.Action;
import io.github.izakyl.folkways.core.front.engine.authority.ColonyAuthority;
import io.github.izakyl.folkways.core.front.engine.item.ColonyBookItem;
import io.github.izakyl.folkways.core.front.engine.net.FolkwaysUiNetworkEvents;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock;

public final class ColonyBook extends ColonyBookItem {
    public ColonyBook() {
        super(new Properties().stacksTo(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flags) {
        lines.add(ColonyCommands.message("hint"));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            BlockPos pos = player.blockPosition();
            boolean found = Settlements.get(serverPlayer.serverLevel()).nearest(pos).isEmpty();
            if (!found) {
                return super.use(level, player, hand);
            }
            act(serverPlayer, pos, Action.FOUND, ItemStack.EMPTY);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    public static void mark(LeftClickBlock event) {
        if (!event.getItemStack().is(FolkwaysCoreMod.COLONY_BOOK.get())) {
            return;
        }
        if (!event.getLevel().hasChunkAt(event.getPos())) {
            return;
        }
        var block = event.getLevel().getBlockEntity(event.getPos());
        if (!(block instanceof ChestBlockEntity || block instanceof BarrelBlockEntity)) {
            return;
        }
        event.setCanceled(true);
        if (event.getAction() == LeftClickBlock.Action.START && event.getEntity() instanceof ServerPlayer player) {
            act(player, event.getPos(), player.isShiftKeyDown() ? Action.UNREGISTER : Action.REGISTER, ItemStack.EMPTY);
        }
    }

    public static void stock(RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().is(FolkwaysCoreMod.COLONY_BOOK.get())) {
            return;
        }
        ItemStack target = event.getEntity().getOffhandItem();
        if (target.isEmpty() || !event.getLevel().hasChunkAt(event.getPos())) {
            return;
        }
        var block = event.getLevel().getBlockEntity(event.getPos());
        if (!(block instanceof ChestBlockEntity || block instanceof BarrelBlockEntity)) {
            return;
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer player) {
            act(player, event.getPos(), Action.STOCK, target);
        }
    }

    // Panel-founded colonies have no settlement radius. Route their marks through the shared claim system.
    public static boolean markChosenColony(ServerPlayer player, BlockPos pos) {
        var chosen = CurrentColony.of(player);
        if (chosen.isEmpty() || !chosen.get().kept(ForgeSites.SITES).isEmpty()) {
            return false;
        }
        ColonyAuthority.forColony(player, chosen.get().id(), Optional.of(pos))
            .ifPresent(authority -> FolkwaysUiNetworkEvents.toggleColonyMember(player, authority));
        return true;
    }

    private static void act(ServerPlayer player, BlockPos pos, Action action, ItemStack target) {
        var level = player.serverLevel();
        if (player.isSpectator() || !player.mayBuild() || !level.hasChunkAt(pos)
            || !level.mayInteract(player, pos) || !player.blockPosition().closerThan(pos, 8)) {
            return;
        }
        if ((action == Action.REGISTER || action == Action.UNREGISTER) && markChosenColony(player, pos)) {
            return;
        }
        try {
            player.displayClientMessage(ColonyCommands.apply(action, level, pos, player.getUUID(), player, target), true);
        } catch (CommandSyntaxException failure) {
            player.displayClientMessage((Component) failure.getRawMessage(), true);
        }
    }
}

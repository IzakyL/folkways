package io.github.izakyl.folkways.core.shell.lootr;

import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;
import noobanidus.mods.lootr.common.api.LootrAPI;
import noobanidus.mods.lootr.common.api.data.blockentity.ILootrBlockEntity;

public final class LootrContainers {
    private LootrContainers() {
    }

    public static Optional<Container> open(BlockEntity entity, ServerPlayer player) {
        if (!(entity instanceof ILootrBlockEntity box) || player.isSpectator() || !box.canPlayerOpen(player)) {
            return Optional.empty();
        }
        // Leave destructive decay and resets of other players' inventories to Lootr itself.
        if (box.canDecay() && LootrAPI.isDecayed(box) || box.canRefresh() && LootrAPI.isRefreshed(box)) {
            return Optional.empty();
        }
        // Use Lootr's normal open bookkeeping without opening a menu on the commander's screen.
        LootrAPI.INSTANCE.handleProviderOpen(box, player, null, true);
        if (!box.hasServerOpened(player)) return Optional.empty();
        return Optional.ofNullable(LootrAPI.getInventory(box, player));
    }
}

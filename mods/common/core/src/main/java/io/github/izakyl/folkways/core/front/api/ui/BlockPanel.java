package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/** Client view of a block whose server actions are bound when the player interacts with it. */
public interface BlockPanel {
    Component panelTitle();

    ModularUI createPanel(Player player, BlockPos pos);
}

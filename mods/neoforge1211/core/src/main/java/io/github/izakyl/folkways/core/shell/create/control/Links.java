package io.github.izakyl.folkways.core.shell.create.control;

import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class Links {
    private Links() {
    }

    static boolean station(ServerLevel level, BlockPos pos) {
        return Controls.signals(level, WorldSpaces.at(level, pos)).stream().anyMatch(Links::linkable);
    }

    static boolean linkable(Signal signal) {
        return signal.direct() && (signal.type() instanceof SignalType.Pulse
            || signal.type() instanceof SignalType.Vector vector && vector.axes().size() == 3);
    }

    public static boolean eligible(BlockEntity entity) {
        if (!(entity instanceof RedstoneLinkBlockEntity link)) {
            return false;
        }
        LinkBehaviour behaviour = link.getBehaviour(LinkBehaviour.TYPE);
        return entity.getBlockState().getBlock() instanceof RedstoneLinkBlock
            && entity.getBlockState().getValue(RedstoneLinkBlock.RECEIVER)
            && behaviour != null && behaviour.isListening()
            && behaviour.getNetworkKey().both(frequency -> frequency.getStack().isEmpty());
    }
}

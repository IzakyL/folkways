package io.github.izakyl.folkways.core.shell.create.control;

import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity;
import net.minecraft.nbt.CompoundTag;
import io.github.izakyl.folkways.core.world.api.BlockLinks;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Links a typewriter to terminals by state, as the typewriter item does by hand. */
final class TypewriterLinks implements BlockLinks.Linker {

    @Override
    public Optional<List<BlockPos>> links(ServerLevel level, BlockPos hub) {
        if (!level.isLoaded(hub) || !(level.getBlockEntity(hub) instanceof Typewriter writer)) {
            return Optional.empty();
        }
        writer.reconcile();
        return Optional.of(writer.points());
    }

    @Override
    public Optional<String> refusal(ServerLevel level, BlockPos hub, BlockPos target) {
        if (!(level.getBlockEntity(hub) instanceof Typewriter writer)) {
            return Optional.of("not_a_typewriter");
        }
        if (!level.isLoaded(target)) {
            return Optional.of("unloaded");
        }
        if (!WorldSpaces.containing(level, hub).map(WorldSpaces.Frame::id)
                .equals(WorldSpaces.containing(level, target).map(WorldSpaces.Frame::id))) {
            return Optional.of("other_structure");
        }
        var entity = level.getBlockEntity(target);
        if (entity instanceof RedstoneLinkBlockEntity receiver && receiver.getBehaviour(LinkBehaviour.TYPE) == null) {
            // Create constructs a receiver's link behaviour on its first read; one just built has had none.
            receiver.readClient(new CompoundTag(), level.registryAccess());
        }
        if (entity instanceof Terminal terminal) {
            terminal.reconcile();
            return terminal.unbound() || terminal.belongsTo(writer) ? Optional.empty() : Optional.of("bound");
        }
        return Links.eligible(entity) ? Optional.empty() : Optional.of("not_a_terminal");
    }

    @Override
    public void link(ServerLevel level, BlockPos hub, List<BlockPos> targets) {
        if (!(level.getBlockEntity(hub) instanceof Typewriter writer)) {
            return;
        }
        writer.reconcile();
        for (BlockPos old : writer.points()) {
            if (!targets.contains(old)) {
                writer.remove(old);
                if (level.isLoaded(old) && level.getBlockEntity(old) instanceof Terminal terminal) {
                    terminal.restore();
                }
            }
        }
        for (BlockPos target : targets) {
            if (writer.connected(target) || refusal(level, hub, target).isPresent()) {
                continue;
            }
            var entity = level.getBlockEntity(target);
            if (!(entity instanceof Terminal)) {
                var facing = entity.getBlockState().getValue(RedstoneLinkBlock.FACING);
                level.setBlockAndUpdate(target, ControlHub.TERMINAL.get().defaultBlockState()
                    .setValue(TerminalBlock.FACING, facing));
            }
            writer.claim(target);
        }
    }

    @Override
    public Map<BlockPos, List<BlockPos>> hubs(ServerLevel level) {
        Map<BlockPos, List<BlockPos>> hubs = new LinkedHashMap<>();
        for (Typewriter writer : HubPosts.hubs(level)) {
            if (!writer.isRemoved() && level.isLoaded(writer.getBlockPos()) && !writer.points().isEmpty()) {
                hubs.put(writer.getBlockPos(), writer.points());
            }
        }
        return hubs;
    }
}

package io.github.izakyl.folkways.preview;

import java.util.List;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

final class ColonyBook extends BookActions {
    private ColonyBook(Properties properties) {
        super(properties.stacksTo(1));
    }

    static void register(IEventBus bus) {
        var items = DeferredRegister.createItems("folkways_core");
        var book = items.registerItem("colony_book", ColonyBook::new);
        items.register(bus);
        bus.addListener((RegisterPayloadHandlersEvent event) ->
            event.registrar("1").playToClient(BookSync.TYPE, BookSync.CODEC));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.LeftClickBlock event) -> {
            if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START
                    && book.get().interact(event.getEntity(), event.getLevel(), event.getHand(), event.getPos(), true)
                        == InteractionResult.SUCCESS) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock event) -> {
            if (book.get().interact(event.getEntity(), event.getLevel(), event.getHand(), event.getPos(), false)
                    == InteractionResult.SUCCESS) {
                event.setCancellationResult(InteractionResult.SUCCESS);
                event.setCanceled(true);
            }
        });
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        useInAir(player);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected BookLedger orders(ServerPlayer actor) {
        return StockOrders.get(actor.level());
    }

    @Override
    protected boolean mayInteract(ServerPlayer actor, BlockPos pos) {
        return actor.mayInteract(actor.level(), pos);
    }

    @Override
    protected boolean operator(ServerPlayer actor) {
        return Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(actor.createCommandSourceStack());
    }

    @Override
    protected void overlay(ServerPlayer actor, Component message) {
        actor.sendOverlayMessage(message);
    }

    @Override
    protected int spawn(ServerLevel level, Vec3 at) {
        return Resident.recruit(level, at);
    }

    @Override
    protected void show(ServerPlayer actor, List<Component> pages) {
        PacketDistributor.sendToPlayer(actor, new BookSync(pages));
    }
}

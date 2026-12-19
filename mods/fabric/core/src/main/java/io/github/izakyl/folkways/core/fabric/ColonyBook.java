package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.preview.BookActions;
import io.github.izakyl.folkways.preview.BookLedger;
import java.util.List;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

final class ColonyBook extends BookActions {
    private ColonyBook() {
        super(new Properties().stacksTo(1));
    }

    static void register() {
        var book = Registry.register(BuiltInRegistries.ITEM,
            PlatformIds.of("folkways_core", "colony_book"), new ColonyBook());
        AttackBlockCallback.EVENT.register((player, level, hand, pos, face) ->
            book.interact(player, level, hand, pos, true));
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
            book.interact(player, level, hand, hit.getBlockPos(), false));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        useInAir(player);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    protected BookLedger orders(ServerPlayer actor) {
        return StockOrders.get(actor.serverLevel());
    }

    @Override
    protected boolean mayInteract(ServerPlayer actor, BlockPos pos) {
        return actor.serverLevel().mayInteract(actor, pos);
    }

    @Override
    protected boolean operator(ServerPlayer actor) {
        return actor.hasPermissions(2);
    }

    @Override
    protected void overlay(ServerPlayer actor, Component message) {
        actor.displayClientMessage(message, true);
    }

    @Override
    protected int spawn(ServerLevel level, Vec3 at) {
        return Resident.recruit(level, at);
    }

    @Override
    protected void show(ServerPlayer actor, List<Component> pages) {
        BookSync.send(actor, pages);
    }
}

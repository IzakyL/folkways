package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.ArrayList;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;

final class ColonyBook extends Item {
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
        if (player instanceof ServerPlayer actor && allowed(actor, actor.blockPosition())) {
            var ledger = StockOrders.get(actor.serverLevel());
            if (ledger.found(actor.blockPosition())) {
                ledger.founder = actor.getUUID();
                actor.displayClientMessage(message("found", ledger.center().toShortString()), true);
            } else if (authorized(actor, ledger, actor.blockPosition())) {
                open(actor, ledger);
            }
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    private InteractionResult interact(Player player, Level level, InteractionHand hand, BlockPos pos, boolean attack) {
        if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().is(this)
                || player.isSpectator() || !level.hasChunkAt(pos)) {
            return InteractionResult.PASS;
        }
        var block = level.getBlockEntity(pos);
        var state = level.getBlockState(pos);
        boolean bed = state.getBlock() instanceof BedBlock;
        var sample = player.getOffhandItem();
        boolean storage = block instanceof ChestBlockEntity || block instanceof BarrelBlockEntity;
        boolean setTarget = !sample.isEmpty() || player.isShiftKeyDown();
        if (attack ? !storage : !bed && !(storage && setTarget)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer actor && allowed(actor, pos)) {
            var ledger = StockOrders.get(actor.serverLevel());
            if (authorized(actor, ledger, pos)) {
                if (bed) {
                    var head = state.getValue(BedBlock.PART) == BedPart.HEAD
                        ? pos : pos.relative(state.getValue(BedBlock.FACING));
                    recruit(actor, ledger, head);
                } else {
                    update(actor, ledger, pos, attack, sample);
                }
            }
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean allowed(ServerPlayer actor, BlockPos pos) {
        return !actor.isSpectator() && actor.mayBuild() && actor.blockPosition().closerThan(pos, 8)
            && actor.serverLevel().mayInteract(actor, pos);
    }

    private static boolean authorized(ServerPlayer actor, StockLedger ledger, BlockPos pos) {
        if (ledger.center() == null || ledger.center().distSqr(pos) > 64 * 64) {
            actor.displayClientMessage(message("missing"), true);
            return false;
        }
        if (!actor.getUUID().equals(ledger.founder) && !actor.hasPermissions(2)) {
            actor.displayClientMessage(message("denied"), true);
            return false;
        }
        return true;
    }

    private static void update(ServerPlayer actor, StockLedger ledger, BlockPos pos, boolean attack, ItemStack sample) {
        Component reply;
        if (attack) {
            if (actor.isShiftKeyDown()) {
                reply = ledger.unregister(pos) ? message("unregistered", pos.toShortString()) : message("unmarked");
            } else {
                ledger.register(pos);
                reply = message("registered", pos.toShortString());
            }
        } else if (!ledger.stock(pos, sample)) {
            reply = message("unmarked");
        } else {
            reply = sample.isEmpty() ? message("unset")
                : message("stock", pos.toShortString(), sample.getHoverName(), sample.getCount());
        }
        actor.displayClientMessage(reply, true);
    }

    private static void recruit(ServerPlayer actor, StockLedger ledger, BlockPos head) {
        if (!allowed(actor, head) || !actor.serverLevel().hasChunkAt(head)
                || ledger.recruitedBeds.contains(head)) {
            return;
        }
        if (Resident.recruit(actor.serverLevel(), Vec3.atBottomCenterOf(head.above())) == 1) {
            ledger.recruitedBeds.add(head.immutable());
            ledger.setDirty();
            actor.displayClientMessage(Component.translatable("folkways.member.joined"), true);
        }
    }

    private static void open(ServerPlayer actor, StockLedger ledger) {
        var level = actor.serverLevel();
        var pages = new ArrayList<Component>();
        var summary = Component.translatable("item.folkways_core.colony_book").append("\n\n")
            .append(message("status", ledger.center().toShortString(), ledger.targets().size()));
        if (ledger.targets().isEmpty()) {
            summary.append("\n\n").append(message("no_storage"));
        }
        pages.add(summary);
        for (var entry : ledger.targets().entrySet()) {
            if (pages.size() >= 100) break;
            var pos = entry.getKey();
            var target = entry.getValue();
            var page = Component.translatable("folkways_core.forge.storage").append("\n")
                .append(pos.toShortString()).append("\n\n");
            if (target.isEmpty()) {
                page.append(message("unset"));
            } else if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof Container store) {
                long count = Goods.countIn(store, ItemSpec.exact(target));
                page.append(target.getItem().getDescription()).append("\n").append(count + "/" + target.getCount());
            } else {
                page.append(message("offline"));
            }
            pages.add(page);
        }
        BookSync.send(actor, pages);
    }

    private static Component message(String key, Object... args) {
        return Component.translatable("folkways_core.forge." + key, args);
    }
}

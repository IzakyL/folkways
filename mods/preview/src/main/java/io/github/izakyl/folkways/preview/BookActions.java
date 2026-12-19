package io.github.izakyl.folkways.preview;

import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;

public abstract class BookActions extends Item {
    protected BookActions(Properties properties) {
        super(properties);
    }

    protected abstract BookLedger orders(ServerPlayer actor);

    protected abstract boolean mayInteract(ServerPlayer actor, BlockPos pos);

    protected abstract boolean operator(ServerPlayer actor);

    protected abstract void overlay(ServerPlayer actor, Component message);

    protected abstract int spawn(ServerLevel level, Vec3 at);

    protected abstract void show(ServerPlayer actor, List<Component> pages);

    protected final void useInAir(Player player) {
        if (player instanceof ServerPlayer actor && allowed(actor, actor.blockPosition())) {
            var ledger = orders(actor);
            if (ledger.found(actor.blockPosition())) {
                ledger.founder = actor.getUUID();
                overlay(actor, message("found", ledger.center().toShortString()));
            } else if (authorized(actor, ledger, actor.blockPosition())) {
                open(actor, ledger);
            }
        }
    }

    protected final InteractionResult interact(Player player, Level level, InteractionHand hand, BlockPos pos, boolean attack) {
        if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().is(this)
                || player.isSpectator() || !level.hasChunkAt(pos)) {
            return InteractionResult.PASS;
        }
        var block = level.getBlockEntity(pos);
        var state = level.getBlockState(pos);
        boolean bed = state.getBlock() instanceof BedBlock;
        var sample = player.getOffhandItem();
        boolean table = state.is(Blocks.CRAFTING_TABLE);
        boolean storage = block instanceof ChestBlockEntity || block instanceof BarrelBlockEntity;
        boolean setTarget = !sample.isEmpty() || player.isShiftKeyDown();
        if (attack ? !storage && !table : !bed && !(storage && setTarget)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer actor && allowed(actor, pos)) {
            var ledger = orders(actor);
            if (authorized(actor, ledger, pos)) {
                if (table) {
                    if (actor.isShiftKeyDown()) {
                        overlay(actor, ledger.unregister(pos) ? message("table_removed", pos.toShortString()) : message("unmarked"));
                    } else if (ledger.workshop(pos) || ledger.workshops().contains(pos)) {
                        overlay(actor, message("table_added", pos.toShortString()));
                    } else {
                        overlay(actor, message("unmarked"));
                    }
                } else if (bed) {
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

    private boolean allowed(ServerPlayer actor, BlockPos pos) {
        return !actor.isSpectator() && actor.mayBuild() && actor.blockPosition().closerThan(pos, 8)
            && mayInteract(actor, pos);
    }

    private boolean authorized(ServerPlayer actor, BookLedger ledger, BlockPos pos) {
        if (ledger.center() == null || ledger.center().distSqr(pos) > 64 * 64) {
            overlay(actor, message("missing"));
            return false;
        }
        if (!actor.getUUID().equals(ledger.founder) && !operator(actor)) {
            overlay(actor, message("denied"));
            return false;
        }
        return true;
    }

    private void update(ServerPlayer actor, BookLedger ledger, BlockPos pos, boolean attack, ItemStack sample) {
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
        overlay(actor, reply);
    }

    private void recruit(ServerPlayer actor, BookLedger ledger, BlockPos head) {
        if (!allowed(actor, head) || !actor.level().hasChunkAt(head)
                || ledger.recruitedBeds.contains(head)) {
            return;
        }
        if (spawn((ServerLevel) actor.level(), Vec3.atBottomCenterOf(head.above())) == 1) {
            ledger.recruitedBeds.add(head.immutable());
            ledger.setDirty();
            overlay(actor, Component.translatable("folkways.member.joined"));
        }
    }

    private void open(ServerPlayer actor, BookLedger ledger) {
        var level = actor.level();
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
                page.append(target.getHoverName()).append("\n").append(count + "/" + target.getCount());
            } else {
                page.append(message("offline"));
            }
            pages.add(page);
        }
        for (var table : ledger.workshops()) {
            if (pages.size() >= 100) break;
            var page = Component.translatable("block.minecraft.crafting_table").append("\n")
                .append(table.toShortString());
            if (!level.hasChunkAt(table) || !level.getBlockState(table).is(Blocks.CRAFTING_TABLE)) {
                page.append("\n").append(message("offline"));
            }
            pages.add(page);
        }
        show(actor, pages);
    }

    private Component message(String key, Object... args) {
        return Component.translatable("folkways_core.forge." + key, args);
    }
}

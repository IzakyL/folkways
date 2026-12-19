package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ForgeSites;
import io.github.izakyl.folkways.core.colony.api.Settlements;
import io.github.izakyl.folkways.core.front.ForgePanel;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.farming.FarmingTrade;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import io.github.izakyl.folkways.vanilla.wares.CraftingTrade;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

public final class ForgeImmigration {
    private static final String CARGO = "folkways_vanilla:hauling";
    private static final String BED = "folkways_vanilla:bed";
    private static final Map<ResidentEntity, Hauling> HAULING = new WeakHashMap<>();

    private ForgeImmigration() {
    }

    static void registerBedUse() {
        ForgePanel.useTarget((level, pos) -> level.getBlockState(pos).getBlock() instanceof BedBlock);
    }

    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("folkways")
            .then(Commands.literal("recruit").requires(source -> source.hasPermission(2)).executes(context -> {
                ServerLevel level = context.getSource().getLevel();
                Vec3 position = context.getSource().getPosition();
                return Settlements.get(level).nearest(BlockPos.containing(position))
                    .filter(colony -> admit(level, colony, position, null))
                    .isPresent() ? 1 : 0;
            })));
    }

    public static void bed(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getItemStack().is(FolkwaysCoreMod.COLONY_BOOK.get())) {
            return;
        }
        BlockPos clicked = event.getPos();
        BlockState state = event.getLevel().getBlockState(clicked);
        if (!(state.getBlock() instanceof BedBlock)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerLevel level = player.serverLevel();
            BlockPos bed = state.getValue(BedBlock.PART) == BedPart.HEAD
                ? clicked : clicked.relative(state.getValue(BedBlock.FACING));
            if (player.isSpectator() || !player.mayBuild() || !level.hasChunkAt(bed)
                || !level.mayInteract(player, bed) || !player.blockPosition().closerThan(bed, 8)) {
                return;
            }
            Settlements.get(level).nearest(bed)
                .filter(colony -> colony.canManage(player) && colony.resident(bed) == null)
                .ifPresent(colony -> admit(level, colony, Vec3.atBottomCenterOf(bed.above()), bed));
        }
    }

    private static boolean admit(ServerLevel level, ForgeSites sites, Vec3 position, @Nullable BlockPos bed) {
        ResidentEntity resident = PersonBody.RESIDENT.get().create(level);
        if (resident == null) {
            return false;
        }
        resident.traits();
        resident.moveTo(position.x, position.y, position.z, 0, 0);
        if (!level.noCollision(resident) || !level.addFreshEntity(resident)) {
            return false;
        }
        if (sites.colony().hold(PersonContent.ID, Claimed.Entity.of(resident)).isEmpty()) {
            resident.discard();
            return false;
        }
        if (bed != null) {
            resident.getPersistentData().putLong(BED, bed.asLong());
            sites.house(bed, resident.getUUID());
            LivingContent.arrivalBed(sites.colony(), resident.id(), WorldPos.of(level, bed));
        }
        return true;
    }

    // The planner sees stock and workshop commands only through this bridge. Leave room for
    // ordinary breaks and urgent work, but don't start an idle stroll during an outstanding order.
    public static boolean busy(ServerLevel level, Colony colony, ResidentEntity resident) {
        if (hauling(resident)) {
            return true;
        }
        var licences = resident.licences();
        boolean stock = licences.of(Vocations.required(Vocations.HAULING)).isPresent()
            || licences.of(Vocations.required(CraftingTrade.CRAFTING)).isPresent();
        if (stock && needsStock(level, new ForgeSites(colony))) {
            return true;
        }
        if (licences.of(Vocations.required(FarmingTrade.VOCATION)).isEmpty()) {
            return false;
        }
        for (BlockPos site : Workshops.sites(colony)) {
            if (!level.hasChunkAt(site)) {
                continue;
            }
            BlockState state = level.getBlockState(site);
            if ((state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.FARMLAND))
                    && Farming.work(level, site, resident, new Supplies(level, colony, site)) != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean needsStock(ServerLevel level, ForgeSites colony) {
        for (BlockPos pos : colony.chests()) {
            ItemStack target = colony.target(pos);
            if (!target.isEmpty() && colony.hasStorage(level, pos)
                    && level.getBlockEntity(pos) instanceof Container store
                    && Hauling.count(store, target) < target.getCount()) {
                return true;
            }
        }
        return false;
    }

    public static void tick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof ResidentEntity resident) || resident.tickCount % 5 != 0
                || !(resident.level() instanceof ServerLevel level) || !resident.isAlive()
                || resident.hasActiveAttack() || resident.doing().isPresent()) {
            return;
        }
        // Only stock orders and workshops created through the Forge commands use this extra carrier.
        // Never offer a weapon or an item shown by another holding as cargo.
        if (!resident.getMainHandItem().isEmpty() && !hauling(resident)) {
            return;
        }
        ForgeSites home = resident.colonyId().flatMap(Settlements.get(level)::find).orElse(null);
        if (home == null || Workshops.sites(home.colony()).isEmpty()
                && home.chests().stream().allMatch(pos -> home.target(pos).isEmpty())) {
            HAULING.remove(resident);
            forgetCargo(resident);
            return;
        }
        HAULING.computeIfAbsent(resident, key -> new Hauling()).tick(level, home, resident);
        if (resident.getMainHandItem().isEmpty()) {
            forgetCargo(resident);
        } else {
            resident.getPersistentData().putBoolean(CARGO, true);
        }
    }

    static boolean hauling(ResidentEntity resident) {
        return resident.getPersistentData().getBoolean(CARGO);
    }

    static void forgetCargo(ResidentEntity resident) {
        resident.getPersistentData().remove(CARGO);
    }

    public static void removed(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ResidentEntity resident && event.getLevel() instanceof ServerLevel level) {
            HAULING.remove(resident);
            if (resident.getRemovalReason() != null && resident.getRemovalReason().shouldDestroy()
                    && resident.getPersistentData().contains(BED)) {
                BlockPos bed = BlockPos.of(resident.getPersistentData().getLong(BED));
                resident.colonyId().flatMap(Settlements.get(level)::find)
                    .filter(home -> resident.getUUID().equals(home.resident(bed)))
                    .ifPresent(home -> home.house(bed, null));
            }
        }
    }
}

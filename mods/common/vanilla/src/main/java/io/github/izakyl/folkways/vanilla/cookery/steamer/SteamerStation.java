package io.github.izakyl.folkways.vanilla.cookery.steamer;

import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.SteamerBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.SteamerBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.base.persist.Required;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.IngredientSpecs;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Intent;
import io.github.izakyl.folkways.core.plan.api.Produce;
import io.github.izakyl.folkways.core.plan.api.Refinement;
import io.github.izakyl.folkways.core.plan.api.Workshop;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.world.api.BlockEntities;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.cookery.CookeryContent;
import io.github.izakyl.folkways.vanilla.cookery.KitchenBookings;
import io.github.izakyl.folkways.vanilla.cookery.KitchenPrefab.Appliance;
import io.github.izakyl.folkways.vanilla.cookery.KitchenRecipes;
import io.github.izakyl.folkways.vanilla.cookery.KitchenStation;
import io.github.izakyl.folkways.vanilla.cookery.StationStack;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class SteamerStation implements Appliance {
    private record RecoveryKey(UUID colony, WorldPos at) { }
    private record Kept(Grown goal, long generation) { }
    private static final Map<RecoveryKey, Kept> RECOVERIES = new ConcurrentHashMap<>();

    static void keep(UUID colony, WorldPos at, Grown goal, long generation) {
        RECOVERIES.put(new RecoveryKey(colony, at), new Kept(goal, generation));
    }

    static void ended(UUID colony, WorldPos at, Node node) {
        RECOVERIES.computeIfPresent(new RecoveryKey(colony, at), (key, kept) ->
            kept.goal().nodes().get(0) == node ? null : kept);
    }

    private static List<Grown> active(UUID colony, WorldPos at, KitchenBookings bookings) {
        RecoveryKey key = new RecoveryKey(colony, at);
        Kept kept = RECOVERIES.get(key);
        if (kept == null) { return List.of(); }
        Node node = kept.goal().nodes().get(0);
        if (bookings.valid(at, node.id(), kept.generation()) && bookings.first(at, node.id())) {
            return List.of(kept.goal());
        }
        RECOVERIES.remove(key, kept);
        return List.of();
    }

    @Override
    public List<Grown> activeRecovery(UUID colony, ServerLevel level, WorldPos at, KitchenBookings bookings) {
        return at.in(level) ? active(colony, at, bookings) : List.of();
    }

    @Override
    public List<RecipeType<?>> recipeTypes() {
        return List.of(ModRecipes.STEAMER_RECIPE);
    }

    @Override
    public List<Component> conditions() {
        return List.of(Component.translatable("folkways.mechanics.heat"));
    }

    public boolean matches(BlockState state) { return state.is(ModBlocks.STEAMER.get()); }

    public Optional<Object> freezeSignature(ServerLevel level, WorldPos at) {
        List<Object> state = new ArrayList<>();
        for (WorldPos part : parts(level, at)) {
            var steamer = steamer(level, part).orElseThrow();
            List<Object> items = new ArrayList<>();
            for (int slot = 0; slot < steamer.getItems().size(); slot++) {
                items.add(new StationStack(steamer.getItems().get(slot)));
                items.add(steamer.getCookingTime()[slot]);
            }
            state.add(List.of(steamer, steamer.getBlockState(), accessible(level, part.block(level)),
                PersistentTags.get(steamer).getCompound("folkways.cookery.steamer").copy(), List.copyOf(items)));
        }
        return Optional.of(List.copyOf(state));
    }

    public BlockPos anchor(Level level, BlockPos cell) {
        BlockPos base = cell;
        while (base.getY() > level.getMinBuildHeight() && level.getBlockState(base.below()).is(ModBlocks.STEAMER.get())) { base = base.below(); }
        return base.immutable();
    }

    @Override
    public BoundingBox approachBounds(ServerLevel level, WorldPos at) {
        BlockPos base = at.block(level);
        int height = parts(level, at).size();
        return BoundingBox.fromCorners(
            base.offset(-5, -6, -5), base.offset(5, height + 5, 5));
    }

    static List<WorldPos> parts(ServerLevel level, WorldPos base) {
        List<WorldPos> parts = new ArrayList<>();
        for (WorldPos part = base; steamer(level, part).isPresent(); part = part.above()) { parts.add(part); }
        return List.copyOf(parts);
    }

    static Optional<SteamerBlockEntity> steamer(ServerLevel level, WorldPos at) {
        return at.in(level) && level.isLoaded(at.block(level)) && level.getBlockEntity(at.block(level)) instanceof SteamerBlockEntity steamer
            ? Optional.of(steamer) : Optional.empty();
    }

    static boolean accessible(ServerLevel level, BlockPos part) {
        BlockPos above = part.above();
        return !level.getBlockState(above).isFaceSturdy(level, above, Direction.DOWN);
    }

    public static boolean heat(ServerLevel level, BlockPos part) {
        var be = level.getBlockEntity(part);
        if (!(be instanceof SteamerBlockEntity steamer)) { return false; }
        if (steamer.hasHeatSource(level)) { return true; }
        for (int depth = 1; depth < SteamerBlockEntity.MAX_LIT_LEVEL; depth++) {
            if (!(level.getBlockEntity(part.below(depth)) instanceof SteamerBlockEntity below)
                    || below.getBlockState().getValue(SteamerBlock.HALF)) { return false; }
            if (below.hasHeatSource(level)) { return true; }
        }
        return false;
    }

    public static boolean ownedWithoutHeat(SteamerBlockEntity steamer, ServerLevel level) {
        return SteamerBatch.marked(steamer) && SteamerBatch.read(steamer, level).isPresent() && !heat(level, steamer.getBlockPos());
    }

    static boolean ripe(SteamerBlockEntity steamer) {
        boolean any = false;
        for (int slot = 0; slot < 8; slot++) {
            if (steamer.getItems().get(slot).isEmpty()) { continue; }
            any = true;
            if (steamer.getCookingTime()[slot] != -1) { return false; }
        }
        return any;
    }

    public Optional<Stances> stances(ServerLevel level, WorldPos at) {
        return Appliance.super.stances(level, at);
    }

    private record Approach(WorldPos part, Stances stances) { }
    public Optional<Workshop> freeze(UUID key, UUID colony, ServerLevel level, WorldPos at,
                                     Stances stances, KitchenBookings bookings, Runnable changed) {
        List<WorldPos> parts = parts(level, at);
        if (parts.isEmpty() || parts.stream().anyMatch(part -> steamer(level, part).flatMap(be -> SteamerBatch.read(be, level)).isPresent())) {
            return Optional.empty();
        }
        WorldPos top = parts.get(parts.size() - 1);
        var empty = parts.stream().filter(part -> accessible(level, part.block(level))
            && steamer(level, part).orElseThrow().getItems().stream().allMatch(ItemStack::isEmpty))
            .flatMap(part -> KitchenStation.reaching(level, stances, List.of(part, top))
                .map(working -> new Approach(part, working)).stream()).findFirst();
        if (empty.isEmpty()) { return Optional.empty(); }
        WorldPos part = empty.get().part();
        int capacity = level.getBlockState(part.block(level)).getValue(SteamerBlock.HALF) ? 4 : 8;
        List<Job> jobs =
            KitchenRecipes.all(level, ModRecipes.STEAMER_RECIPE)
            .filter(holder -> !FolkwaysVanillaConfig.refusedRecipes().contains(holder.id()))
            .flatMap(
            holder ->
                IngredientSpecs.choices(holder.value().getIngredient()).stream()
                    .map(
                    input ->
                        new Job(
                            holder.id(),
                            input,
                            holder.value()
                            .getResultItem(level.registryAccess()),
                            holder.value().getCookTick())))
            .filter(job -> !job.output().isEmpty())
            .toList();
        return Optional.of(new Bench(key, colony, at, part, empty.get().stances(), jobs, capacity, bookings, changed));
    }

    public List<Grown> recovery(UUID colony, ServerLevel level, WorldPos at, Stances stances,
                                KitchenBookings bookings, Runnable changed) {
        List<Grown> active = active(colony, at, bookings);
        if (!active.isEmpty()) { return active; }
        if (!bookings.free(at)) { return List.of(); }
        for (WorldPos part : parts(level, at)) {
            var be = steamer(level, part).orElseThrow();
            var batch = SteamerBatch.read(be, level).filter(owned -> owned.colony().equals(colony));
            var working = KitchenStation.reaching(level, stances, List.of(part, com.google.common.collect.Iterables.getLast(parts(level, at))));
            if (batch.isEmpty() || working.isEmpty()) { continue; }
            CompoundRecovery recovered = recoveryProducts(be, level);
            Job job = new Job(batch.get().recipe(), ItemSpec.of(PlatformIds.vanilla("air")), recovered.output(), 0);
            return List.of(new SteamerWork(colony, at, part, working.orElseThrow(), job, recovered.count(), bookings, changed, batch.get()).recoveryGoal());
        }
        return List.of();
    }

    private static CompoundRecovery recoveryProducts(SteamerBlockEntity steamer, ServerLevel level) {
        var marker = BlockEntities.data(steamer).getCompound("folkways.cookery.steamer");
        var tag = Required.list(marker, "outputs", net.minecraft.nbt.Tag.TAG_COMPOUND);
        ItemStack output = ItemStack.EMPTY;
        int count = 0;
        for (int slot = 0; slot < tag.size(); slot++) {
            ItemStack stack = StackIdentity.readOptional(level.registryAccess(), tag.getCompound(slot));
            if (!stack.isEmpty()) { output = stack; count++; }
        }
        return new CompoundRecovery(output, count);
    }

    public void release(UUID colony, ServerLevel level, WorldPos at) {
        RECOVERIES.remove(new RecoveryKey(colony, at));
        for (WorldPos part : parts(level, at)) {
            steamer(level, part).filter(be -> SteamerBatch.ours(be, colony)).ifPresent(be -> {
                SteamerBatch.restoreLid(be, level);
                SteamerBatch.clear(be);
            });
        }
    }

    public void stop(UUID colony, Closing why) {
        RECOVERIES.keySet().removeIf(key -> key.colony().equals(colony));
    }

    public Component status(ServerLevel level, WorldPos at) {
        boolean any = false;
        boolean warm = false;
        for (WorldPos part : parts(level, at)) {
            var be = steamer(level, part).orElseThrow();
            if (ripe(be)) { return Component.translatable("folkways.page.cookery.finished"); }
            any |= be.getItems().stream().anyMatch(stack -> !stack.isEmpty());
            warm |= heat(level, part.block(level));
        }
        return Component.translatable("folkways.page.cookery." + (any ? warm ? "cooking" : "cold" : "idle"));
    }
    record Job(ResourceLocation recipe, ItemSpec input, ItemStack output, int time) {
        Job { output = output.copy(); }
    }

    private record CompoundRecovery(ItemStack output, int count) { }
    private record Bench(UUID key, UUID colony, WorldPos at, WorldPos part, Stances stances, List<Job> jobs,
                         int capacity, KitchenBookings bookings, Runnable changed) implements Workshop {
        public ResourceLocation id() { return CookeryContent.ID; }
        public WorkSite site() { return new WorkSite.AtBlock(at); }
        public List<Refinement.Change> options(Intent intent, Grown graph) {
            if (!(intent instanceof Produce produce)) { return List.of(); }
            List<Refinement.Change> options = new ArrayList<>();
            for (Job job : jobs) {
                if (!Goods.matches(job.output(), produce.wanted())) { continue; }
                int count = (int) produce.runs(site(), List.of(new Need(job.input(), 1)), job.output().getCount(), Optional.of(WaresContent.trade()), capacity);
                var work = new SteamerWork(colony, at, part, stances, job, count, bookings, changed, null);
                options.add(Refinement.Change.of(Grown.of(work)).holding(bookings.hold(at, work.id(), work.spec().estimate())));
            }
            return List.copyOf(options);
        }
    }
}

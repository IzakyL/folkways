package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Asking;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Intent;
import io.github.izakyl.folkways.core.plan.api.Produce;
import io.github.izakyl.folkways.core.plan.api.Refinement;
import io.github.izakyl.folkways.core.plan.api.Workshop;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.testing.Levels;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;

/**
 * A store, a work site some way off that takes {@link #LOAD} planks, and residents walking between them, at a clock of
 * its own: tests share one world, so it reads noon only while this colony's labour runs.
 */
public final class ShiftScene {
    public static final int LOAD = 8;
    private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("folkways_core", "shift_scene");
    private static final long NOON = 6000;
    private static final WorkingHours NIGHTS = new WorkingHours(12500, 23500);

    public final ServerLevel level;
    public final Colony colony;
    public final Container store;
    /** Who finished each piece of work asked for, in order. */
    public final List<UUID> finished = new ArrayList<>();
    /** Who made each batch at the bench, in order. */
    public final List<UUID> made = new ArrayList<>();
    private final GameTestHelper helper;
    private final LaborFixture labor;
    private final List<Mob> mobs = new ArrayList<>();
    private final List<WorldPos> stores = new ArrayList<>();
    private boolean open = true;

    public ShiftScene(GameTestHelper helper) {
        this.helper = helper;
        level = helper.getLevel();
        for (int x = 0; x < 23; x++) {
            for (int z = 0; z < 7; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        helper.setBlock(new BlockPos(6, 1, 3), Blocks.BARREL);
        colony = Colonies.mint(level.getServer());
        store = Containers.at(level, helper.absolutePos(new BlockPos(6, 1, 3))).orElseThrow();
        stores.add(at(6));
        colony.stores(OWNER, level.dimension(), stores);
        labor = new LaborFixture(colony, level);
        helper.onEachTick(this::tick);
        Cleanup.on(helper, () -> {
            open = false;
            labor.close();
            mobs.forEach(Mob::discard);
            colony.raze();
        });
    }

    public Body join(Mob mob, ResourceLocation holding, int x) {
        place(mob, x);
        colony.hold(holding, Claimed.Entity.of(mob)).orElseThrow();
        return Bodies.of(mob).orElseThrow();
    }

    /** Puts the mob down, `x` along, without joining it to the colony. */
    public void place(Mob mob, int x) {
        mob.moveTo(helper.absolutePos(new BlockPos(x, 1, 2)).getBottomCenter());
        level.addFreshEntity(mob);
        mobs.add(mob);
    }

    private WorldPos at(int x) {
        return WorldPos.of(level, helper.absolutePos(new BlockPos(x, 1, 3)));
    }

    /** Another store of the colony's, `x` along. */
    public Container store(int x) {
        helper.setBlock(new BlockPos(x, 1, 3), Blocks.BARREL);
        stores.add(at(x));
        colony.stores(OWNER, level.dimension(), List.copyOf(stores));
        return Containers.at(level, helper.absolutePos(new BlockPos(x, 1, 3))).orElseThrow();
    }

    /** A bench halfway to the far end where planks are made into as many sticks. */
    public void bench() {
        WorkSite site = new WorkSite.AtBlock(at(13));
        UUID key = UUID.randomUUID();
        ItemSpec sticks = ItemSpec.of(Items.STICK);
        colony.publish(OWNER, level.dimension(), List.of(new Workshop() {
            @Override
            public UUID key() {
                return key;
            }

            @Override
            public ResourceLocation id() {
                return OWNER;
            }

            @Override
            public WorkSite site() {
                return site;
            }

            @Override
            public List<Refinement.Change> options(Intent intent, Grown graph) {
                if (!(intent instanceof Produce produce) || !produce.wanted().admits(sticks)) {
                    return List.of();
                }
                NodeSpec spec = NodeSpec.of(UUID.randomUUID(), OWNER, site, Stances.at(at(13)), Workload.Once.of(5))
                    .needs(new Need(ItemSpec.of(Items.OAK_PLANKS), LOAD, true)).gives(new Amount(sticks, LOAD)).done();
                return List.of(Refinement.Change.of(Grown.of(new Node() {
                    @Override
                    public NodeSpec spec() {
                        return spec;
                    }

                    @Override
                    public Outcome commit(ServerLevel world, Worker worker) {
                        made.add(worker.resident().id());
                        return new Outcome.Done(List.of(), List.of(new ItemStack(Items.STICK, LOAD)), Optional.empty());
                    }
                })));
            }
        }));
    }

    /** Asks for planks to be brought to the far end and used there. */
    public void ask() {
        ask(Items.OAK_PLANKS);
    }

    /**
     * Asks for {@link #LOAD} of each to be brought to the far end and used there. As with a real source of work, what
     * ends before it is done is asked for again.
     */
    public void ask(Item... items) {
        WorldPos at = at(20);
        NodeSpec spec = NodeSpec.of(UUID.randomUUID(), OWNER, new WorkSite.AtBlock(at), Stances.at(at),
            Workload.Once.of(1)).needs(Stream.of(items).map(item -> new Need(ItemSpec.of(item), LOAD, true)).toArray(Need[]::new)).done();
        Grown work = Grown.of(new Node() {
            @Override
            public NodeSpec spec() {
                return spec;
            }

            @Override
            public Outcome commit(ServerLevel world, Worker worker) {
                helper.assertValueEqual(worker.supplied().stream().mapToInt(ItemStack::getCount).sum(),
                    LOAD * items.length,
                    "the work is supplied in full");
                finished.add(worker.resident().id());
                return Outcome.done();
            }
        });
        boolean[] done = {false};
        Asking asking = new Asking(colony, OWNER, (id, ending) -> done[0] |= ending instanceof Ending.Done);
        asking.offer(Map.of(level.dimension(), List.of(work)));
        helper.onEachTick(() -> {
            if (open && !done[0]) {
                asking.offer(Map.of(level.dimension(), List.of(work)));
            }
        });
    }

    public void onDuty(Body body) {
        Levels.hours(colony, body.id(), Optional.of(WorkingHours.FLEXIBLE));
    }

    public void offDuty(Body body) {
        Levels.hours(colony, body.id(), Optional.of(NIGHTS));
    }

    public void hours(UUID scope, boolean working) {
        Levels.hours(colony, scope, Optional.of(working ? WorkingHours.FLEXIBLE : NIGHTS));
    }

    public int stored(Item item) {
        return store.countItem(item);
    }

    public LaborCensus census() {
        return labor.census();
    }

    public String told() {
        return " diagnosis=" + labor.diagnosis() + " census=" + labor.census() + " finished=" + finished
            + " made=" + made + " stored=" + stored(Items.OAK_PLANKS);
    }

    private void tick() {
        if (open) {
            atNoon(labor::tick);
        }
    }

    public void atNoon(Runnable action) {
        var server = level.getServer();
        var rule = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
        boolean cycles = rule.get();
        long time = level.getDayTime();
        try {
            rule.set(true, server);
            level.setDayTime(NOON);
            action.run();
        } finally {
            level.setDayTime(time);
            rule.set(cycles, server);
        }
    }
}

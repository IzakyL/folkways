import blockwright.minecraft.core.Sync;
import dev.blockwright.api.Context;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public final class Task {
    public static Object run(Context ctx) throws Exception {
        return Sync.stamp(inspect(ctx));
    }

    private static Object inspect(Context ctx) throws Exception {
        ServerLevel level = ctx.server().overworld();
        int light = 15;
        int roofed = 0;
        int doors = 0;
        Set<BlockPos> cells = new HashSet<>();
        for (int x = -7; x <= 7; x++) {
            for (int z = -5; z <= 5; z++) {
                BlockPos at = new BlockPos(x, 2, z);
                cells.add(at);
                if (level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
                    light = Math.min(light, level.getMaxLocalRawBrightness(at));
                }
                for (int y = 5; y <= 12; y++) {
                    BlockPos roof = at.above(y);
                    if (!level.getBlockState(roof).getCollisionShape(level, roof).isEmpty()) {
                        roofed++;
                        break;
                    }
                }
            }
            var state = level.getBlockState(new BlockPos(x, 2, 6));
            if (state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
                doors++;
            }
        }
        // Survey the marked hall with the production Dining implementation, not a duplicate of its furniture rules.
        var settings = ColonySettings.empty().with(LivingContent.DINING_FOOD.key(),
            new ColonySettings.Value.Items(List.of(ItemFilter.item(ResourceLocation.parse("minecraft:bread")))));
        var colony = Colonies.mint(level.getServer());
        Class<?> presence = Class.forName("io.github.izakyl.folkways.vanilla.person.living.LivingPresence");
        Class<?> dining = Class.forName("io.github.izakyl.folkways.vanilla.person.living.Dining");
        var presenceConstructor = presence.getDeclaredConstructor(Colony.class);
        var diningConstructor = dining.getDeclaredConstructor(Colony.class, presence);
        var refresh = dining.getDeclaredMethod("refresh", MinecraftServer.class);
        var clear = dining.getDeclaredMethod("clear");
        var tablesField = dining.getDeclaredField("tables");
        presenceConstructor.setAccessible(true);
        diningConstructor.setAccessible(true);
        refresh.setAccessible(true);
        clear.setAccessible(true);
        tablesField.setAccessible(true);
        var instance = diningConstructor.newInstance(colony, presenceConstructor.newInstance(colony));
        try {
            ColonyFront.of(colony).addZone(level, LivingContent.DINING, cells, settings).orElseThrow();
            refresh.invoke(instance, level.getServer());
            List<?> tables = (List<?>) tablesField.get(instance);
            int seats = 0;
            for (Object table : tables) {
                var getter = table.getClass().getDeclaredMethod("seats");
                getter.setAccessible(true);
                seats += ((List<?>) getter.invoke(table)).size();
            }
            return Map.of("light", light, "roofed", roofed, "doors", doors, "tables", tables.size(), "seats", seats);
        } finally {
            clear.invoke(instance);
            colony.raze();
        }
    }
}

package io.github.izakyl.folkways.core.shell.create.control;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.solve.control.AirshipPilot.Target;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

final class HelmCommands {
    private static final Map<Typewriter, HelmFlight> ACTIVE = new HashMap<>();

    private HelmCommands() {
    }

    static void install() {
        NeoForge.EVENT_BUS.addListener(HelmCommands::commands);
        NeoForge.EVENT_BUS.addListener(HelmCommands::tick);
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event ->
            ACTIVE.keySet().removeIf(helm -> helm.getLevel() == event.getLevel()));
    }

    private static void commands(RegisterCommandsEvent event) {
        var pilot = Commands.literal("autopilot");
        for (String mode : new String[] {"hold", "manual"}) {
            pilot.then(Commands.literal(mode).executes(context -> order(context, mode)));
        }
        for (String mode : new String[] {"altitude", "heading"}) {
            pilot.then(Commands.literal(mode).then(Commands.argument("value", DoubleArgumentType.doubleArg(-30000000, 30000000))
                .executes(context -> order(context, mode))));
        }
        for (String mode : new String[] {"velocity", "goto"}) {
            double limit = mode.equals("velocity") ? 8 : 30000000;
            pilot.then(Commands.literal(mode).then(Commands.argument("x", DoubleArgumentType.doubleArg(-limit, limit))
                .then(Commands.argument("y", DoubleArgumentType.doubleArg(-limit, limit))
                    .then(Commands.argument("z", DoubleArgumentType.doubleArg(-limit, limit))
                        .executes(context -> order(context, mode))))));
        }
        event.getDispatcher().register(Commands.literal("folkways").then(pilot));
    }

    private static int order(CommandContext<CommandSourceStack> context, String mode) {
        var source = context.getSource();
        var player = source.getPlayer();
        var level = source.getLevel();
        Typewriter helm = player != null && player.getVehicle() instanceof SeatEntity seat ? atSeat(level, seat) : null;
        if (helm == null) {
            source.sendFailure(Component.translatable("folkways.autopilot.seat"));
            return 0;
        }
        if (mode.equals("manual")) {
            var old = ACTIVE.remove(helm);
            if (old != null) {
                old.release();
            }
            source.sendSuccess(() -> Component.translatable("folkways.autopilot.manual"), false);
            return 1;
        }
        var flight = ACTIVE.get(helm);
        if (flight == null) {
            flight = HelmFlight.survey(level, helm);
            if (flight == null || busy(flight) || !flight.ready()) {
                source.sendFailure(Component.translatable("folkways.autopilot.refused"));
                return 0;
            }
        }
        var state = flight.state();
        Vec3 point = state.position();
        double yaw = flight.pilot.heading(state);
        switch (mode) {
            case "heading" -> yaw = DoubleArgumentType.getDouble(context, "value");
            case "altitude" -> point = new Vec3(point.x, DoubleArgumentType.getDouble(context, "value"), point.z);
            case "goto", "velocity" -> point = new Vec3(DoubleArgumentType.getDouble(context, "x"),
                DoubleArgumentType.getDouble(context, "y"), DoubleArgumentType.getDouble(context, "z"));
        }
        boolean speed = mode.equals("velocity");
        boolean inside = point.y >= level.getMinBuildHeight() && point.y < level.getMaxBuildHeight()
            && level.getWorldBorder().isWithinBounds(point.x, point.z);
        if (speed ? point.length() > 8 : !inside) {
            source.sendFailure(Component.translatable("folkways.autopilot.range"));
            return 0;
        }
        flight.aim(new Target(point, speed, yaw));
        ACTIVE.put(helm, flight);
        source.sendSuccess(() -> Component.translatable("folkways.autopilot.engaged"), false);
        return 1;
    }

    private static Typewriter atSeat(ServerLevel level, SeatEntity seat) {
        BlockPos cell = seat.blockPosition();
        if (WorldSpaces.containing(level, cell).isEmpty()) {
            cell = WorldSpaces.storage(level, WorldSpaces.at(seat)).orElse(cell);
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (level.getBlockEntity(cell.relative(direction)) instanceof Typewriter helm && helm.seat().equals(cell)) {
                return helm;
            }
        }
        return null;
    }

    private static boolean busy(HelmFlight candidate) {
        return ACTIVE.values().stream().anyMatch(flight -> flight.ship == candidate.ship);
    }

    private static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ACTIVE.entrySet().removeIf(entry -> {
            Typewriter helm = entry.getKey();
            if (helm.getLevel() != level || entry.getValue().tick()) {
                return false;
            }
            entry.getValue().release();
            PackageNetworks.get().sitting(level, helm.seat()).map(level::getPlayerByUUID)
                .ifPresent(player -> player.sendSystemMessage(Component.translatable("folkways.autopilot.lost")));
            return true;
        });
    }
}

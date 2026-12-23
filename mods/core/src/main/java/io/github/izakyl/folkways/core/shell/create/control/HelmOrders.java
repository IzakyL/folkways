package io.github.izakyl.folkways.core.shell.create.control;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Visibility;
import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.FacilityDefinition;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.facility.api.Post;
import io.github.izakyl.folkways.core.facility.api.Posts;
import io.github.izakyl.folkways.core.facility.api.Routine;
import io.github.izakyl.folkways.core.facility.api.Routines;
import io.github.izakyl.folkways.core.facility.api.RuntimeFacilities;
import io.github.izakyl.folkways.core.facility.api.RuntimeFacilities.RuntimeFacility;
import io.github.izakyl.folkways.core.facility.api.Trigger;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.solve.control.AirshipPilot.Target;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** The colony gives the helm a destination. Its duty post supplies and retains the resident flying it. */
final class HelmOrders {
    private static final Map<Typewriter, Session> ACTIVE = new HashMap<>();

    private HelmOrders() {
    }

    private enum Order {
        FLY("compass"), HOLD("chain"), CLIMB("feather"), DESCEND("anvil"),
        FACE("spyglass"), CRUISE("paper"), FAST("firework_rocket"), STOP("redstone_torch");

        final ResourceLocation icon;

        Order(String icon) {
            this.icon = ResourceLocation.withDefaultNamespace(icon);
        }

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        boolean picks() {
            return this == FLY || this == FACE || this == CRUISE || this == FAST;
        }
    }

    static void install() {
        RuntimeFacilities.registerStructures(HelmOrders::ships);
        Controls.register(ResourceLocation.parse("folkways_core:airship"), Controls.SPECIFIC, (level, at) -> {
            if (!(at.realm() instanceof Realm.Frame) || !(level.getBlockEntity(at.block(level)) instanceof Typewriter)) {
                return List.of();
            }
            List<Signal> signals = new ArrayList<>();
            for (Order order : Order.values()) {
                signals.add(new FlightOrder(at, order));
            }
            return signals;
        });
        NeoForge.EVENT_BUS.addListener(HelmOrders::tick);
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                update(level, true);
            }
        });
    }

    private static List<RuntimeFacility> ships(MinecraftServer server, Colony colony) {
        List<RuntimeFacility> ships = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Typewriter helm : HubPosts.hubs(level)) {
                if (helm.isRemoved() || !level.isLoaded(helm.getBlockPos()) || helm.points().isEmpty()) {
                    continue;
                }
                WorldPos at = WorldSpaces.at(level, helm.getBlockPos());
                if (at.realm() instanceof Realm.Frame frame && RuntimeFacilities.works(colony, frame)) {
                    ships.add(card(at, helm, title(level, frame), FacilityExtent.structure(level, frame.structure())));
                }
            }
        }
        return ships;
    }

    private static Component title(ServerLevel level, Realm.Frame frame) {
        var container = SubLevelContainer.getContainer(level);
        var ship = container == null ? null : container.getSubLevel(frame.structure());
        String name = ship == null ? null : ship.getName();
        return name == null || name.isBlank() ? Component.translatable("folkways.autopilot.unnamed")
            : Component.translatable("folkways.autopilot.title", name);
    }

    private static RuntimeFacility card(WorldPos at, Typewriter helm, Component title, Optional<FacilityExtent> hull) {
        Map<String, FacilityDefinition.Placed> controls = new LinkedHashMap<>();
        Map<String, Routine.Use> routines = new LinkedHashMap<>();
        Map<String, FacilityDefinition.Switch> switches = new LinkedHashMap<>();
        List<Card.Element> elements = new ArrayList<>();
        for (Order order : Order.values()) {
            String key = order.key();
            controls.put(key, new FacilityDefinition.Placed(BlockPos.ZERO, "flight/" + key));
            Value drive = new Value.Text(key);
            routines.put(key, new Routine.Use(Routines.MOVE_TO, order.picks() ? Map.of("drive", drive)
                : Map.of("drive", drive, "target", Value.of(true))));
            switches.put(key, new FacilityDefinition.Switch(new Trigger.Manual(key), true));
            var label = Optional.of(new Card.Label("folkways.autopilot." + key, true));
            elements.add(order.picks()
                ? new Card.Element.Target(key, Card.Pick.GROUND, Optional.of(order.icon), label, order == Order.FLY, Map.of(),
                    Map.of(), false)
                : new Card.Element.Button(key, Optional.of(order.icon), Map.of(), label));
        }
        var seat = at.at(at.cell().offset(helm.seat().subtract(helm.getBlockPos())));
        var facility = new FacilityDefinition(helm.id(), at, controls, routines, Map.of(), Map.of(),
            "airship_" + helm.id(), FacilityExtent.blocks(List.of(at, seat)),
            new Card(List.of(), elements, List.of(), Card.Places.ON_TOP), List.of(), switches, Optional.empty(), List.of());
        return new RuntimeFacility(facility, title,
            Visibility.SHOWN, List.of(), Optional.empty(), Optional.empty(), hull, ACTIVE.containsKey(helm));
    }

    private record FlightOrder(WorldPos anchor, Order order) implements Signal {
        @Override
        public String part() {
            return "flight/" + order.key();
        }

        @Override
        public SignalType type() {
            return order.picks() ? SignalType.BLOCK_POSITION : SignalType.BOOL;
        }

        @Override
        public boolean direct() {
            return false;
        }

        @Override
        public Optional<Stances> stance(ServerLevel level) {
            return Optional.empty();
        }

        @Override
        public boolean admits(Mob writer) {
            return writer != null && Bodies.of(writer).isPresent();
        }

        @Override
        public Write write(ServerLevel level, Mob writer, Value value) {
            if (!admits(writer) || check(value).isPresent() || !valid(level)
                    || !(level.getBlockEntity(anchor.block(level)) instanceof Typewriter helm)) {
                return Write.REFUSED;
            }
            var service = Bodies.of(writer).flatMap(body -> body.colonyId())
                .flatMap(id -> Colonies.of(level.getServer(), id)).flatMap(DefinedFacilities::of).orElse(null);
            var post = HubPosts.post(level, helm).orElse(null);
            if (service == null || service.runtime(helm.id()).isEmpty() || post == null) {
                return Write.REFUSED;
            }
            Posts posts = service.posts();
            var worker = posts.occupant(level, post).filter(who -> who.body() == writer).orElse(null);
            if (worker == null) {
                return Write.REFUSED;
            }
            Session current = ACTIVE.get(helm);
            if (order == Order.STOP) {
                if (current != null) {
                    ACTIVE.remove(helm);
                    current.release();
                }
                return Write.WRITTEN;
            }
            HelmFlight flight = current == null ? HelmFlight.survey(level, helm) : current.flight();
            if (flight == null || current == null && (!flight.ready()
                    || ACTIVE.values().stream().anyMatch(other -> other.flight.ship == flight.ship))) {
                return Write.REFUSED;
            }
            Target target = target(flight, value);
            Vec3 point = target.value();
            if (!target.velocity() && (point.y < level.getMinBuildHeight() || point.y >= level.getMaxBuildHeight()
                    || !level.getWorldBorder().isWithinBounds(point.x, point.z))) {
                return Write.REFUSED;
            }
            if (current == null) {
                if (!flight.take(level, worker)) {
                    return Write.REFUSED;
                }
                ACTIVE.put(helm, new Session(flight, service, post, writer, posts.request(post.key())));
            }
            flight.aim(target);
            return Write.WRITTEN;
        }

        private Target target(HelmFlight flight, Value value) {
            var state = flight.state();
            Vec3 point = state.position();
            double yaw = flight.pilot.heading(state);
            if (value instanceof Value.Vector(List<Double> picked)) {
                Vec3 goal = new Vec3(picked.get(0) + .5, point.y, picked.get(2) + .5);
                Vec3 delta = goal.subtract(point);
                if (order == Order.FLY) {
                    point = goal;
                } else if (delta.horizontalDistance() > .01) {
                    yaw = Math.toDegrees(Math.atan2(-delta.x, delta.z));
                    if (order == Order.CRUISE || order == Order.FAST) {
                        return new Target(delta.normalize().scale(order == Order.FAST ? 8 : 4), true, yaw);
                    }
                }
            } else if (order == Order.CLIMB || order == Order.DESCEND) {
                point = flight.destination().orElse(point).add(0, order == Order.CLIMB ? 5 : -5, 0);
            }
            return new Target(point, false, yaw);
        }
    }

    private record Session(HelmFlight flight, DefinedFacilities service, Post post, Mob pilot, Runnable dismiss) {
        void release() {
            flight.release();
            dismiss.run();
        }
    }

    private static void tick(LevelTickEvent.Post event) {
        // A frozen level stops its machines, which a flight would read as drives that have failed.
        if (event.getLevel() instanceof ServerLevel level && level.tickRateManager().runsNormally()) {
            update(level, false);
        }
    }

    private static void update(ServerLevel level, boolean unloading) {
        ACTIVE.entrySet().removeIf(entry -> {
            Typewriter helm = entry.getKey();
            if (helm.getLevel() != level) {
                return false;
            }
            Session session = entry.getValue();
            if (!unloading && session.service.runtime(helm.id()).isPresent()
                    && session.service.posts().occupant(level, session.post).filter(w -> w.body() == session.pilot).isPresent()
                    && session.flight.tick()) {
                return false;
            }
            session.release();
            return true;
        });
    }
}

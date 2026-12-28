package io.github.izakyl.folkways.vanilla.carts;

import com.jusipat.astikorcartsredux.entity.AbstractCargoCart;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.shell.carts.api.CartHitches;
import io.github.izakyl.folkways.vanilla.pasture.PastureContent;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;

public final class CartsPlugin {
    public static final ResourceLocation OWNER = PlatformIds.of("folkways_vanilla", "carts");

    // A cart line, drawn as a path whose every point is a station.
    public static final ResourceLocation LINE = PlatformIds.of("folkways_vanilla", "cart_line");

    static final ResourceLocation OPEN = PlatformIds.of("folkways_vanilla", "line_open");
    static final ResourceLocation CLOSED = PlatformIds.of("folkways_vanilla", "line_closed");

    static final Schema.Setting.Choice CART = new Schema.Setting.Choice("cart", "folkways.settings.cart_line.cart",
        PlatformIds.of(CartHitches.ASTIKOR, "oak_hand_cart"),
        List.of(Line.Kind.HAND.entity(), Line.Kind.SUPPLY.entity()), Line.Kind.HAND.entity());

    static final Schema.Setting.Choice ROUND = new Schema.Setting.Choice("round", "folkways.settings.cart_line.round",
        PlatformIds.vanilla("compass"), List.of(OPEN, CLOSED), OPEN);

    private static final int MOST_STATIONS = 16;

    private CartsPlugin() {
    }

    static void enroll(Registering event) {
        event.enrollment(OWNER, new Enrollment(List.of(new Delegation(LINE, new Shape.Path(MOST_STATIONS),
            new Schema(List.of(CART, ROUND)), PlatformIds.of(CartHitches.ASTIKOR, "oak_hand_cart"))
            .in(Category.LOGISTICS))));
    }

    static void declare(Declaring event) {
        event.locomotion(Carting.INSTANCE);
        event.tether(CartTether.INSTANCE);
        event.colony(OWNER, scope -> {
            scope.activeWhileHeld(OWNER, LINE);
            CartPresence presence = new CartPresence(scope.colony(), scope.server());
            CartLines lines = new CartLines(scope.colony());
            scope.watch(OWNER, presence);
            scope.share(lines);
            scope.tick(lines::tick);
            scope.closed(why -> {
                lines.closed(scope.server(), why);
                presence.closed(why);
            });
        });
    }

    static void horseTick(Entity entity) {
        if (entity instanceof AbstractHorse horse && !horse.level().isClientSide()) {
            for (var goal : horse.goalSelector.getAvailableGoals()) {
                if (goal.getGoal() instanceof HorseLine) {
                    // These poses bypass serverAiStep entirely, so the line's goal cannot clear them itself.
                    horse.setEating(false);
                    horse.setStanding(false);
                    break;
                }
            }
        }
    }

    static void removed(ServerLevel level, Entity entity) {
        boolean horse = entity.getTags().contains(PastureContent.CLAIMED);
        if (CartLinks.admissible(entity) || horse) {
            if (!horse && CartLinks.residentDrawn(entity)) {
                CartLinks.sync((AbstractCargoCart) entity, ((SavedPuller) entity).folkways$puller());
            }
            ClaimRelease.fromWorld(entity.getRemovalReason()).ifPresent(why -> {
                for (var colony : Colonies.all(level.getServer())) {
                    colony.claimOf(entity.getUUID()).filter(holding -> holding.owner().equals(OWNER))
                        .ifPresent(holding -> colony.release(holding.id(), why));
                }
            });
        }
    }
}

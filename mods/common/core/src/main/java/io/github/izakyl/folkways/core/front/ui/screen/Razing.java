package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.colony.charter.CharterRefusal;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyGround;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

// Ending a colony for good: a warning button, and a page that asks for the phrase typed out before it does it. Only
// the founder may.
final class Razing {

    private static final int WARNING_COLOR = Inks.BAD;

    private boolean confirming;

    void connect(PanelSession session) {
        ServerPlayer player = session.player();
        session.watch("raze", () -> {
            CompoundTag state = new CompoundTag();
            state.putBoolean("confirming", confirming);
            state.putString("phrase", phrase());
            return state;
        });
        session.action("raze.ask", () -> {
            if (!allowed(player)) {
                player.displayClientMessage(Component.translatable(CharterRefusal.FOUNDER_ONLY.translationKey()), true);
                return;
            }
            confirming = true;
        });
        session.action("raze.cancel", () -> confirming = false);
        session.text("raze.confirm", typed -> raze(session, typed));
    }

    // The button that asks; it lives wherever the page puts it.
    Button asker(Player player) {
        return warning(named("folkways.metrics.raze", new Button()
            .setText(Component.translatable("folkways.metrics.raze"))
            .setOnClick(event -> PanelClient.send("raze.ask"))));
    }

    // Ending it is the founder's alone.
    private static boolean allowed(Player player) {
        Optional<Colony> colony = Pages.colonyOf(player);
        return player instanceof ServerPlayer serverPlayer && colony.isPresent()
            && Charters.founder(serverPlayer.getServer(), colony.get(), serverPlayer.getUUID());
    }

    // Shows the asking page in place of the given one while the player is deciding.
    UIElement confirmation(Player player, UIElement instead) {
        Label cost = Rows.text(Component.translatable("folkways.metrics.raze.warning"));
        Label prompt = Rows.text(Component.empty());

        TextField field = new TextField();
        field.layout(layout -> layout.widthPercent(100).flexShrink(1).minWidth(0));
        field.textFieldStyle(style -> style.placeholder(Component.empty()));
        Tokens.name(field, "folkways.metrics.raze.field");

        UIElement asking = Rows.page().addChildren(cost, prompt, field,
            Rows.actions(
                named("folkways.metrics.raze.back", new Button()
                    .setText(Component.translatable("folkways.action.back"))
                    .setOnClick(event -> PanelClient.send("raze.cancel"))),
                warning(named("folkways.metrics.raze.confirm", new Button()
                    .setText(Component.translatable("folkways.metrics.raze.confirm"))
                    .setOnClick(event -> PanelClient.text("raze.confirm", field.getValue()))))));
        asking.setDisplay(false);
        PanelClient.watch("raze", tag -> {
            if (tag instanceof CompoundTag state) {
                prompt.setText(Component.translatable("folkways.metrics.raze.prompt", state.getString("phrase")));
                boolean asked = state.getBoolean("confirming");
                instead.setDisplay(!asked);
                asking.setDisplay(asked);
            }
        });
        return asking;
    }

    private static Button named(String token, Button press) {
        Tokens.name(press, token);
        return press;
    }

    private static Button warning(Button press) {
        press.textStyle(style -> style.textColor(WARNING_COLOR));
        return press;
    }

    private static String phrase() {
        return Component.translatable("folkways.metrics.raze.phrase").getString();
    }

    private void raze(PanelSession session, String typed) {
        ServerPlayer serverPlayer = session.player();
        if (!confirming || !typed.trim().equals(phrase()) || !allowed(serverPlayer)) {
            return;
        }
        Optional<Colony> colony = Pages.colonyOf(serverPlayer);
        ServerLevel level = serverPlayer.serverLevel();
        if (colony.isEmpty() || ColonyGround.razed(level, colony.get().id())) {
            return;
        }
        List<UUID> keepers = Charters.of(level.getServer(), colony.get()).members();
        int sentOff = ColonyGround.raze(level, colony.get());
        // Each keeper's book goes on to another colony they keep, or to none.
        CurrentColony.refresh(level.getServer(), keepers);
        confirming = false;
        session.close();
        serverPlayer.displayClientMessage(
            Component.translatable("folkways.colony.razed", sentOff), false);
    }
}

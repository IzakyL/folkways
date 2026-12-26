package io.github.izakyl.folkways.core.front.api.ui;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.front.engine.authority.ColonyAuthority;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PanelSessionGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(PanelSessionGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void oldActionsAndClosesCannotReachTheNextBook(GameTestHelper helper) {
        var player = player(helper, "book_owner");
        var first = Charters.found(player, "first");
        var next = Charters.found(player, "next");
        List<UUID> acted = new ArrayList<>();
        try {
            CurrentColony.choose(player, first);
            UUID old = open(player, acted);
            request(player, old, "mark");
            helper.assertTrue(acted.equals(List.of(first.id())), "the open book acts for the first colony");

            // Both colonies are still authorized. The switch alone invalidates the old request before the next tick.
            CurrentColony.choose(player, next);
            helper.assertTrue(ColonyAuthority.of(player, Optional.empty()).isEmpty(),
                "a pending switch cannot authorize either colony through the old book");
            request(player, old, "mark");
            helper.assertTrue(PanelSession.colonyOf(player).isEmpty(), "a changed choice ends the session");
            UUID current = open(player, acted);
            request(player, old, "mark");
            request(player, old, "");
            request(player, current, "mark");
            helper.assertTrue(acted.equals(List.of(first.id(), next.id())),
                "the late action was ignored and the late close did not close the replacement");

            request(player, current, "");
            request(player, current, "mark");
            helper.assertTrue(acted.size() == 2 && PanelSession.colonyOf(player).isEmpty(),
                "actions queued behind a close cannot reuse the session");
        } finally {
            PanelSession.forget(player);
            first.raze();
            next.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void lostMembershipCannotFallBackToAnotherColony(GameTestHelper helper) {
        var player = player(helper, "book_member");
        var former = Charters.found(player, "former");
        var other = Charters.found(player, "other");
        List<UUID> acted = new ArrayList<>();
        try {
            CurrentColony.choose(player, former);
            UUID old = open(player, acted);
            Charters.keep(former, Charter.founded("former", UUID.randomUUID()));
            CurrentColony.refresh(player);
            helper.assertTrue(CurrentColony.id(player).equals(Optional.of(other.id())), "another colony is selected");
            helper.assertTrue(ColonyAuthority.of(player, Optional.empty()).isEmpty(),
                "a stale panel cannot confer authority over the fallback colony");
            request(player, old, "mark");
            helper.assertTrue(acted.isEmpty() && PanelSession.colonyOf(player).isEmpty(),
                "the old action is rejected and the invalid panel is closed");
        } finally {
            PanelSession.forget(player);
            former.raze();
            other.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void sessionBelongsToOneConnectionAndOneOpening(GameTestHelper helper) {
        var player = player(helper, "book_first");
        var peer = player(helper, "book_second");
        var colony = Charters.found(player, "home");
        List<UUID> acted = new ArrayList<>();
        try {
            CurrentColony.choose(player, colony);
            UUID previous = open(player, acted);
            UUID current = open(player, acted);
            UUID peerSession = open(peer, acted);
            request(player, previous, "mark");
            request(player, peerSession, "mark");
            request(peer, current, "mark");
            request(player, current, "unregistered");
            helper.assertTrue(acted.isEmpty(), "only the current session and registered action are accepted");
            request(player, current, "mark");
            helper.assertTrue(acted.equals(List.of(colony.id())), "the original connection can still act");
        } finally {
            PanelSession.forget(player);
            PanelSession.forget(peer);
            colony.raze();
        }
        helper.succeed();
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        return new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
    }

    private static UUID open(ServerPlayer player, List<UUID> acted) {
        AtomicReference<UUID> id = new AtomicReference<>();
        PanelSession.openBook(player, Optional.empty(), Optional.empty(), session -> {
            id.set(session.id());
            session.action("mark", () -> acted.add(PanelSession.colonyOf(player).orElseThrow()));
        });
        return id.get();
    }

    private static void request(ServerPlayer player, UUID session, String action) {
        PanelSession.receive(player, new PanelMessages.Request(session, action, new CompoundTag()));
    }
}

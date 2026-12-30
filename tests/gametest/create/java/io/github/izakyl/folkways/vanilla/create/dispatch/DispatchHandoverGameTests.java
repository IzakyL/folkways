package io.github.izakyl.folkways.vanilla.create.dispatch;

import io.github.izakyl.folkways.core.card.api.notice.Attempt;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetwork;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.testing.Proxies;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class DispatchHandoverGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DispatchHandoverGameTests.class);
    }

    // The book takes a network on only by its stock link or ticker, a chain net by any frogport or chain conveyor on
    // it, and leaves a postbox to be given as a member, and a packager, which stands where the kinds meet, to whatever
    // else would take it.
    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 40)
    public static void eachKindOfNetworkIsHandedOverByItsOwnBlocks(GameTestHelper helper) {
        PackageNetwork original = PackageNetworks.get();
        ServerLevel level = helper.getLevel();
        Colony colony = Colonies.mint(level.getServer());
        UUID network = UUID.randomUUID();
        BlockPos link = helper.absolutePos(new BlockPos(0, 1, 0));
        BlockPos packager = helper.absolutePos(new BlockPos(1, 1, 0));
        BlockPos chainA = helper.absolutePos(new BlockPos(0, 3, 2));
        BlockPos chainB = helper.absolutePos(new BlockPos(4, 3, 2));
        BlockPos onChain = helper.absolutePos(new BlockPos(1, 1, 2));
        BlockPos offChain = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos postbox = helper.absolutePos(new BlockPos(3, 1, 0));
        PackageNetworks.install(Proxies.of(PackageNetwork.class, (proxy, method, args) -> switch (method.getName()) {
            case "linkerAt" -> args[1].equals(link) ? Optional.of(network) : Optional.empty();
            case "chainAt" -> args[1].equals(chainA) || args[1].equals(chainB) ? Optional.of(args[1])
                : args[1].equals(onChain) ? Optional.of(chainA) : Optional.empty();
            case "frogport" -> args[1].equals(onChain) || args[1].equals(offChain);
            case "chainNet" -> Set.of(chainA, chainB);
            case "exists", "mayAdministrate" -> true;
            default -> throw new AssertionError("unexpected network call: " + method.getName());
        }));
        try {
            DispatchPresence dispatch = colony.service(DispatchContent.ID, DispatchPresence.class).orElseThrow();
            var view = colony.view(level);
            ServerPlayer player = FakePlayerFactory.getMinecraft(level);

            helper.assertTrue(dispatch.pointedAt(packager, view, player).isEmpty() && !dispatch.holds(network),
                "a packager hands over nothing of the networks it stands between");
            helper.assertTrue(went(dispatch.pointedAt(link, view, player)) && dispatch.holds(network),
                "the stock link takes the network on");
            helper.assertTrue(!dispatch.holdsChain(level, chainA),
                "taking the network on hands over none of what it ships on");
            helper.assertTrue(went(dispatch.pointedAt(onChain, view, player))
                    && dispatch.holdsChain(level, chainA) && dispatch.holdsChain(level, chainB),
                "a frogport on a chain takes the whole chain net on");
            helper.assertTrue(went(dispatch.pointedAt(chainB, view, player)) && !dispatch.holdsChain(level, chainA),
                "any chain conveyor of the net gives the whole of it back");
            helper.assertTrue(refusal(dispatch.pointedAt(offChain, view, player)).equals("off_chain"),
                "a frogport on no chain hands over nothing");
            helper.assertTrue(dispatch.pointedAt(postbox, view, player).isEmpty(),
                "a postbox is left to be given to the colony as a member");
            helper.assertTrue(went(dispatch.pointedAt(link, view, player)) && !dispatch.holds(network),
                "the same click on the link gives the network back");

            dispatch.pointedAt(onChain, view, player);
            DispatchPresence restored = new DispatchPresence(colony);
            helper.assertTrue(restored.holdsChain(level, chainB), "a chain net taken on outlasts a save");
            helper.succeed();
        } finally {
            PackageNetworks.install(original);
            colony.raze();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void handoversAreExclusiveAndRepeatable(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony ours = Colonies.mint(level.getServer());
        Colony other = Colonies.mint(level.getServer());
        UUID network = UUID.randomUUID();
        BlockPos chain = helper.absolutePos(new BlockPos(0, 3, 2));
        BlockPos port = chain.below();
        ServerPlayer player = FakePlayerFactory.getMinecraft(level);
        PackageNetwork original = PackageNetworks.get();
        var permitted = new AtomicBoolean(false);
        PackageNetworks.install(Proxies.of(PackageNetwork.class, (proxy, method, args) -> switch (method.getName()) {
            case "exists" -> network.equals(args[1]);
            case "mayAdministrate" -> permitted.get() && args[2] == player;
            case "chainAt" -> args[1].equals(port) || args[1].equals(chain) ? Optional.of(chain) : Optional.empty();
            case "chainNet" -> Set.of(chain, chain.east());
            default -> throw new AssertionError("unexpected network call: " + method.getName());
        }));
        try {
            helper.assertTrue(NetworkHandover.take(ours, network, player).refused(), "Create must grant permission");
            permitted.set(true);
            helper.assertTrue(NetworkHandover.take(ours, UUID.randomUUID(), player).refused(), "unknown network");
            for (int i = 0; i < 2; i++) {
                helper.assertTrue(!NetworkHandover.take(ours, network, player).refused(), "take package network");
                helper.assertTrue(!NetworkHandover.takeChain(ours, level, port).refused(), "take chain from port");
            }
            permitted.set(false);
            helper.assertTrue(NetworkHandover.release(ours, network, player).refused(), "release needs permission too");
            permitted.set(true);
            helper.assertTrue(NetworkHandover.take(other, network, player).refused(), "cannot steal a network");
            helper.assertTrue(NetworkHandover.release(other, network, player).refused(), "cannot disown another's network");
            helper.assertTrue(NetworkHandover.takeChain(other, level, chain).refused(), "cannot steal a chain");
            helper.assertTrue(NetworkHandover.releaseChain(other, level, chain).refused(), "cannot release another's chain");
            helper.assertTrue(NetworkHandover.takeChain(ours, level, port.below()).refused(), "no chain here");
            for (int i = 0; i < 2; i++) {
                helper.assertTrue(!NetworkHandover.release(ours, network, player).refused(), "release network");
                helper.assertTrue(!NetworkHandover.releaseChain(ours, level, chain).refused(), "release chain");
            }
            helper.assertTrue(!NetworkHandover.take(other, network, player).refused(), "network now available");
            helper.assertTrue(!NetworkHandover.takeChain(other, level, chain).refused(), "chain now available");
        } finally {
            PackageNetworks.install(original);
            ours.raze();
            other.raze();
        }
        helper.succeed();
    }

    private static boolean went(Optional<Attempt> attempt) {
        return attempt.isPresent() && attempt.get().refusal().isEmpty();
    }

    private static String refusal(Optional<Attempt> attempt) {
        return attempt.flatMap(Attempt::refusal).map(why -> {
            String key = why.key();
            return key.substring(key.lastIndexOf('.') + 1);
        }).orElse("");
    }
}

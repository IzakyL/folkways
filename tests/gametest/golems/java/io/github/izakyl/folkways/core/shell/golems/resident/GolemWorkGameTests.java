package io.github.izakyl.folkways.core.shell.golems.resident;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.testing.Levels;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.shell.golems.domain.GolemContent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class GolemWorkGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(GolemWorkGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void golemsFollowTheColonyButKeepTheirOwnRulesOnJoining(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            for (var trade : Vocations.ids()) {
                Levels.work(colony, GroupTree.COLONY, trade, false, Keenness.FIRST);
            }
            for (var kind : GolemKinds.ALL) {
                Mob mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(kind.id()).create(level);
                mob.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1, 2, 1)).getCenter());
                level.addFreshEntity(mob);
                try {
                    var body = Bodies.of(mob).orElseThrow();
                    var trade = Vocations.all().stream().filter(vocation -> body.licences().trade(vocation).isPresent())
                        .findFirst().orElseThrow();
                    var known = body.licences().trade(trade).orElseThrow();
                    body.licences().allow(known, true);
                    body.licences().setKeenness(known, Keenness.SECOND);
                    helper.assertTrue(colony.hold(GolemContent.BODY, Claimed.Entity.of(mob)).isPresent(), "the golem joins");
                    helper.assertTrue(body.licences().allows(known) && body.licences().keennessOf(known) == Keenness.SECOND,
                        "joining keeps what the golem was set to do");
                    for (var vocation : Vocations.all()) {
                        if (vocation.equals(trade)) { continue; }
                        body.licences().trade(vocation).ifPresent(other -> helper.assertTrue(
                            !body.licences().own(other).allowed().isPresent()
                                && body.licences().keennessOf(other) == Keenness.FIRST,
                            "golem work nobody set apart follows the colony"));
                    }
                } finally {
                    mob.discard();
                }
            }
        } finally {
            colony.raze();
        }
        helper.succeed();
    }
}

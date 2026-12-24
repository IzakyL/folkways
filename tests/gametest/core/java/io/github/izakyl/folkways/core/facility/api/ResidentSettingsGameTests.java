package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.colony.internal.ColonyRegistry;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.testing.Levels;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ResidentSettingsGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ResidentSettingsGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void eachSettingFollowsTheNearestLevelThatSetsIt(GameTestHelper helper) {
        try (var f = new Fixture(helper)) {
            var colony = f.colony;
            UUID who = f.resident;
            ResidentGroups.assign(colony, Set.of(who), Optional.of(f.inner));
            helper.assertValueEqual(ResidentSettings.read(colony).hours(who),
                new Inherited<>(WorkingHours.FLEXIBLE, GroupTree.COLONY), "nothing is set yet");
            helper.assertTrue(ResidentSettings.read(colony).engage(who).value(), "residents fight by default");

            WorkingHours night = new WorkingHours(12500, 23500);
            Levels.hours(colony, GroupTree.COLONY, Optional.of(WorkingHours.DEFAULT));
            Levels.hours(colony, f.outer, Optional.of(night));
            Levels.engage(colony, f.inner, false);
            var settings = ResidentSettings.read(colony);
            helper.assertValueEqual(settings.hours(who), new Inherited<>(night, f.outer),
                "a group that leaves the hours open passes on those around it");
            helper.assertValueEqual(settings.hours(f.inner), settings.hours(who), "and follows them itself");
            helper.assertValueEqual(settings.engage(who), new Inherited<>(false, f.inner), "each setting has its own source");
            Levels.hours(colony, who, Optional.of(WorkingHours.FLEXIBLE));
            helper.assertValueEqual(ResidentSettings.read(colony).hours(who),
                new Inherited<>(WorkingHours.FLEXIBLE, who), "a resident's own choice comes first, flexible hours included");
            Levels.hours(colony, who, Optional.empty());
            Levels.hours(colony, f.outer, Optional.empty());
            helper.assertValueEqual(ResidentSettings.read(colony).hours(who),
                new Inherited<>(WorkingHours.DEFAULT, GroupTree.COLONY), "clearing falls back level by level");

            Levels.work(colony, GroupTree.COLONY, Vocations.HAULING, false, Keenness.FIRST);
            ResidentSettings.edit(colony, f.inner, level -> level.work(Vocations.HAULING, WorkRule.FOLLOW.rank(Keenness.THIRD)));
            var licences = f.body.licences();
            var hauling = licences.trade(Vocations.of(Vocations.HAULING).orElseThrow()).orElseThrow();
            helper.assertTrue(!licences.allows(hauling) && licences.keennessOf(hauling) == Keenness.THIRD,
                "permission and priority of one vocation may come from different levels");
            helper.assertFalse(ResidentSettings.edit(colony, UUID.randomUUID(), level -> level.engage(Optional.of(true))),
                "there is no such level");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void movingAndDeletingGroupsChangeEquipmentAndSaySo(GameTestHelper helper) {
        try (var f = new Fixture(helper)) {
            var colony = f.colony;
            UUID who = f.resident;
            var profiles = EquipmentProfiles.of(colony);
            UUID common = profiles.create("Common").id(), guard = profiles.create("Guard").id();
            List<Optional<UUID>> told = new ArrayList<>();
            ResidentSettings.onEquipment((changed, resident) -> {
                if (changed == colony && resident.equals(who)) {
                    told.add(ResidentSettings.read(colony).equipment(who).value());
                }
            });
            equip(colony, GroupTree.COLONY, Optional.of(common));
            equip(colony, f.outer, Optional.of(guard));
            ResidentGroups.assign(colony, Set.of(who), Optional.of(f.inner));
            helper.assertValueEqual(told, List.of(Optional.of(common), Optional.of(guard)), "moving in changes the outfit");
            helper.assertTrue(profiles.residents(guard).equals(List.of(who)) && profiles.residents(common).isEmpty(),
                "a profile knows those who follow it");
            ResidentGroups.assign(colony, Set.of(who), Optional.of(f.outer));
            Levels.engage(colony, f.outer, false);
            helper.assertValueEqual(told.size(), 2, "nobody hears of a change that leaves the outfit alone");
            equip(colony, f.inner, Optional.empty());
            ResidentGroups.assign(colony, Set.of(who), Optional.of(f.inner));
            helper.assertTrue(profiles.assigned(who).isEmpty()
                && ResidentSettings.read(colony).equipment(who).from().equals(f.inner),
                "a group may outfit nobody, which is not the same as following");
            ResidentGroups.delete(colony, f.inner);
            ResidentGroups.delete(colony, f.outer);
            helper.assertValueEqual(told, List.of(Optional.of(common), Optional.of(guard), Optional.empty(),
                Optional.of(guard), Optional.of(common)), "deleting a group takes its settings along");
            helper.assertTrue(ResidentSettings.read(colony).own(f.outer).equals(ResidentSettings.Level.FOLLOW),
                "nothing is kept for a deleted group");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void levelsSurviveReloadAndGoWithTheirResident(GameTestHelper helper) {
        try (var f = new Fixture(helper)) {
            var colony = f.colony;
            equip(colony, f.outer, Optional.empty());
            Levels.hours(colony, f.resident, Optional.of(WorkingHours.DEFAULT));
            Levels.engage(colony, f.resident, false);
            Levels.first(colony, Vocations.HAULING);
            var data = ColonyRegistry.get(helper.getLevel().getServer()).find(colony.id()).orElseThrow();
            var restored = new ColonyData().works();
            restored.keep(ResidentSettings.ID, Reader.of(data.save(new CompoundTag())).child("keeps").orElseThrow()
                .blob(ResidentSettings.ID.toString()).orElseThrow());
            for (UUID scope : List.of(GroupTree.COLONY, f.outer, f.resident)) {
                helper.assertValueEqual(ResidentSettings.read(restored).own(scope), ResidentSettings.read(colony).own(scope),
                    "every setting of a level survives");
            }
            colony.release(f.held, ClaimRelease.LET_GO);
            helper.assertValueEqual(ResidentSettings.read(colony).own(f.resident), ResidentSettings.Level.FOLLOW,
                "a departed resident leaves no settings");
        }
        helper.succeed();
    }

    private static void equip(Colony colony, UUID scope, Optional<UUID> profile) {
        ResidentSettings.edit(colony, scope, level -> level.equipment(Optional.of(profile)));
    }

    private static final class Fixture implements AutoCloseable {
        private final Colony colony;
        private final ResidentEntity body;
        private final UUID resident;
        private final UUID held;
        private final UUID outer;
        private final UUID inner;

        private Fixture(GameTestHelper helper) {
            var level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            body = PersonBody.RESIDENT.get().create(level);
            body.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO)));
            level.addFreshEntity(body);
            resident = body.getUUID();
            held = colony.hold(PersonBody.ID, Claimed.Entity.of(body)).orElseThrow().id();
            outer = ResidentGroups.create(colony, "Village", Optional.empty(), Optional.empty()).orElseThrow();
            inner = ResidentGroups.create(colony, "Crew", Optional.empty(), Optional.of(outer)).orElseThrow();
        }

        @Override
        public void close() {
            colony.raze();
            body.discard();
        }
    }
}

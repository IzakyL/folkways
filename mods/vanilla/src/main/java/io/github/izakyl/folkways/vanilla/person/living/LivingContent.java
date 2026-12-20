package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.card.api.notice.Meter;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.inventory.api.InventoryProviders;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.colony.api.Homes;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.WorkExertion;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.monster.Monster;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;

public final class LivingContent {

    public static final ResourceLocation EATING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "eating");

    public static final ResourceLocation SLEEPING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "sleeping");

    public static final ResourceLocation ID =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "living");

    public static final ResourceLocation BED =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "bed");

    public static final ResourceLocation DINING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "dining");
    public static final ResourceLocation SETTING_TABLE = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "setting_table");
    public static final ResourceLocation DINING_EATING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "dining_eating");
    public static final ResourceLocation DINING_DRINKING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "dining_drinking");

    public static final ResourceLocation WHITELIST = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "food_whitelist");
    public static final ResourceLocation BLACKLIST = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "food_blacklist");

    public static final ResourceLocation FLEXIBLE = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "flexible");
    public static final ResourceLocation DAY_SHIFT = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "day_shift");
    public static final ResourceLocation NIGHT_SHIFT = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "night_shift");

    public static final Schema.Setting.Choice SHIFT = new Schema.Setting.Choice(
        "shift", "folkways.settings.shift", ResourceLocation.withDefaultNamespace("clock"),
        List.of(FLEXIBLE, DAY_SHIFT, NIGHT_SHIFT), FLEXIBLE);

    public static final Schema.Setting FOOD_MODE = new Schema.Setting.Choice(
        "food_mode", "folkways.settings.food_mode", ResourceLocation.withDefaultNamespace("cooked_beef"),
        List.of(WHITELIST, BLACKLIST), WHITELIST);

    public static final Schema.Setting FOOD_SAFETY = new Schema.Setting.Flag(
        "food_safety", "folkways.settings.food_safety", ResourceLocation.withDefaultNamespace("shield"), true);

    public static final Schema.Setting DINING_FOOD = new Schema.Setting.Items(
        "food", "folkways.settings.dining.food", ResourceLocation.withDefaultNamespace("cake"),
        vanilla("bread", "cooked_beef", "cake"));
    public static final Schema.Setting DINING_DRINK = new Schema.Setting.Items(
        "drink", "folkways.settings.dining.drink", ResourceLocation.withDefaultNamespace("glass_bottle"), List.of());
    public static final Schema.Setting DINING_SERVINGS = new Schema.Setting.Count(
        "servings", "folkways.settings.dining.servings", ResourceLocation.withDefaultNamespace("bowl"), 1, 4, 4);

    public static final Schema.Setting FOOD = new Schema.Setting.Items(
        "food", "folkways.settings.food", ResourceLocation.withDefaultNamespace("cooked_beef"),
        List.of(ItemFilter.tag(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "resident_food"))));

    // A resident's belly and sleep on his card: the survival HUD's drumstick, and our own moon for fatigue.
    static final Meter FULLNESS =
        new Meter(ResourceLocation.withDefaultNamespace("hud/food_full"), 0xFFC8813A);

    static final Meter FATIGUE =
        new Meter(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "hud/rest"), 0xFFE8D98C);

    public static void declare(Declaring declaring) {
        io.github.izakyl.folkways.core.front.api.read.Residents.install(ID, new ResidentSnapshots());
        DiningTables.installKeepout();
        InventoryProviders.register(DiningInventory.ID, new DiningInventory());
        declaring.colony(ID, scope -> {
            LivingPresence state = new LivingPresence(scope.colony());
            scope.share(state);
            scope.urges(state::urges);
            scope.tick(state::tick);
            scope.closed(state::closed);
        });
    }

    public static Effects effects(Body body) {
        if (!(body.mob().level() instanceof ServerLevel level)) {
            return Effects.NONE;
        }
        return body.colonyId().flatMap(id -> Colonies.of(level.getServer(), id))
            .flatMap(colony -> colony.service(ID, LivingPresence.class))
            .map(living -> living.effects(body.id(), level, body.mob().blockPosition())).orElse(Effects.NONE);
    }

    public static Optional<com.google.gson.JsonObject> moodExplanation(Body body) {
        if (!(body.mob().level() instanceof ServerLevel level)) {
            return Optional.empty();
        }
        return body.colonyId().flatMap(id -> Colonies.of(level.getServer(), id))
            .flatMap(colony -> colony.service(ID, LivingPresence.class))
            .map(living -> living.mood(body.id()).explanation());
    }

    public static Optional<com.google.gson.JsonObject> relationships(Body body) {
        if (!(body.mob().level() instanceof ServerLevel level)) {
            return Optional.empty();
        }
        return body.colonyId().flatMap(id -> Colonies.of(level.getServer(), id))
            .flatMap(colony -> colony.service(ID, LivingPresence.class)).map(living -> {
                var result = new com.google.gson.JsonObject();
                result.add("relationships", new com.google.gson.Gson().toJsonTree(living.relationships(level, body.id())));
                return result;
            });
    }

    public static void completedWork(io.github.izakyl.folkways.vanilla.person.ResidentEntity person,
            Body.WorkIdentity work) {
        if (person.level() instanceof ServerLevel level) {
            person.colonyId().flatMap(id -> Colonies.of(level.getServer(), id))
                .flatMap(colony -> colony.service(ID, LivingPresence.class))
                .ifPresent(living -> living.completedWork(person, work));
        }
    }

    public static void damaged(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || !(event.getEntity().level() instanceof ServerLevel level)) {
            return;
        }
        if (event.getEntity() instanceof io.github.izakyl.folkways.vanilla.person.ResidentEntity person) {
            witnessed(person, false);
            if (event.getSource().getEntity() instanceof Monster monster) {
                person.colonyId().flatMap(id -> Colonies.of(level.getServer(), id)).ifPresent(colony ->
                    ColonyTopics.record(colony, level, ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "monster_attack"),
                        new ColonyTopics.Content(ColonyTopics.ContentType.ENTITY,
                            BuiltInRegistries.ENTITY_TYPE.getKey(monster.getType()), 1),
                        WorldPos.of(level, person.blockPosition()), Set.of(person.id())));
            }
        }
        if (event.getSource().getEntity() instanceof io.github.izakyl.folkways.vanilla.person.ResidentEntity helper
                && event.getEntity() instanceof net.minecraft.world.entity.Mob attacker
                && attacker.getTarget() instanceof io.github.izakyl.folkways.vanilla.person.ResidentEntity victim
                && helper != victim && helper.colonyId().isPresent() && helper.colonyId().equals(victim.colonyId())
                && victim.getLastHurtByMob() == attacker && victim.tickCount - victim.getLastHurtByMobTimestamp() < 200) {
            helper.colonyId().flatMap(id -> Colonies.of(level.getServer(), id))
                .flatMap(colony -> colony.service(ID, LivingPresence.class)).ifPresent(living -> {
                    living.assignMood(victim.id()).remember(Mood.Kind.HELPED, helper.id(), 12, level.getGameTime());
                    living.changed();
                });
        }
    }

    public static void monsterSlain(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof Monster monster
                && monster.level() instanceof ServerLevel level
                && event.getSource().getEntity() instanceof io.github.izakyl.folkways.vanilla.person.ResidentEntity person) {
            person.colonyId().flatMap(id -> Colonies.of(level.getServer(), id)).ifPresent(colony ->
                ColonyTopics.record(colony, level, ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "monster_slain"),
                    new ColonyTopics.Content(ColonyTopics.ContentType.ENTITY,
                        BuiltInRegistries.ENTITY_TYPE.getKey(monster.getType()), 1),
                    WorldPos.of(level, monster.blockPosition()), Set.of(person.id())));
        }
    }

    public static void witnessed(io.github.izakyl.folkways.vanilla.person.ResidentEntity person, boolean died) {
        if (person.level() instanceof ServerLevel level) {
            person.colonyId().flatMap(id -> Colonies.of(level.getServer(), id))
                .flatMap(colony -> colony.service(ID, LivingPresence.class))
                .ifPresent(living -> living.witnessed(person, died));
        }
    }

    public static boolean onDuty(Colony colony, ServerLevel level, UUID resident) {
        return colony.service(ID, LivingPresence.class).map(living -> living.onDuty(level, resident)).orElse(true);
    }

    public static void setShift(Colony colony, UUID resident, Optional<ResourceLocation> shift) {
        if (shift.isPresent() && !SHIFT.options().contains(shift.get())) {
            return;
        }
        if (colony.residents().stream().anyMatch(member -> member.id().equals(resident) && looksAfter(member))) {
            colony.service(ID, LivingPresence.class).ifPresent(living -> living.setShift(resident, shift));
        }
    }

    static void setShift(Body body, Optional<ResourceLocation> shift) {
        if (body.mob().level() instanceof ServerLevel level) {
            body.colonyId().flatMap(id -> Colonies.of(level.getServer(), id))
                .ifPresent(colony -> setShift(colony, body.id(), shift));
        }
    }

    public static CompoundTag reading(Body body) {
        if (!looksAfter(body.resident()) || !(body.mob().level() instanceof ServerLevel level)) {
            return new CompoundTag();
        }
        return body.colonyId().flatMap(id -> Colonies.of(level.getServer(), id))
            .flatMap(colony -> colony.service(ID, LivingPresence.class).map(living -> {
                CompoundTag tag = living.reading(body.id(), colony.view(level));
                tag.putString("resident", body.id().toString());
                return tag;
            }))
            .orElseGet(CompoundTag::new);
    }

    public static boolean colonyPet(Entity entity, UUID colony) {
        return entity.level() instanceof ServerLevel level && Colonies.of(level.getServer(), colony)
            .filter(found -> ColonyPets.belongsTo(entity, found)).isPresent();
    }

    public static void sleepFinished(SleepFinishedTimeEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            long skipped = event.getNewTime() - level.getDayTime();
            if (skipped > 0) {
                SleepAction.skip(level, skipped);
            }
        }
    }

    public static void petRemoved(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) { return; }
        var entity = event.getEntity();
        var reason = entity.getRemovalReason();
        if (reason == null || !reason.shouldDestroy()) { return; }
        // A parrot is discarded when its saved entity moves onto a player's shoulder.
        if (entity instanceof Parrot && level.getServer().getPlayerList().getPlayers().stream()
                .anyMatch(player -> java.util.stream.Stream.of(player.getShoulderEntityLeft(), player.getShoulderEntityRight())
                    .anyMatch(tag -> tag.hasUUID("UUID") && tag.getUUID("UUID").equals(entity.getUUID())))) { return; }
        for (Colony colony : Colonies.all(level.getServer())) {
            if (ColonyPets.belongsTo(entity, colony)) {
                colony.service(ID, LivingPresence.class).ifPresent(living -> living.petRemoved(entity.getUUID()));
            }
        }
    }

    public static void exerted(WorkExertion event) {
        Bodies.of(event.body()).ifPresent(body -> body.colonyId()
            .flatMap(id -> Colonies.of(event.body().getServer(), id))
            .flatMap(colony -> colony.service(ID, LivingPresence.class))
            .ifPresent(living -> living.exerted(body, event)));
    }

    // Draws onto the human residents' page rather than one of its own.
    public static void enroll(Registering registering) {
        registering.residentLines(ID, colony -> colony.service(ID, LivingPresence.class).map(value -> value));
        Homes.register(ID, colony -> colony.service(ID, LivingPresence.class).map(LivingPresence::homes)
            .orElseGet(Map::of));
        registering.ghostSource(ID, colony -> colony.service(ID, LivingPresence.class).map(value -> value));
        registering.panel(ID, colony -> colony.service(ID, LivingPresence.class).map(ColonyPanel.class::cast));
        for (ResourceLocation delegation : List.of(BED, DINING)) {
            registering.holding(delegation, colony -> colony.service(ID, LivingPresence.class)
                .map(HoldingKind.class::cast));
        }
        registering.holding(DINING, colony -> Optional.of(new HoldingKind() {
            @Override
            public FacilityExtent extent(Held held, ServerLevel level) {
                return held.zone().map(zone -> FacilityExtent.blocks(
                    DiningSupplies.cabinetCells(level, DiningSupplies.cabinetBlocks(level, zone))))
                    .orElse(FacilityExtent.EMPTY);
            }
        }));
        registering.enrollment(ID, new Enrollment(
            List.of(new Delegation(BED, new Shape.Block(Housing::isBed, Housing::sleepingCell),
                ResourceLocation.withDefaultNamespace("red_bed")).in(Category.LIVING),
                new Delegation(DINING, new Shape.Volume(4096), new Schema(List.of(DINING_FOOD, DINING_SERVINGS, DINING_DRINK)),
                    ResourceLocation.withDefaultNamespace("cake"), () -> DiningTables.anyTable() ? Optional.empty()
                        : Optional.of(Component.translatable("folkways.dining.requires_tables"))).in(Category.LIVING)),
            new Schema(List.of(SHIFT, FOOD_MODE, FOOD_SAFETY, FOOD))));
    }

    public static void reconcileBeds(Colony colony, MinecraftServer server) {
        colony.service(ID, LivingPresence.class).ifPresent(living -> living.reconcileBeds(server));
    }

    // What one more settler would ask of this colony; nothing, when it does not keep its residents living.
    public static List<SettlerNeed> settlerNeeds(Colony colony, MinecraftServer server) {
        return colony.service(ID, LivingPresence.class)
            .map(living -> living.settlerNeeds(server))
            .orElseGet(List::of);
    }

    public static List<SettlerNeed> settlerNeeds(Colony colony, MinecraftServer server, int population) {
        return colony.service(ID, LivingPresence.class).map(living -> living.settlerNeeds(server, population))
            .orElseGet(List::of);
    }

    public static List<WorldPos> arrivalBeds(Colony colony, MinecraftServer server) {
        return colony.service(ID, LivingPresence.class).map(living -> living.arrivalBeds(server))
            .orElseGet(List::of);
    }

    public static void arrivalBed(Colony colony, UUID resident, WorldPos bed) {
        colony.service(ID, LivingPresence.class).ifPresent(living -> living.arrivalBed(resident, bed));
    }

    // The meals a resident looked after keeps in their pack, so they are not put away again as soon as fetched.
    public static List<Amount> rations(Colony colony, Body body) {
        if (!looksAfter(body.resident())) {
            return List.of();
        }
        return food(colony)
            .map(food -> List.of(new Amount(food,
                LivingPresence.mealsFor(food, LivingPresence.RATION_DAYS * Hunger.FOOD_PER_DAY))))
            .orElse(List.of());
    }

    static Optional<ItemSpec> food(Colony colony) {
        var settings = Fronts.of(colony).settings(ID);
        return FoodSafety.allowed(settings.items(FOOD.key()), settings.choice(FOOD_MODE.key()).equals(BLACKLIST),
            settings.flag(FOOD_SAFETY.key()));
    }

    static boolean looksAfter(Resident resident) {
        return Participations.between(resident.kind(), Stake.urge(ID)) != Participation.NONE;
    }

    private static List<ItemFilter> vanilla(String... items) {
        return Arrays.stream(items).map(ResourceLocation::withDefaultNamespace).map(ItemFilter::item).toList();
    }
}

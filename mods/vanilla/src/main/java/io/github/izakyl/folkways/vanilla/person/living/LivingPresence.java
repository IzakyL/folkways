package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.build.BuildOrders;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.effect.Scope;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfile;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.effect.perk.PerkLibrary;
import io.github.izakyl.folkways.core.schedule.api.ResidentSchedules;
import io.github.izakyl.folkways.core.schedule.api.ScheduleClock;
import io.github.izakyl.folkways.core.schedule.api.ScheduleGate;
import io.github.izakyl.folkways.core.schedule.api.ScheduleKind;
import io.github.izakyl.folkways.core.schedule.api.ScheduleState;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.RoomUses;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.core.world.api.Fields;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.notice.DebugText;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.colony.api.Sweep;
import io.github.izakyl.folkways.core.combat.api.DefenseControl;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.effect.Modifier;
import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.core.facility.api.control.SlotSnapshot;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.GhostSource;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.Placard;
import io.github.izakyl.folkways.core.front.api.ResidentLines;
import io.github.izakyl.folkways.core.front.api.read.Residents;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.inventory.api.InventorySnapshot;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Delivery;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Doings;
import io.github.izakyl.folkways.core.resident.api.KitCapabilities;
import io.github.izakyl.folkways.core.resident.api.KitProviders;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Disposition;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.WorkExertion;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.patrol.Wards;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;

final class LivingPresence implements ResidentLines, GhostSource, HoldingKind, ColonyPanel {

    // How many memories and bonds the card over a head names; the detail names them all.
    private static final int VITALS_INTERVAL = 10;

    // A resident carries food for this many days, counted by what it nourishes, and goes for more once down to
    // this many days' worth: one walk to the pantry in a couple of days, not one after every meal.
    static final int RATION_DAYS = 3;
    static final int RESTOCK_DAYS = 1;

    static final ResourceLocation EAT = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "eat");

    static final ResourceLocation SLEEP = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "sleep");

    private static final Urge OFF_DUTY = Urge.reserve(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "off_duty"));

    private static final Notice UNCLAIMED_SAID = new Notice("folkways.page.living.unclaimed", List.of());
    private static final Notice CLAIMED_SAID = new Notice("folkways.housing.claimed", List.of());

    private final Colony colony;

    private final Sweep sweep;
    private final Beds beds = new Beds();

    private final Watermark hunger = new Watermark(14, 4, Hunger.REGEN_FOOD_LEVEL);

    private final Map<UUID, Hunger> bellies = new LinkedHashMap<>();

    private final Map<UUID, WorkingHours> shifts = new LinkedHashMap<>();
    private final Map<UUID, Long> slots = new LinkedHashMap<>();
    // When each resident was first read against the schedule, so a newcomer is not blamed for a night before them.
    private final Map<UUID, Long> sleepSeen = new LinkedHashMap<>();

    private final Map<UUID, Component> lastWork = new LinkedHashMap<>();
    private final Map<UUID, Long> lastRemark = new LinkedHashMap<>();
    private final Map<UUID, Mood> moods = new LinkedHashMap<>();
    private final HousingRooms rooms = new HousingRooms();
    private record Nameplate(List<String> lines, Set<WorldPos> beds) { }
    private final Map<WorldPos, Nameplate> nameplates = new LinkedHashMap<>();
    private final Set<WorldPos> editedSigns = new LinkedHashSet<>();
    private final ColonyPets pets;
    private final Leisure leisure;
    private final Conversations conversations;
    private final Dining dining;

    Mood mood(UUID resident) {
        return moods.getOrDefault(resident, new Mood());
    }

    Mood assignMood(UUID resident) {
        return moods.computeIfAbsent(resident, ignored -> new Mood());
    }
    void changed() {
        unwritten = true;
        opinionCache.clear();
    }
    void petRemoved(UUID id) {
        if (pets.removed(id)) { unwritten = true; write(); }
    }

    private record CachedEffects(long tick, ServerLevel level, BlockPos at, boolean night, Effects effects) { }
    private final Map<UUID, CachedEffects> effectCache = new LinkedHashMap<>();

    Effects effects(UUID resident, ServerLevel level, BlockPos at) {
        boolean night = Math.floorMod(level.getDayTime(), (long) ScheduleClock.DAY_TICKS)
            >= ScheduleClock.DAY_TICKS / 2;
        CachedEffects cached = effectCache.get(resident);
        if (cached != null && cached.tick() == level.getGameTime() && cached.level() == level
                && cached.at().equals(at) && cached.night() == night) {
            return withSocial(cached.effects(), level, resident);
        }
        Mood mood = moods.get(resident);
        List<Effects.Part> parts = new ArrayList<>();
        if (mood != null) {
            parts.add(new Effects.Part("mood", Modifier.multiply(Stats.WORK_SPEED, Mood.speed(mood.value))));
        }
        if (level.getEntity(resident) instanceof ResidentEntity person) {
            Effects abilities = person.perks().effects();
            if (night && abilities.has(Stats.NIGHT_OWL)) {
                parts.add(new Effects.Part(PerkLibrary.NIGHT_OWL, Modifier.multiply(Stats.WORK_SPEED, 1.20)));
            } else if (!night && abilities.has(Stats.EARLY_BIRD)) {
                parts.add(new Effects.Part(PerkLibrary.EARLY_BIRD, Modifier.multiply(Stats.WORK_SPEED, 1.20)));
            }
        }
        rooms.requestNearby(level, at);
        for (var space : rooms.spacesAt(level, at)) {
            double factor = HousingRooms.workFactor(space.room().grade().tier);
            if (factor <= 1) {
                continue;
            }
            for (String served : space.uses()) {
                if (!served.contains(":")) {
                    continue;
                }
                var id = ResourceLocation.parse(served);
                var scope = id.equals(Workload.DIG)
                    || id.equals(Workload.PLACE)
                    ? Scope.activity(id)
                    : Scope.trade(id);
                parts.add(new Effects.Part("space/" + space.useId(), new Modifier.Multiply(Stats.WORK_SPEED, factor, scope)));
            }
        }
        BlockPos restAt = bedFor(resident).filter(bed -> bed.in(level))
            .map(bed -> bed.block(level)).orElse(at);
        int bedroom = bedFor(resident).filter(bed -> bed.in(level))
            .map(bed -> rooms.tierAt(level, restAt, "sleep")).orElse(0);
        parts.add(new Effects.Part("room/bedroom", Modifier.multiply(Stats.REST_RATE,
            new double[]{0.8, 1, 1.05, 1.1, 1.2}[bedroom])));
        parts.add(new Effects.Part("room/leisure", Modifier.multiply(Stats.LEISURE_RATE,
            new double[]{1, 1, 1.1, 1.2, 1.3}[rooms.tierAt(level, at, "leisure")])));
        parts.add(new Effects.Part("field/comfort", Modifier.multiply(Stats.REST_RATE,
            comfortRate(Fields.value(level, Fields.COMFORT, restAt) * traitWeight(level, resident, "comfort")))));
        parts.add(new Effects.Part("field/comfort", Modifier.multiply(Stats.LEISURE_RATE,
            comfortRate(Fields.value(level, Fields.COMFORT, at) * traitWeight(level, resident, "comfort")))));
        parts.add(diningPart(level, at));
        Effects result = Effects.of(parts);
        effectCache.put(resident, new CachedEffects(level.getGameTime(), level, at.immutable(), night, result));
        return withSocial(result, level, resident);
    }

    private Effects withSocial(Effects effects, ServerLevel level, UUID resident) {
        return level.getEntity(resident) instanceof ResidentEntity person
            ? effects.with(Effects.of(Relationships.parts(this, level, person))) : effects;
    }

    String sharedRoom(ServerLevel level, UUID first, UUID second) {
        var a = bedFor(first).filter(bed -> bed.in(level));
        var b = bedFor(second).filter(bed -> bed.in(level));
        if (a.isEmpty() || b.isEmpty()) {
            return "";
        }
        var surveyed = rooms.surveyed(level);
        var left = surveyed.stream().filter(room -> room.beds().contains(a.get().block(level))
            && room.room().grade().tier > 0).findFirst();
        var right = surveyed.stream().filter(room -> room.beds().contains(b.get().block(level))
            && room.room().grade().tier > 0).findFirst();
        if (left.isEmpty() || right.isEmpty()) {
            return "";
        }
        if (left.get().cells().equals(right.get().cells())) {
            var room = left.get().room();
            return room.spaciousness() <= 1 ? "cramped" : room.grade().tier >= 2 ? "goodRoom" : "roommate";
        }
        return left.get().door() != null && right.get().door() != null
            && left.get().door().distSqr(right.get().door()) <= 16 ? "neighbour" : "";
    }

    private record Pair(UUID first, UUID second) { }
    private record OpinionCache(long tick, ServerLevel level, Residents.Relationship relationship) { }
    private final Map<Pair, OpinionCache> opinionCache = new LinkedHashMap<>();

    Residents.Relationship relationship(ServerLevel level, UUID first, UUID second) {
        long now = level.getGameTime();
        Pair pair = new Pair(first, second);
        var cached = opinionCache.get(pair);
        if (cached != null && cached.tick() == now && cached.level() == level) {
            return cached.relationship();
        }
        var result = Relationships.read(this, level, first, second);
        opinionCache.put(pair, new OpinionCache(now, level, result));
        return result;
    }

    List<Residents.Relationship> relationships(ServerLevel level, UUID resident) {
        return colony.residents().stream().filter(LivingContent::looksAfter).map(Resident::id)
            .filter(id -> !id.equals(resident)).map(id -> relationship(level, resident, id))
            .filter(relation -> relation.opinion() != 0 || !relation.housing().isEmpty()
                || !relation.family().isEmpty() || !relation.memories().isEmpty())
            .sorted(Comparator.comparingInt((Residents.Relationship relation) -> Math.abs(relation.opinion())).reversed()
                .thenComparing(Residents.Relationship::resident)).toList();
    }

    List<Component> relationshipLines(ServerLevel level, UUID resident) {
        return relationships(level, resident).stream().limit(6).map(relation -> {
            var entity = level.getEntity(relation.resident());
            Component name = entity == null ? Component.literal(relation.resident().toString()) : entity.getDisplayName();
            var line = Component.translatable("folkways.relationship.entry", name,
                Component.translatable("folkways.relationship." + relation.label()), relation.opinion());
            if (!relation.housing().isEmpty()) {
                line.append(" · ").append(Component.translatable("folkways.relationship." + relation.housing()));
            }
            if (!relation.family().isEmpty()) {
                line.append(" · ").append(Component.translatable("folkways.relationship." + relation.family()));
            }
            for (var reason : relation.reasons().stream().limit(3).toList()) {
                line.append(" · ").append(Component.translatable("folkways.relationship." + reason.key()))
                    .append(" " + (reason.amount() > 0 ? "+" : "") + reason.amount());
            }
            return (Component) line;
        }).toList();
    }

    void completedWork(ResidentEntity person, Body.WorkIdentity work) {
        if (!(person.level() instanceof ServerLevel level) || person.activeTrade().isEmpty()) {
            return;
        }
        for (ResidentEntity peer : level.getEntitiesOfClass(ResidentEntity.class, person.getBoundingBox().inflate(6),
                other -> other != person && other.isAlive() && other.colonyId().equals(person.colonyId())
                    && other.activeTrade().equals(person.activeTrade())
                    && other.activeWork().filter(active -> active.doing().equals(work.doing()) && active.facility().equals(work.facility())).isPresent())) {
            assignMood(person.id()).remember(Mood.Kind.WORKED_TOGETHER, peer.id(), 4, level.getGameTime());
            assignMood(peer.id()).remember(Mood.Kind.WORKED_TOGETHER, person.id(), 4, level.getGameTime());
            changed();
        }
    }

    void witnessed(ResidentEntity person, boolean died) {
        if (!(person.level() instanceof ServerLevel level)) {
            return;
        }
        for (ResidentEntity peer : level.getEntitiesOfClass(ResidentEntity.class, person.getBoundingBox().inflate(12),
                other -> other != person && other.isAlive() && other.colonyId().equals(person.colonyId())
                    && other.hasLineOfSight(person))) {
            var relation = Relationships.read(this, level, peer.id(), person.id());
            if (relation.opinion() >= 20 || !relation.family().isEmpty()) {
                assignMood(peer.id()).remember(died ? Mood.Kind.SAW_DIE : Mood.Kind.SAW_HURT, person.id(),
                    died ? -10 : -4, level.getGameTime());
                changed();
            }
        }
    }

    static double traitWeight(ServerLevel level, UUID resident, String key) {
        return level.getEntity(resident) instanceof ResidentEntity person ? person.traitWeight(key) : 1;
    }

    private static double comfortRate(double comfort) {
        return 1 + comfort * (comfort < 0 ? 0.15 / 4 : 0.10 / 4);
    }

    Optional<HousingRooms.Room> roomAt(ServerLevel level, BlockPos at) {
        rooms.requestNearby(level, at);
        return rooms.roomAt(level, at);
    }

    Optional<HousingRooms.Room> bedroom(ServerLevel level, UUID resident) {
        return bedFor(resident).filter(at -> at.in(level)).map(at -> rooms.request(level, at.block(level)));
    }

    Optional<Component> lastWork(UUID resident) {
        return Optional.ofNullable(lastWork.get(resident));
    }

    private Effects.Part diningPart(ServerLevel level, BlockPos at) {
        return new Effects.Part("room/dining", Modifier.add(Stats.DINING_MOOD,
            new int[]{0, 1, 3, 5, 7}[rooms.tierAt(level, at, "dining")]));
    }

    int diningMood(ServerLevel level, BlockPos table) {
        rooms.requestNearby(level, table);
        return (int) Effects.of(List.of(diningPart(level, table))).value(Stats.DINING_MOOD);
    }

    private boolean unwritten;

    LivingPresence(Colony colony) {
        this.colony = colony;
        this.pets = new ColonyPets(colony, rooms);
        HousingRooms.register(colony.id(), rooms);
        this.leisure = new Leisure(colony, this);
        this.conversations = new Conversations(colony, this);
        this.dining = new Dining(colony, this);
        this.sweep = new Sweep(colony, LivingContent.ID, 100);
        load(Reader.of(colony.kept(LivingContent.ID)));
    }


    private void refreshSpaces(ColonyView view) {
        var level = view.level();
        Map<RoomUses.Use, List<Set<BlockPos>>> areas = new LinkedHashMap<>();
        for (var use : RoomUses.spaces()) {
            if (use.region().equals("facility")) {
                var owner = ResourceLocation.parse(use.delegation());
                areas.put(use, view.claims().stream().filter(claim -> claim.owner().equals(owner)
                        && claim.what() instanceof Claimed.Area)
                    .map(claim -> claim.what().cells().stream().filter(at -> at.in(level))
                        .map(at -> at.block(level)).collect(Collectors.toSet())).toList());
            } else if (use.region().equals("excavation")) {
                areas.put(use, BuildOrders.excavations(colony, level));
            }
        }
        rooms.refreshSpaces(level, areas, view.blocks(WaresContent.STORE));
    }

    void refresh(MinecraftServer server) {
        dining.refresh(server);
        reconcileBeds(server);
        Set<UUID> belonging = new LinkedHashSet<>();
        for (Resident resident : colony.residents()) {
            belonging.add(resident.id());
        }
        for (ColonyView view : colony.views(server)) {
            Set<BlockPos> heldBeds = view.blocks(LivingContent.BED);
            refreshSpaces(view);
            rooms.retain(view.level(), heldBeds);
            for (BlockPos bed : heldBeds) {
                rooms.request(view.level(), bed);
            }
        }
        unwritten |= bellies.keySet().retainAll(belonging);
        unwritten |= shifts.keySet().retainAll(belonging);
        unwritten |= moods.keySet().retainAll(belonging);
        effectCache.keySet().retainAll(belonging);
        sleepSeen.keySet().retainAll(belonging);
        opinionCache.keySet().removeIf(pair -> !belonging.contains(pair.first()) || !belonging.contains(pair.second()));
        lastWork.keySet().retainAll(belonging);
        lastRemark.keySet().retainAll(belonging);
        slots.keySet().retainAll(belonging);
        leisure.retain(belonging);
        conversations.retain(belonging);
        hunger.retain(belonging);
        nameplates(server);
        write();
    }

    private void nameplates(MinecraftServer server) {
        Map<ServerLevel, Map<HousingRooms.Cached, Set<BlockPos>>> signs = new LinkedHashMap<>();
        for (ColonyView view : colony.views(server)) { signs.put(view.level(), rooms.signsOf(view.level())); }
        // A sign broken and placed again is a new sign, not the one a player edited.
        unwritten |= editedSigns.removeIf(at -> at.level(server)
            .filter(level -> level.isLoaded(at.block(level)))
            .filter(level -> !(level.getBlockEntity(at.block(level)) instanceof SignBlockEntity)).isPresent());
        for (WorldPos at : List.copyOf(nameplates.keySet())) {
            Optional<ServerLevel> where = at.level(server);
            if (where.isEmpty() || !where.get().isLoaded(at.block(where.get()))) { continue; }
            ServerLevel level = where.get();
            Nameplate plate = nameplates.get(at);
            if (!(level.getBlockEntity(at.block(level)) instanceof SignBlockEntity sign)) {
                nameplates.remove(at);
                unwritten = true;
            } else if (!matches(level, sign, plate.lines())) {
                nameplates.remove(at);
                editedSigns.add(at);
                unwritten = true;
            } else if (plate.beds().stream().noneMatch(bed -> beds.sleeperOf(bed).isPresent())
                    || misplaced(level, at, plate, signs.getOrDefault(level, Map.of()))) {
                lettering(level, sign, List.of());
                nameplates.remove(at);
                unwritten = true;
            }
        }
        Set<WorldPos> used = new LinkedHashSet<>();
        for (var in : signs.entrySet()) {
            ServerLevel level = in.getKey();
            for (var owned : in.getValue().entrySet()) {
                HousingRooms.Cached room = owned.getKey();
                if (!level.isLoaded(room.anchor())) { continue; }
                Set<WorldPos> members = new LinkedHashSet<>();
                List<Component> names = new ArrayList<>();
                boolean resolved = true;
                for (BlockPos bed : room.beds().stream().sorted().toList()) {
                    WorldPos member = WorldPos.of(level, bed);
                    members.add(member);
                    Optional<UUID> sleeper = beds.sleeperOf(member);
                    if (sleeper.isEmpty()) { continue; }
                    Entity found = level.getEntity(sleeper.get());
                    if (found == null || !level.isLoaded(bed)) {
                        resolved = false;
                    } else {
                        names.add(found.getDisplayName());
                    }
                }
                if (!resolved || names.isEmpty()) { continue; }
                boolean waiting = nameplates.entrySet().stream().anyMatch(entry -> entry.getKey().in(level)
                    && !level.isLoaded(entry.getKey().block(level))
                    && entry.getValue().beds().stream().anyMatch(members::contains));
                if (waiting) { continue; }
                names.sort(Comparator.comparing(Component::getString));
                List<WorldPos> candidates = owned.getValue().stream()
                    .sorted(Comparator.<BlockPos>comparingDouble(at -> at.distSqr(room.anchor()))
                        .thenComparing(Comparator.naturalOrder()))
                    .map(at -> WorldPos.of(level, at))
                    .filter(at -> !used.contains(at) && !editedSigns.contains(at)).toList();
                Optional<WorldPos> chosen = candidates.stream().filter(at -> nameplates.containsKey(at)
                    && nameplates.get(at).beds().stream().anyMatch(members::contains)).findFirst();
                if (chosen.isEmpty()) {
                    chosen = candidates.stream().filter(at -> !nameplates.containsKey(at))
                        .filter(at -> level.isLoaded(at.block(level)))
                        .filter(at -> level.getBlockEntity(at.block(level)) instanceof SignBlockEntity)
                        .filter(at -> empty((SignBlockEntity) level.getBlockEntity(at.block(level)))).findFirst();
                }
                if (chosen.isEmpty()) { continue; }
                WorldPos at = chosen.get();
                if (!level.isLoaded(at.block(level))) { continue; }
                used.add(at);
                List<String> lines = new ArrayList<>();
                for (int line = 0; line < 8; line++) {
                    Component name = line < names.size() ? names.get(line) : Component.empty();
                    lines.add(Component.Serializer.toJson(name, level.registryAccess()));
                }
                Nameplate plate = new Nameplate(List.copyOf(lines), Set.copyOf(members));
                if (!plate.equals(nameplates.get(at))) {
                    lettering(level, (SignBlockEntity) level.getBlockEntity(at.block(level)), lines);
                    nameplates.put(at, plate);
                    unwritten = true;
                }
            }
        }
    }

    private static boolean misplaced(ServerLevel level, WorldPos at, Nameplate plate,
                                      Map<HousingRooms.Cached, Set<BlockPos>> signs) {
        boolean surveyed = false;
        for (var entry : signs.entrySet()) {
            if (entry.getKey().beds().stream().map(bed -> WorldPos.of(level, bed))
                    .noneMatch(plate.beds()::contains)) { continue; }
            surveyed = true;
            if (entry.getValue().contains(at.block(level))) { return false; }
        }
        return surveyed;
    }

    private static boolean empty(SignBlockEntity sign) {
        for (boolean front : List.of(true, false)) {
            for (int line = 0; line < 4; line++) {
                if (!sign.getText(front).getMessage(line, false).getString().isBlank()
                        || !sign.getText(front).getMessage(line, true).getString().isBlank()) { return false; }
            }
        }
        return true;
    }

    private static boolean matches(ServerLevel level, SignBlockEntity sign, List<String> lines) {
        for (int line = 0; line < 8; line++) {
            SignText text = sign.getText(line < 4);
            for (boolean filtered : List.of(false, true)) {
                String current = Component.Serializer.toJson(text.getMessage(line % 4, filtered), level.registryAccess());
                if (!current.equals(lines.get(line))) { return false; }
            }
        }
        return true;
    }

    private static void lettering(ServerLevel level, SignBlockEntity sign, List<String> lines) {
        for (boolean front : List.of(true, false)) {
            SignText text = sign.getText(front);
            for (int line = 0; line < 4; line++) {
                int index = front ? line : line + 4;
                Component name = index < lines.size()
                    ? Component.Serializer.fromJson(lines.get(index), level.registryAccess()) : Component.empty();
                text = text.setMessage(line, name);
            }
            sign.setText(text, front);
        }
        sign.setChanged();
        level.sendBlockUpdated(sign.getBlockPos(), sign.getBlockState(), sign.getBlockState(), Block.UPDATE_CLIENTS);
    }

    void reconcileBeds(MinecraftServer server) {
        Set<UUID> belonging = colony.residents().stream().map(Resident::id)
            .collect(Collectors.toSet());
        for (ColonyView view : colony.views(server)) {
            unwritten |= beds.sweep(view, belonging);
        }
        write();
    }

    public void tick(MinecraftServer server) {
        dining.tick(server);
        sweep.tick(server, this::refresh, this::goals);
        for (ColonyView view : colony.views(server)) {
            for (BlockPos bed : view.blocks(LivingContent.BED).stream().sorted().toList()) {
                rooms.request(view.level(), bed);
            }
        }
        rooms.tick();
        effectCache.clear();
        opinionCache.clear();
        if (pets.tick(server)) { unwritten = true; write(); }
        for (ColonyView view : colony.views(server)) {
            ServerLevel level = view.level();
            boolean naturalRegen = level.getGameRules().getBoolean(GameRules.RULE_NATURAL_REGENERATION);
            for (Resident resident : view.residents()) {
                if (!LivingContent.looksAfter(resident)) {
                    continue;
                }
                Entity found = level.getEntity(resident.id());
                if (!(found instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()) {
                    continue;
                }
                Hunger his = bellies.computeIfAbsent(resident.id(), id -> new Hunger());
                his.setExhaustionRateMul((float) view.effectsOf(resident).value(Stats.APPETITE));
                if (server.getTickCount() % VITALS_INTERVAL == 0) {
                    Bodies.of(living).flatMap(Body::doing).ifPresent(doing -> {
                        var job = doing.toward().orElse(doing.what());
                        if (!Set.of("walking", "idle", "sleeping", "eat", "sleep",
                                "strolling", "petting", "recreating", "dining", "drinking").contains(job.getPath())) {
                            lastWork.put(resident.id(), Component.translatableWithFallback(
                                "folkways.doing." + job.toString().replace(':', '.'), job.toString()));
                        }
                    });
                    if (living instanceof ResidentEntity person) { conversations.check(view, person); }
                    autoFeed(living, his, level);
                    step(living, his, level, naturalRegen);
                    Mood mood = assignMood(resident.id());
                    Optional<WorldPos> bed = bedFor(resident.id()).filter(at -> at.in(level));
                    int home = bed.isEmpty() ? -12 : rooms.request(level, bed.get().block(level)).grade().mood;
                    if (living.getLastHurtByMob() != null
                            && living.tickCount - living.getLastHurtByMobTimestamp() < VITALS_INTERVAL) {
                        mood.attacked(level.getGameTime());
                        Fields.attack(level, resident.id(), living.blockPosition());
                    }
                    double safety = Fields.value(level, Fields.SAFETY, living.blockPosition());
                    boolean rain = level.isRainingAt(living.blockPosition());
                    int environment = (int) Math.round(bed.map(at -> rooms.homeComfort(level, at.block(level)))
                        .orElseGet(() -> Fields.value(level, Fields.COMFORT, living.blockPosition())));
                    Effects traits = view.effectsOf(resident);
                    // The schedule's sleep slots decide fatigue; a bed and a slept night settle it.
                    int shift = mood.step(level.getGameTime(), his.foodLevel(), fatigueDeficit(resident.id(), level),
                        home, safety, rain, traits.value(Stats.DISCOMFORT), Wards.comfort(level, living.blockPosition()), environment,
                        traitWeight(level, resident.id(), "safety"), traitWeight(level, resident.id(), "comfort"),
                        traitWeight(level, resident.id(), "fine_meal"),
                        living instanceof ResidentEntity person ? (int) Math.round(person.traitOffset("mood")) : 0,
                        fatigueScale(living, traits));
                    effectCache.remove(resident.id());
                    long now = level.getGameTime();
                    if (now - lastRemark.getOrDefault(resident.id(), -24000L) >= 1200) {
                        var notable = mood.experiences.stream().filter(part -> Math.abs(part.amount()) >= 6
                            && now - mood.sinceId(part.id()) <= VITALS_INTERVAL).findFirst();
                        var housing = mood.events.stream().filter(event -> event.at() == now
                            && event.reason().equals("housing") && event.amount() >= 3).findFirst();
                        if (notable.isPresent() || housing.isPresent()) {
                            lastRemark.put(resident.id(), now);
                            var reason = notable.map(part -> new Residents.Reason(part.id(), part.amount()))
                                .orElseGet(() -> new Residents.Reason("housing", housing.orElseThrow().amount()));
                            Residents.chatStarted(new Residents.Chat(level, colony, resident.id(), resident.id(),
                                now + 100, Optional.of(reason)));
                        }
                    }
                    if (shift != 0) {
                        MoodSparks.show(level, living, shift > 0);
                    }
                    unwritten = true;
                }
                if (living instanceof ResidentEntity person) {
                    conversations.look(level, person);
                    person.foodLevel(20.0F * his.foodLevel() / Hunger.MAX_FOOD_LEVEL);
                }
            }
        }
    }

    void exerted(Body body, WorkExertion effort) {
        if (!LivingContent.looksAfter(body.resident())) {
            return;
        }
        ServerLevel level = (ServerLevel) body.mob().level();
        Hunger his = bellies.computeIfAbsent(body.id(), id -> new Hunger());
        his.setExhaustionRateMul((float) body.effects().value(Stats.APPETITE));
        his.addExhaustion((float) (effort.workDone() * Hunger.WORK_EXHAUSTION_PER_UNIT
            + effort.distance() * Hunger.WALK_EXHAUSTION_PER_BLOCK), level.getDifficulty());
        unwritten = true;
    }

    // The fatigue mood penalty is weighted by the resident's perks, hauling work included.
    private static double fatigueScale(Entity entity, Effects effects) {
        boolean hauling = Bodies.of(entity).flatMap(Body::doing)
            .map(doing -> doing.toward().orElse(doing.what()).getPath())
            .filter(path -> path.equals("fetching") || path.equals("stowing") || path.equals("picking_up"))
            .isPresent();
        return hauling ? effects.value(Stats.FATIGUE, Vocations.HAULING) : effects.value(Stats.FATIGUE);
    }

    private void autoFeed(LivingEntity entity, Hunger hunger, ServerLevel level) {
        var loaded = Bodies.of(entity);
        if (loaded.isEmpty() || hunger.foodLevel() >= Hunger.REGEN_FOOD_LEVEL
            || KitProviders.capabilities(loaded.get())
                .ability(KitCapabilities.AUTO_FEED) <= 0) {
            return;
        }
        Body body = loaded.get();
        var pack = body.pack();
        for (int slot = 0; slot < pack.getContainerSize(); slot++) {
            ItemStack stack = pack.getItem(slot);
            FoodProperties food = stack.isEmpty() ? null : stack.getFoodProperties(entity);
            if (!wouldEat(body.id(), stack, food)) {
                continue;
            }
            var outcome = EatAction.consume(level, body.mob(), body.id(), body.mob()::spawnAtLocation,
                this, pack, slot);
            if (outcome instanceof io.github.izakyl.folkways.core.work.api.Outcome.Done done) {
                for (ItemStack made : done.made()) {
                    ItemStack rest = io.github.izakyl.folkways.core.item.api.Containers.insert(pack, made);
                    if (!rest.isEmpty()) {
                        body.mob().spawnAtLocation(rest);
                    }
                }
            }
            return;
        }
    }

    private void step(LivingEntity body, Hunger his, ServerLevel level, boolean naturalRegen) {
        float delta = his.stepVitals(VITALS_INTERVAL, body.getHealth(), body.getMaxHealth(),
            level.getDifficulty(), naturalRegen);
        if (delta > 0.0F) {
            unwritten = true;
            body.heal(delta);
        } else if (delta < 0.0F) {
            body.hurt(level.damageSources().starve(), -delta);
        }
    }

    void setShift(UUID resident, Optional<WorkingHours> shift) {
        if (shift.isPresent()) {
            shifts.put(resident, shift.get());
        } else {
            shifts.remove(resident);
        }
        unwritten = true;
        write();
    }

    private WorkingHours inheritedShift(UUID resident) {
        return EquipmentProfiles.of(colony).assigned(resident)
            .map(EquipmentProfile::shift)
            .filter(hours -> !hours.equals(WorkingHours.INHERIT))
            .orElseGet(() -> Fronts.of(colony).settings(LivingContent.ID).hours(LivingContent.SHIFT.key()));
    }

    private SleepRhythm rhythm(ServerLevel level, UUID resident) {
        WorkingHours shift = shifts.get(resident);
        return SleepRhythm.of(colony, level, shift == null ? inheritedShift(resident) : shift);
    }

    boolean onDuty(ServerLevel level, UUID resident) {
        return rhythm(level, resident).onDuty();
    }

    public List<Urge> urges(Worker who, ColonyView colony) {
        List<Urge> felt = new ArrayList<>();
        ServerLevel level = colony.level();
        SleepRhythm rhythm = rhythm(level, who.resident().id());
        Optional<ScheduleKind> slot = ScheduleGate.now(this.colony, level, who.resident());
        if (slot.isEmpty()) {
            eating(who, colony).ifPresent(felt::add);
            sleeping(who, colony, rhythm).ifPresent(felt::add);
            if (felt.isEmpty() && this.colony.residents().contains(who.resident())) {
                dining.drinking(who, colony).ifPresent(felt::add);
                if (felt.isEmpty()) { leisure.urge(who, colony).ifPresent(felt::add); }
            }
            // A passive reservation stops colony labour without blocking meals, commands or flight.
            if (!rhythm.onDuty()) {
                felt.add(OFF_DUTY);
            }
            return List.copyOf(felt);
        }
        // A slot boundary ends whatever the resident was doing, so nothing they started in the last slot runs on
        // into this one: the next slot begins from where they stand.
        if (slotEnds(who.resident().id(), level.getDayTime())) {
            return List.of(OFF_DUTY);
        }
        boolean member = this.colony.residents().contains(who.resident());
        switch (slot.get()) {
            case WORK -> {
                // Work comes first: the planned pipeline, kept to work slots by ScheduleGate.workTime, offers the
                // resident's work. A meal and a drink remain survival valves waiting behind work. With no work
                // ready the registered leisure fallback keeps the resident from standing idle; it is an IDLE urge
                // that never preempts, so the runtime withholds it whenever work is ready and yields it as soon
                // as work appears, turning to the job at once.
                Optional<Urge> meal = eating(who, colony);
                if (meal.isPresent()) {
                    felt.add(starving(who) ? meal.get() : asFallback(meal.get()));
                }
                if (felt.isEmpty() && member) {
                    dining.drinking(who, colony).map(LivingPresence::asFallback).ifPresent(felt::add);
                    if (felt.isEmpty()) { leisure.urge(who, colony, true).ifPresent(felt::add); }
                }
                if (!rhythm.onDuty()) {
                    felt.add(OFF_DUTY);
                }
            }
            case LEISURE -> {
                // A leisure slot takes leisure actions only: the registered leisure actions in LeisureActions,
                // with eating and drinking as survival valves while they are needed. Leisure.urge never withholds
                // a scheduled leisure action, and its registry always has the relaxing fallback, so the slot
                // cannot fall through to no action.
                eating(who, colony).ifPresent(felt::add);
                if (felt.isEmpty() && member) {
                    dining.drinking(who, colony).ifPresent(felt::add);
                    if (felt.isEmpty()) { leisure.urge(who, colony, true).ifPresent(felt::add); }
                }
                felt.add(OFF_DUTY);
            }
            case SLEEP -> {
                // The night takes no work, no leisure and no ordinary meal; only a critical hunger may break it.
                if (starving(who)) {
                    eating(who, colony).ifPresent(felt::add);
                }
                scheduledSleeping(who, colony).ifPresent(felt::add);
                felt.add(OFF_DUTY);
            }
        }
        return List.copyOf(felt);
    }

    /**
     * Whether a slot boundary lies between the slot this resident last acted in and this one, and so ends what
     * they were doing. No activity crosses a boundary, except that two neighbouring sleep slots are one night and
     * a run may cross the day boundary, so sleep keeps its progress there.
     */
    private boolean slotEnds(UUID resident, long dayTime) {
        long slot = ScheduleClock.absoluteSlot(dayTime);
        Long seen = slots.put(resident, slot);
        if (seen == null || seen == slot) {
            return false;
        }
        if (seen + 1 == slot) {
            String today = ResidentSchedules.read(colony, dayTime).slotsOf(resident);
            int before = (int) Math.floorMod(seen, (long) ScheduleClock.SLOTS);
            int now = (int) Math.floorMod(slot, (long) ScheduleClock.SLOTS);
            if (today.charAt(before) == ScheduleKind.SLEEP.letter()
                    && today.charAt(now) == ScheduleKind.SLEEP.letter()) {
                return false;
            }
        }
        return true;
    }

    /** Whether the resident's hunger has reached the point where it overrides whatever the day asks of them. */
    private boolean starving(Worker who) {
        return foodLevelOf(who.resident().id()).filter(hunger::urgent).isPresent();
    }

    /** The same urge, offered only while no work is ready: it ranks below work and never cuts into it. */
    private static Urge asFallback(Urge urge) {
        return new Urge(urge.id(), urge.weight(), false, urge.take(), Urge.Priority.IDLE,
            urge.reservation(), false, urge.disposition());
    }

    /**
     * Sleep as the schedule asks for it: the walk home starts with the sleep run and never before it, and the run
     * ends at the first slot that is not sleep.
     */
    private Optional<Urge> scheduledSleeping(Worker who, ColonyView colony) {
        if (directed(who.resident().id())) {
            return Optional.empty();
        }
        ServerLevel level = colony.level();
        Optional<WorldPos> bed = bedFor(who.resident().id()).filter(where -> where.in(level));
        if (bed.isEmpty()) {
            return Optional.empty();
        }
        OptionalInt left = ScheduleGate.sleepTicksLeft(this.colony, level, who.resident());
        if (left.isEmpty()) {
            return Optional.empty();
        }
        Urge sleep = new Urge(SLEEP, Urge.SPARE, !who.effects().has(Stats.PATIENT),
            () -> new SleepAction(this, level, bed.get().block(level), left.getAsInt(), who.resident(), true))
            .withPreemption(Disposition.END);
        return Optional.of(sleep);
    }

    /** Whether the resident's schedule has left its sleep run, whatever the night still owes. */
    boolean sleepOverdue(ServerLevel level, Resident resident) {
        return resident != null
            && ScheduleGate.now(colony, level, resident).filter(kind -> kind != ScheduleKind.SLEEP).isPresent();
    }

    private Optional<Urge> eating(Worker who, ColonyView colony) {
        Optional<Integer> level = foodLevelOf(who.resident().id());
        if (level.isEmpty() || !hunger.holds(who.resident().id(), level.get())) {
            return Optional.empty();
        }
        ServerLevel where = colony.level();
        BlockPos at = who.body().blockPosition();
        boolean urgent = hunger.urgent(level.get());
        // Someone already bringing food to the table should finish serving it, even when another
        // resident has just set the first dish. Otherwise dining can interrupt the second delivery.
        boolean settingTable = Bodies.of(who.body()).flatMap(body -> body.doing())
            .filter(doing -> doing.what().equals(LivingContent.SETTING_TABLE)
                || doing.toward().filter(LivingContent.SETTING_TABLE::equals).isPresent()).isPresent();
        boolean preempts = !settingTable && (urgent || !who.effects().has(Stats.PATIENT));
        double weight = urgent ? Urge.NOW : Urge.SPARE;
        Optional<Urge> meal = dining.urge(who, colony, weight, preempts);
        if (meal.isPresent()) { return meal; }
        if (!carriesAMeal(who)) { return Optional.empty(); }
        var observed = this.colony.inventory().snapshot().residents().get(who.resident().id());
        if (observed == null || observed.state() != InventorySnapshot.State.OBSERVED) { return Optional.empty(); }
        return Optional.of(new Urge(EAT, weight, preempts,
            () -> new EatAction(where, this, who.resident().id(), at, observed.version())));
    }

    // The fallback for a resident no schedule covers: off duty on fixed hours, or night for flexible hours.
    private Optional<Urge> sleeping(Worker who, ColonyView colony, SleepRhythm rhythm) {
        // Withdrawing this urge also lets the same runner finish an existing sleeping gesture
        // safely.
        // A passive selection, a retained shortcut and failed waiting all remain player control.
        if (directed(who.resident().id())) {
            return Optional.empty();
        }
        ServerLevel level = colony.level();
        Optional<WorldPos> bed = bedFor(who.resident().id()).filter(where -> where.in(level));
        double blocks = walkHome(who.body(), bed, level, rhythm);
        int lead = SleepRhythm.lead(blocks);
        if (!rhythm.sleepDue(lead) || bed.isEmpty()) {
            return Optional.empty();
        }
        BlockPos where = bed.get().block(level);
        Urge sleep = new Urge(SLEEP, Urge.SPARE, !who.effects().has(Stats.PATIENT),
            () -> new SleepAction(this, level, where, rhythm.sleepTicks(lead)))
            .withPreemption(Disposition.END);
        return Optional.of(sleep);
    }

    // Without a bed here, or a clock to beat, there is no walk to plan for.
    private static double walkHome(Entity body, Optional<WorldPos> bed, ServerLevel level, SleepRhythm rhythm) {
        if (body == null || !rhythm.cycles()) {
            return 0.0D;
        }
        // Block to block, with a shipboard bed first carried into world space.
        return bed.flatMap(at -> WorldSpaces.world(level, at))
            .map(at -> Math.sqrt(body.blockPosition().distSqr(BlockPos.containing(at)))).orElse(0.0D);
    }

    @Override
    public List<Line> debugResidentLines(UUID resident, ColonyView view) {
        Hunger belly = bellies.get(resident);
        if (belly == null) {
            return List.of();
        }
        List<Line> lines = new ArrayList<>();
        if (belly != null) {
            lines.add(debugLine("hunger", belly.foodLevel(), belly.saturation(), belly.exhaustion()));
            var reading = hunger.reading(resident);
            lines.add(marks("hunger_mark", reading.engaged(), reading.holdAt(), reading.urgentAt(),
                reading.restoreTo()));
        }
        Optional<WorldPos> bed = bedFor(resident);
        Entity entity = view.level().getEntity(resident);
        SleepRhythm rhythm = rhythm(view.level(), resident);
        double blocks = walkHome(entity, bed, view.level(), rhythm);
        int lead = SleepRhythm.lead(blocks);
        int sleepSlots = ScheduleGate.sleepSlots(this.colony, view.level(), resident);
        int limit = fatigueLimit(resident, view.level());
        int deficit = fatigueDeficit(resident, view.level());
        lines.add(debugLine("sleep_slots", Math.min(sleepSlots, limit), limit, deficit));
        lines.add(debugLine("sleep_rhythm", rhythm.now(), lead, debugWord(!rhythm.cycles() ? "still_clock"
            : rhythm.nightAt(lead) ? "night" : "day"), rhythm.sleepDue(lead)));
        Optional<ScheduleKind> kind = ScheduleGate.now(colony, view.level(), resident);
        String sleep = directed(resident) ? "directed"
            : kind.isPresent() ? (kind.get() != ScheduleKind.SLEEP ? "not_sleep_slot"
                : bed.isEmpty() ? "no_bed" : !bed.get().in(view.level()) ? "bed_elsewhere" : "none")
            : rhythm.scheduled() && rhythm.onDuty() ? "on_duty"
            : !rhythm.sleepDue(lead) ? "not_night"
            : bed.isEmpty() ? "no_bed" : !bed.get().in(view.level()) ? "bed_elsewhere" : "none";
        lines.add(debugLine("sleep", debugWord(sleep), DebugText.where(bed.map(at -> at.in(view.level().dimension())
            ? at.cell().toShortString() : at.toString()).orElse("-"))));
        var observed = colony.inventory().snapshot().residents().get(resident);
        boolean seen = observed != null && observed.state() == InventorySnapshot.State.OBSERVED;
        boolean meal = seen && entity instanceof LivingEntity living && observed.pack().stream().anyMatch(bagSlot -> {
            ItemStack stack = bagSlot.stackCopy();
            return wouldEat(resident, stack, stack.isEmpty() ? null : stack.getFoodProperties(living));
        });
        String eat = belly == null ? "vitals_unobserved" : !hunger.reading(resident).engaged() ? "not_hungry"
            : !seen ? "inventory_unobserved" : !meal ? "no_meal" : "none";
        lines.add(debugLine("eat", debugWord(eat)));
        if (seen && entity instanceof LivingEntity living) {
            Optional<ItemSpec> food = LivingContent.food(colony);
            food.ifPresent(spec -> lines.add(debugLine("ration", nourishing(observed.pack(), spec, living),
                RESTOCK_DAYS * Hunger.FOOD_PER_DAY)));
        }
        if (entity instanceof net.minecraft.world.entity.Mob mob && !mob.getNavigation().isDone()) {
            BlockPos target = mob.getNavigation().getTargetPos();
            if (target != null) {
                lines.add(debugLine("walking_target", DebugText.where(target.toShortString())));
            }
        }
        return List.copyOf(lines);
    }

    private static Line debugLine(String key, Object... args) {
        return DebugText.line(key, args);
    }

    // The watermarks always matter; whether they are engaged only when they are.
    private static Line marks(String key, boolean engaged, Object hold, Object urgent, Object restore) {
        var line = DebugText.text(key, hold, urgent, restore);
        if (engaged) {
            line.append(" · ").append(DebugText.word("engaged"));
        }
        return Line.text(line);
    }

    private static Component debugWord(String key) {
        return DebugText.word(key);
    }

    private boolean directed(UUID resident) {
        return DefenseControl.of(colony).reserved(resident) || DefenseControl.of(colony).current(resident).isPresent();
    }

    void staleMeal(UUID resident, InventorySnapshot.Version observed) {
        colony.inventoryFeedback().staleResident(resident, observed);
    }

    private boolean carriesAMeal(Worker who) {
        var resident = colony.inventory().snapshot().residents().get(who.resident().id());
        if (resident == null || resident.state() != InventorySnapshot.State.OBSERVED) {
            colony.inventory().ensureObservedResident(who.resident().id());
            return false;
        }
        for (SlotSnapshot slot : resident.pack()) {
            ItemStack stack = slot.stackCopy();
            FoodProperties food = stack.isEmpty() ? null : stack.getFoodProperties(who.body());
            if (wouldEat(who.resident().id(), stack, food)) {
                return true;
            }
        }
        return false;
    }

    Optional<Integer> foodLevelOf(UUID resident) {
        Hunger belly = bellies.get(resident);
        return belly == null ? Optional.empty() : Optional.of(belly.foodLevel());
    }

    boolean wouldEat(UUID resident, ItemStack stack, FoodProperties food) {
        Hunger belly = bellies.get(resident);
        return belly != null && FoodSafety.usable(Fronts.of(colony).settings(LivingContent.ID), stack, food)
            && belly.canEatMeal(food)
            && FoodSafety.matches(Fronts.of(colony).settings(LivingContent.ID), stack);
    }

    // A served table meal is chosen by the dining area's own list, so only the belly decides.
    boolean wouldEat(UUID resident, FoodProperties food) {
        Hunger belly = bellies.get(resident);
        return belly != null && belly.canEatMeal(food);
    }

    void ate(UUID resident, FoodProperties food, ItemStack eaten, long now) {
        Hunger belly = bellies.get(resident);
        if (belly != null) {
            belly.eat(food);
            Mood mood = assignMood(resident);
            mood.meal(foodGroup(eaten), now);
            if (eaten.is(FINE_MEALS)) { mood.remember(Mood.Kind.FINE_MEAL, 8, now); }
            sweep.nudge();
            unwritten = true;
            write();
        }
    }

    void dined(UUID resident, long now, int amount) {
        assignMood(resident).remember(Mood.Kind.DINED, amount, now);
        sweep.nudge();
        unwritten = true;
        write();
    }

    void drank(UUID resident, long now) {
        assignMood(resident).remember(Mood.Kind.DRANK, 4, now);
        sweep.nudge();
        unwritten = true;
        write();
    }

    static final TagKey<Item> FINE_MEALS = TagKey.create(
        Registries.ITEM, ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "fine_meals"));

    private static String foodGroup(ItemStack stack) {
        for (String group : List.of("meat", "fish", "stew", "grain", "vegetable", "fruit")) {
            var tag = TagKey.create(Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "food_groups/" + group));
            if (stack.is(tag)) { return group; }
        }
        return "other";
    }

    /** How much fatigue a resident can carry: two grades for a vigorous one, three for everybody else. */
    int fatigueLimit(UUID resident, ServerLevel level) {
        return level.getEntity(resident) instanceof ResidentEntity person
            && person.perks().effects().has(Stats.VIGOROUS) ? 2 : 3;
    }

    /**
     * How many grades of fatigue the resident carries. A short schedule leaves the difference from its limit. A
     * resident with no bed here, or whose latest sleep run was not slept, carries at least one grade, never above
     * the limit. Those no schedule covers, and worlds without a day clock, carry none.
     */
    int fatigueDeficit(UUID resident, ServerLevel level) {
        if (!ScheduleGate.cycles(colony, level)) {
            return 0;
        }
        Resident who = colony.residents().stream().filter(entry -> entry.id().equals(resident)).findFirst().orElse(null);
        if (who == null || !ScheduleGate.covers(who)) {
            return 0;
        }
        long dayTime = level.getDayTime();
        ScheduleState state = ResidentSchedules.read(colony, dayTime);
        int limit = fatigueLimit(resident, level);
        int deficit = Math.min(limit, Math.max(0, limit - state.sleepSlots(resident)));
        boolean bed = bedFor(resident).filter(at -> at.in(level)).isPresent();
        if (!bed || !lastSleepSlept(resident, level, state, dayTime)) {
            deficit = Math.min(limit, Math.max(1, deficit));
        }
        return deficit;
    }

    // Whether the latest sleep run has a rested mood earned during it; a newcomer has not yet reached one.
    private boolean lastSleepSlept(UUID resident, ServerLevel level, ScheduleState state, long dayTime) {
        OptionalLong end = state.lastSleepEnd(resident, dayTime);
        if (end.isEmpty()) {
            return true;
        }
        long baseline = sleepSeen.computeIfAbsent(resident, id -> dayTime);
        Mood mood = moods.get(resident);
        if (mood == null || !mood.has(Mood.Kind.RESTED)) {
            return end.getAsLong() <= baseline;
        }
        long sinceStart = dayTime - end.getAsLong() + state.sleepRunTicks(resident);
        long restedAge = level.getGameTime() - mood.since(Mood.Kind.RESTED);
        return restedAge <= sinceStart;
    }

    private double restRate(UUID resident, ServerLevel level) {
        Effects effects = Optional.ofNullable(level.getEntity(resident)).flatMap(Bodies::of)
            .map(Body::effects).orElseGet(() -> effects(resident, level,
                bedFor(resident).filter(at -> at.in(level)).map(at -> at.block(level)).orElse(BlockPos.ZERO)));
        return effects.value(Stats.REST_RATE);
    }

    // A completed sleep grants the rested mood; the room and comfort scale it through REST_RATE.
    boolean slept(UUID resident, ServerLevel level, boolean restorative) {
        if (!bellies.containsKey(resident)) {
            return false;
        }
        if (restorative) {
            String grade = bedroom(level, resident).map(room -> room.grade().name().toLowerCase(java.util.Locale.ROOT))
                .orElse("");
            int amount = (int) Math.round(4 * restRate(resident, level));
            assignMood(resident).remember(Mood.Kind.RESTED, grade, Math.max(0, amount), level.getGameTime());
            unwritten = true;
            write();
        }
        return true;
    }

    Optional<WorldPos> bedFor(UUID resident) {
        return beds.bedFor(resident);
    }

    // Every resident with a bed, and the bed.
    Map<UUID, WorldPos> homes() {
        return beds.claims();
    }

    public List<Grown> goals(ColonyView view) {
        List<Grown> wanted = new ArrayList<>(dining.goals(view));
        Optional<ItemSpec> allowed = LivingContent.food(colony);
        if (allowed.isEmpty()) {
            return List.copyOf(wanted);
        }
        ItemSpec food = allowed.get();
        ServerLevel level = view.level();
        var inventory = colony.inventory().snapshot();
        for (Resident resident : view.residents()) {
            if (!LivingContent.looksAfter(resident)) {
                continue;
            }
            Entity body = level.getEntity(resident.id());
            if (body == null) {
                continue;
            }
            var observed = inventory.residents().get(resident.id());
            if (observed == null || observed.state() != InventorySnapshot.State.OBSERVED) {
                colony.inventory().ensureObservedResident(resident.id());
                continue;
            }
            if (!(body instanceof LivingEntity living)) { continue; }
            int carried = nourishing(observed.pack(), food, living);
            if (carried >= RESTOCK_DAYS * Hunger.FOOD_PER_DAY) {
                continue;
            }
            wanted.add(Grown.of(Delivery.to(idOf(resident.id(), food), LivingContent.ID,
                    WorkSite.on(body), Stances.WHEREVER,
                    food, mealsFor(food, RATION_DAYS * Hunger.FOOD_PER_DAY - carried), count -> sweep.nudge())));
        }
        return List.copyOf(wanted);
    }

    // How much the food in the pack nourishes, of the food the colony eats.
    private int nourishing(List<SlotSnapshot> pack, ItemSpec food, LivingEntity body) {
        int points = 0;
        for (SlotSnapshot slot : pack) {
            ItemStack stack = slot.stackCopy();
            FoodProperties eaten = stack.isEmpty() ? null : stack.getFoodProperties(body);
            if (FoodSafety.usable(Fronts.of(colony).settings(LivingContent.ID), stack, eaten) && Goods.matches(stack, food)) {
                points += eaten.nutrition() * stack.getCount();
            }
        }
        return points;
    }

    // How many pieces of the food nourish this much, taking one piece for the middling of what the colony eats:
    // which of it is fetched is the plan's to say.
    static long mealsFor(ItemSpec food, int points) {
        int whole = 0;
        int kinds = 0;
        for (Item item : Goods.members(food)) {
            FoodProperties eaten = item.getDefaultInstance().getFoodProperties(null);
            if (eaten != null && eaten.nutrition() > 0) {
                whole += eaten.nutrition();
                kinds++;
            }
        }
        double each = kinds == 0 ? 1.0D : (double) whole / kinds;
        return Math.max(1L, (long) Math.ceil(points / each));
    }

    private static UUID idOf(UUID resident, ItemSpec food) {
        String said = LivingContent.ID + "|" + resident + "|" + food.describe() + "|" + RATION_DAYS;
        return UUID.nameUUIDFromBytes(said.getBytes(StandardCharsets.UTF_8));
    }

    public void closed(Closing why) {
        lastWork.clear();
        sleepSeen.clear();
        lastRemark.clear();
        dining.clear();
        conversations.clear();
        rooms.clear();
        beds.close();
        if (why == Closing.RAZED) {
            beds.clear();
            bellies.clear();
            shifts.clear();
            moods.clear();
            nameplates.clear();
            editedSigns.clear();
            leisure.clear();
            pets.clear();
            hunger.forget();
            unwritten = false;
            return;
        }
        write();
    }

    @Override
    public List<Line> lines(Held held, ColonyView view) {
        if (held.delegation().equals(LivingContent.DINING)) {
            return held.zone().map(zone -> dining.lines(zone, view)).orElseGet(List::of);
        }
        return held.delegation().equals(LivingContent.BED) && held.site().in(view.level())
            ? bedLines(held.site().block(view.level()), view) : List.of();
    }

    @Override
    public List<Line> lookLines(UUID resident, ColonyView colony) {
        Hunger his = bellies.get(resident);
        if (his == null) {
            return List.of();
        }
        int limit = fatigueLimit(resident, colony.level());
        int deficit = fatigueDeficit(resident, colony.level());
        return List.of(Line.gauge(LivingContent.FULLNESS, his.foodLevel(), Hunger.MAX_FOOD_LEVEL),
            Line.gauge(LivingContent.FATIGUE, deficit, limit));
    }

    @Override
    public Sentence nameMarks(UUID resident, ColonyView colony) {
        if (!bellies.containsKey(resident)) {
            return Sentence.EMPTY;
        }
        double mood = mood(resident).value;
        return Sentence.of(Sentence.glyph(mood < 40 ? "mood_sad" : mood >= 70 ? "mood_happy" : "mood_neutral"));
    }

    CompoundTag reading(UUID resident, ColonyView view) {
        Mood mood = mood(resident);
        CompoundTag tag = new CompoundTag();
        if (view.level().getEntity(resident) instanceof ResidentEntity person) {
            ListTag traits = new ListTag();
            io.github.izakyl.folkways.vanilla.person.trait.Traits.labels(view.level().registryAccess(), person.traits())
                .forEach(label -> traits.add(Pages.text(view.level().registryAccess(), label)));
            tag.put("traits", traits);
        }
        ListTag relationships = new ListTag();
        relationshipLines(view.level(), resident).forEach(line -> relationships.add(Pages.text(view.level().registryAccess(), line)));
        tag.put("relationships", relationships);
        tag.putInt("mood", (int) mood.value);
        tag.putDouble("speed", Math.round(Mood.speed(mood.value) * 100) / 100.0);
        tag.put("defaultShift", inheritedShift(resident).save());
        tag.put("shift", shifts.getOrDefault(resident, WorkingHours.INHERIT).save());
        tag.putInt("fatigue", fatigueDeficit(resident, view.level()));
        tag.putInt("fatigue_max", fatigueLimit(resident, view.level()));
        tag.putInt("sleep_slots", ScheduleGate.sleepSlots(this.colony, view.level(), resident));
        CompoundTag reasons = new CompoundTag();
        mood.reasons.forEach(reasons::putInt);
        tag.put("reasons", reasons);
        ListTag events = new ListTag();
        for (Mood.Event event : mood.events) {
            CompoundTag entry = new CompoundTag();
            entry.putString("reason", event.reason());
            entry.putInt("amount", event.amount());
            entry.putLong("age", Math.max(0, view.level().getGameTime() - event.at()) / (Mood.DAY / 24) * (Mood.DAY / 24));
            events.add(entry);
        }
        tag.put("events", events);
        Optional.ofNullable(view.level().getEntity(resident)).flatMap(Bodies::of).ifPresent(body -> {
            ListTag details = new ListTag();
            for (Component component : EffectLines.components(body.effects(), mood)) {
                details.add(Pages.text(view.level().registryAccess(), component));
            }
            tag.put("explanation", details);
        });
        bedFor(resident).filter(at -> at.in(view.level())).ifPresent(at -> {
            HousingRooms.Room room = rooms.get(view.level(), at.block(view.level()));
            tag.put("room", Pages.text(view.level().registryAccess(), room.description()));
            tag.put("advice", Pages.text(view.level().registryAccess(), room.advice()));
        });
        return tag;
    }

    private List<Line> bedLines(BlockPos at, ColonyView view) {
        if (!view.blocks(LivingContent.BED).contains(at)) { return List.of(); }
        ServerLevel level = view.level();
        List<Line> lines = new ArrayList<>();
        Optional<UUID> sleeper = beds.sleeperOf(WorldPos.of(level, at));
        lines.add(sleeper.map(level::getEntity).<Line>map(found -> Line.text(
                Component.translatable("folkways.housing.sleeper", found.getDisplayName())))
            .orElseGet(() -> Line.said(sleeper.isPresent() ? CLAIMED_SAID : UNCLAIMED_SAID)));
        return List.copyOf(lines);
    }

    // Over every bed of the colony, a card naming who sleeps there.
    @Override
    public List<Placard> placards(ColonyView view) {
        ServerLevel level = view.level();
        List<Placard> placards = new ArrayList<>();
        for (BlockPos at : view.blocks(LivingContent.BED)) {
            if (!level.isLoaded(at)) {
                continue;
            }
            BlockState state = level.getBlockState(at);
            if (!Housing.isBed(state)) {
                continue;
            }
            List<Line> lines = new ArrayList<>();
            lines.add(Line.said(new Notice(state.getBlock().getDescriptionId(), List.of())));
            lines.addAll(bedLines(at, view));
            UUID id = UUID.nameUUIDFromBytes(("folkways_vanilla:bed/" + level.dimension().location() + "/" + at.asLong())
                .getBytes(StandardCharsets.UTF_8));
            placards.add(new Placard(id,
                new Placard.Outline.Box(at, Housing.pillow(level, at, state).orElse(at)), lines));
        }
        return List.copyOf(placards);
    }

    @Override
    public List<Card.Row> rows(Page page, ColonyView view) {
        if (page != Page.RESIDENTS) {
            return List.of();
        }
        List<Card.Row> rows = new ArrayList<>();
        int mouths = population();
        List<SettlerNeed> active = settlerNeeds(view.level().getServer());
        for (SettlerNeed need : active) {
            Line detail;
            if (!need.complete()) {
                colony.inventory().ensureObserved();
                detail = Line.text(Component.translatable("folkways.settlers.checking_stock"));
            } else {
                detail = need.kind() == LivingNeed.BED || need.kind() == LivingNeed.FOOD
                    ? Line.told(told(need, mouths)) : Line.text(need.asRefusal(mouths).component());
            }
            rows.add(Card.Row.of(new ItemStack(BuiltInRegistries.ITEM.get(need.kind().icon())),
                Line.text(Component.translatable(need.kind().nameKey())), List.of(detail)));
        }
        return List.copyOf(rows);
    }

    // "✗ bread₁₂ / 15": what is there of the need, a slash, and what it wants, marked short when it falls short.
    private static Sentence told(SettlerNeed need, int mouths) {
        ResourceLocation item = need.counts().flatMap(Doings::item).orElse(need.kind().icon());
        List<Sentence.Token> tokens = new ArrayList<>();
        if (!need.met(mouths)) {
            tokens.add(Sentence.glyph("lacks"));
        }
        tokens.add(Sentence.ware(item, (int) need.have()));
        tokens.add(Sentence.glyph("slash"));
        tokens.add(Sentence.word(Notice.count((long) need.want(mouths))));
        return new Sentence(tokens);
    }

    private int population() {
        return (int) colony.residents().stream().filter(resident -> resident.kind().equals(PersonBody.ID)).count();
    }

    List<SettlerNeed> settlerNeeds(MinecraftServer server) {
        return settlerNeeds(server, population());
    }

    List<SettlerNeed> settlerNeeds(MinecraftServer server, int tierPopulation) {
        ImmigrationTier tier = ImmigrationTier.at(server.registryAccess(), tierPopulation);
        List<SettlerNeed> needs = new ArrayList<>();
        List<WorldPos> free = arrivalBeds(server);
        needs.add(new SettlerNeed(LivingNeed.BED, free.size(), 1));
        needs.add(LivingContent.food(colony)
            .map(food -> SettlerNeed.counting(LivingNeed.FOOD, food,
                    FolkwaysVanillaConfig.foodPerResident(), SettlerNeed.Per.RESIDENT)
                .filled(Fronts.of(colony).stocked(server, food), colony.inventory().snapshot().coverage().complete()))
            .orElseGet(() -> new SettlerNeed(LivingNeed.FOOD, 0,
                FolkwaysVanillaConfig.foodPerResident(), SettlerNeed.Per.RESIDENT, Optional.empty())));
        List<Resident> residents = colony.residents().stream()
            .filter(resident -> resident.kind().equals(PersonBody.ID)).toList();
        tier.averageBedroomGrade().ifPresent(wanted -> {
            double average = residents.stream().mapToDouble(resident -> beds.bedFor(resident.id())
                .flatMap(bed -> bed.level(server).map(level -> Math.max(0, rooms.get(level, bed.block(level)).grade().tier)))
                .orElse(0)).average().orElse(wanted);
            needs.add(new SettlerNeed(LivingNeed.AVERAGE_BEDROOM_GRADE, average, wanted));
        });
        tier.averageMood().ifPresent(wanted -> {
            double average = residents.stream().mapToDouble(resident -> mood(resident.id()).value)
                .average().orElse(wanted);
            needs.add(new SettlerNeed(LivingNeed.AVERAGE_MOOD, average, wanted));
        });
        tier.averageBedSafety().ifPresent(wanted -> {
            double average = residents.stream().mapToDouble(resident -> beds.bedFor(resident.id())
                .flatMap(bed -> bed.level(server).map(level -> Fields.value(level, Fields.SAFETY, bed.block(level))))
                .orElse(0.0)).average().orElse(wanted);
            needs.add(new SettlerNeed(LivingNeed.AVERAGE_BED_SAFETY, average, wanted));
        });
        tier.averageBedroomComfort().ifPresent(wanted -> {
            double average = residents.isEmpty() ? wanted : colony.views(server).stream()
                .flatMap(view -> rooms.surveyed(view.level()).stream()
                    .filter(room -> room.room().grade().tier > 0 && room.uses().contains("sleep")
                        && room.beds().stream().anyMatch(view.blocks(LivingContent.BED)::contains))
                    .map(room -> room.cells().stream().mapToDouble(at -> Fields.value(view.level(), Fields.COMFORT, at))
                        .average().orElse(0))).mapToDouble(Double::doubleValue).average().orElse(-4);
            needs.add(new SettlerNeed(LivingNeed.AVERAGE_BEDROOM_COMFORT, average, wanted));
        });
        return List.copyOf(needs);
    }

    List<WorldPos> arrivalBeds(MinecraftServer server) {
        List<WorldPos> free = new ArrayList<>();
        for (ColonyView view : colony.views(server)) {
            free.addAll(beds.freeMemberBeds(view));
        }
        return List.copyOf(free);
    }

    void arrivalBed(UUID resident, WorldPos bed) {
        unwritten |= beds.claim(resident, bed);
        write();
    }

    private void write() {
        if (!unwritten) {
            return;
        }
        unwritten = false;
        colony.keep(LivingContent.ID, save());
    }

    CompoundTag save() {
        return Writer.of(beds.save())
            .blob("pets", pets.save())
            .children("nameplates", nameplates.entrySet(), entry -> Writer.of()
                .blob("sign", entry.getKey().save())
                .children("lines", entry.getValue().lines(), line -> Writer.of().string("text", line).tag())
                .children("beds", entry.getValue().beds(), WorldPos::save).tag())
            .children("edited_signs", editedSigns, WorldPos::save)
            .children("hunger", bellies.entrySet(),
                entry -> stamped(entry.getKey(), entry.getValue().save()))
            .children("shifts", shifts.entrySet(),
                entry -> Writer.of().uuid("resident", entry.getKey()).blob("shift", entry.getValue().save()).tag())
            .children("moods", moods.entrySet(), entry -> stamped(entry.getKey(), entry.getValue().save()))
            .tag();
    }

    private static CompoundTag stamped(UUID resident, CompoundTag saved) {
        return Writer.of(saved).uuid("resident", resident).tag();
    }

    private void load(Reader reader) {
        if (reader.keys().isEmpty()) {
            return;
        }
        beds.load(reader);
        pets.load(reader.child("pets").orElseThrow());
        for (Reader saved : reader.requiredChildren("nameplates")) {
            List<String> lines = saved.requiredChildren("lines").stream().map(line -> line.string("text").orElseThrow()).toList();
            Set<WorldPos> members = new LinkedHashSet<>();
            for (Reader bed : saved.requiredChildren("beds")) { WorldPos.load(bed).ifPresent(members::add); }
            if (lines.size() == 8) {
                saved.child("sign").flatMap(WorldPos::load)
                    .ifPresent(at -> nameplates.put(at, new Nameplate(lines, Set.copyOf(members))));
            }
        }
        for (Reader saved : reader.requiredChildren("edited_signs")) { WorldPos.load(saved).ifPresent(editedSigns::add); }
        for (Reader saved : reader.requiredChildren("moods")) {
            saved.uuid("resident").ifPresent(id -> { Mood mood = new Mood(); mood.load(saved); moods.put(id, mood); });
        }
        for (Reader belly : reader.requiredChildren("hunger")) {
            belly.uuid("resident").ifPresent(resident -> {
                Hunger his = new Hunger();
                his.load(belly);
                bellies.put(resident, his);
            });
        }
        for (Reader saved : reader.requiredChildren("shifts")) {
            shifts.put(saved.uuid("resident").orElseThrow(), WorkingHours.read(saved.blob("shift").orElseThrow()));
        }

    }
}

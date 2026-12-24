package io.github.izakyl.folkways.core.front.engine.operation;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.facility.api.Trial;
import io.github.izakyl.folkways.core.front.api.ui.Proposal;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * What a player has changed on the book's pages about groups, settings and access and not saved yet. The pages read
 * {@link #view} and so show it already. The changes themselves are kept, not their outcome: when somebody else changes
 * the colony they are made again on top of that, and saving gives the colony whatever can still be made. It lasts
 * until it is saved or discarded, or the player leaves.
 */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.GAME)
public final class SettingsDraft {
    /** How many changes a draft holds. Turning a wheel over one cell counts once. */
    public static final int MOST = 2048;
    // What residents are called or wear changes without the colony hearing of it.
    private static final int STALE = 20;
    private static final CompoundTag NOTHING = new CompoundTag();
    private static final Map<UUID, Map<UUID, SettingsDraft>> HELD = new HashMap<>();
    private static long versions;

    private final Colony colony;
    private final MinecraftServer server;
    private final List<Change> changes = new ArrayList<>();
    private final Map<UUID, Map<String, Proposal>> proposals = new LinkedHashMap<>();
    private Trial trial;
    private List<Long> seen;
    private List<Change> failed = List.of();
    private CompoundTag status = NOTHING;
    private int toldAt;
    private long version;

    private SettingsDraft(Colony colony, MinecraftServer server) {
        this.colony = colony;
        this.server = server;
        trial = new Trial(colony);
        seen = revisions();
    }

    /** The player's draft for a colony, begun if there is none. */
    public static SettingsDraft of(ServerPlayer player, Colony colony) {
        Map<UUID, SettingsDraft> held = HELD.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>());
        SettingsDraft draft = held.get(colony.id());
        if (draft == null || draft.colony != colony) {
            draft = new SettingsDraft(colony, player.server);
            held.put(colony.id(), draft);
        }
        return draft;
    }

    private static Optional<SettingsDraft> held(Player player, Colony colony) {
        return !(player instanceof ServerPlayer) ? Optional.empty()
            : Optional.ofNullable(HELD.getOrDefault(player.getUUID(), Map.of()).get(colony.id()))
                .filter(draft -> draft.colony == colony);
    }

    /** The colony as the player's pages show it: with the changes in their draft, or as it is without any. */
    public static Colony view(Player player, Colony colony) {
        return held(player, colony).<Colony>map(SettingsDraft::trial).orElse(colony);
    }

    /** The value a resident is to have for something of its own, while it waits to be saved. */
    public static Optional<CompoundTag> proposed(Player player, Colony colony, UUID resident, String key) {
        return held(player, colony).map(draft -> draft.proposals.getOrDefault(resident, Map.of()).get(key))
            .map(Proposal::value);
    }

    /** Whom or what a level is, in words. */
    public static Component who(Colony colony, MinecraftServer server, UUID scope, boolean facilities) {
        return SettingsDiff.who(colony, server, scope, facilities);
    }

    /** What about a level is changed, in words. */
    public static Component field(String key) {
        return SettingsDiff.field(key);
    }

    /** The colony with the draft's changes made to it. */
    public Trial trial() {
        if (!seen.equals(revisions())) {
            replay();
        }
        return trial;
    }

    private List<Long> revisions() {
        return List.of(colony.keptRevision(ResidentGroups.ID), colony.keptRevision(FacilityGroups.ID),
            colony.keptRevision(ResidentSettings.ID), colony.keptRevision(Operators.ID));
    }

    private void replay() {
        seen = revisions();
        trial = new Trial(colony);
        failed = changes.stream().filter(change -> !change.run().test(trial)).toList();
        rename();
        touched();
    }

    private void touched() {
        version = ++versions;
        status = NOTHING;
    }

    /** Makes these on top of the draft; one that cannot be made leaves out those after it and says so. */
    public boolean add(List<Change> added) {
        if (added.isEmpty() || changes.size() + added.size() > MOST) {
            return false;
        }
        Trial on = trial();
        for (Change change : added) {
            if (!change.run().test(on)) {
                touched();
                return false;
            }
            if (!changes.isEmpty() && change.slot().isPresent() && changes.getLast().slot().equals(change.slot())) {
                changes.removeLast();
            }
            changes.add(change);
        }
        settle();
        return true;
    }

    public void propose(UUID resident, Proposal proposal) {
        proposals.computeIfAbsent(resident, ignored -> new LinkedHashMap<>()).put(proposal.key(), proposal);
        rename();
        settle();
    }

    private void rename() {
        proposals.forEach((resident, each) -> Optional.ofNullable(each.get(Proposal.NAME))
            .ifPresent(name -> trial.call(resident, name.words().apply(name.value()))));
    }

    // Once everything is back as it was there is nothing left to save.
    private void settle() {
        touched();
        if (failed.isEmpty() && lines().isEmpty()) {
            discard();
        }
    }

    public void discard() {
        changes.clear();
        proposals.clear();
        failed = List.of();
        seen = revisions();
        trial = new Trial(colony);
        touched();
    }

    private List<SettingsDiff.Line> lines() {
        return SettingsDiff.of(trial, server, proposals);
    }

    /** What saving now would do: a line for each thing it changes, whom that reaches, and what can no longer be made. */
    public CompoundTag review() {
        replay();
        CompoundTag tag = new CompoundTag();
        tag.put("lines", written(lines().stream().map(SettingsDiff.Line::said).toList()));
        tag.put("effects", written(TrialEffects.lines(colony, server, trial)));
        tag.put("skipped", written(skipped()));
        return tag;
    }

    /** Gives the colony the changes that can still be made, and tells those that could not. */
    public CompoundTag save() {
        replay();
        List<Component> skipped = new ArrayList<>(skipped());
        trial.commit();
        trial.personal().forEach((resident, rules) -> Residents.of(colony, server, resident).map(WorkLevel::of)
            .ifPresent(level -> rules.forEach((vocation, rule) -> Vocations.of(vocation)
                .ifPresent(known -> level.set(known, rule)))));
        proposals.forEach((resident, each) -> Residents.of(colony, server, resident)
            .ifPresent(body -> each.values().forEach(proposal -> proposal.apply().accept(body, proposal.value()))));
        discard();
        CompoundTag tag = new CompoundTag();
        tag.put("skipped", written(skipped));
        return tag;
    }

    private List<Component> skipped() {
        List<Component> skipped = new ArrayList<>(failed.stream().map(Change::said).distinct().toList());
        proposals.forEach((resident, each) -> {
            Optional<Body> body = Residents.of(colony, server, resident);
            if (body.isEmpty()) {
                each.values().forEach(proposal -> skipped.add(trial.called(resident)
                    .orElseGet(() -> Component.literal(resident.toString().substring(0, 8))).copy()
                    .append(" · ").append(proposal.field())));
            }
        });
        return skipped;
    }

    private ListTag written(List<Component> lines) {
        ListTag list = new ListTag();
        lines.forEach(line -> list.add(StringTag.valueOf(Component.Serializer.toJson(line, server.registryAccess()))));
        return list;
    }

    /** What the book tells of the draft while it is open: how much there is to save, and where on the pages it is. */
    public static CompoundTag status(Player player, Optional<Colony> colony) {
        return colony.flatMap(known -> held(player, known)).map(SettingsDraft::status).orElse(NOTHING);
    }

    private CompoundTag status() {
        trial();
        int now = server.getTickCount();
        if (status == NOTHING || now - toldAt >= STALE) {
            toldAt = now;
            CompoundTag told = new CompoundTag();
            List<SettingsDiff.Line> lines = lines();
            told.putUUID("colony", colony.id());
            told.putInt("count", lines.size() + skipped().size());
            told.putLong("version", version);
            ListTag marks = new ListTag();
            for (SettingsDiff.Line line : lines) {
                for (UUID scope : line.scopes()) {
                    line.keys().forEach(key -> marks.add(StringTag.valueOf(mark(scope, key))));
                }
            }
            told.put("marks", marks);
            status = told;
        }
        return status;
    }

    /** How a page asks whether one thing about a level is changed but not saved. */
    public static String mark(UUID scope, String key) {
        return scope + " " + key;
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        HELD.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        HELD.clear();
    }
}

package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.card.client.GroupList;
import io.github.izakyl.folkways.core.card.client.NameEditor;
import io.github.izakyl.folkways.core.card.net.GroupReply;
import io.github.izakyl.folkways.core.card.net.GroupScope;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Access;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.Inherited;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/**
 * One access list, from either side and at any level: which facilities a resident, a group of them or the colony may
 * use, and whom a facility or a group of them takes. Both sides must agree, so whatever the other side
 * turns away is marked here with what turns it away.
 */
public final class AccessPanel {
    private static final String KEY = "folkways.operators.";
    private static final ResourceLocation LEVER = PlatformIds.vanilla("lever");
    private static final ResourceLocation LOOSE = PlatformIds.vanilla("chest");
    private static final ResourceLocation FACE = PlatformIds.vanilla("player_head");

    private record Entry(UUID id, Component title, Optional<AccessTree.Kind> kind, ResourceLocation icon,
                         Optional<UUID> group, Optional<BlockPos> at, Optional<String> refusedBy) implements AccessTree.Entry {
    }

    private final GroupScope side;
    private final BiConsumer<CompoundTag, Consumer<GroupReply>> sender;
    private final Consumer<UUID> jump;
    private final UIElement summary;
    private final UIElement finding;
    private final AccessTree<Entry> tree;
    private final TextField search;
    private final Map<String, Integer> titles = new HashMap<>();
    private CompoundTag drawn = new CompoundTag();
    private HolderLookup.Provider registries;
    private String query = "";
    private UUID colony;
    private UUID scope;
    private List<Entry> entries = List.of();
    private GroupList groups = GroupList.NONE;
    private AccessTree.State state;

    /**
     * {@code side} is whose list it is, {@code token} begins the ids of its elements and {@code member} that of each
     * entry's button; {@code jump} opens the level a list is taken from, and {@code sender} makes a change.
     */
    AccessPanel(GroupScope side, String token, String member, Consumer<UUID> jump,
            BiConsumer<CompoundTag, Consumer<GroupReply>> sender) {
        this.side = side;
        this.sender = sender;
        this.jump = jump;
        boolean residents = side == GroupScope.FACILITY;
        tree = new AccessTree<>(token, member, KEY + (residents ? "residents." : ""),
            Component.translatable("folkways.level.colony"),
            residents ? "folkways.ui.residents.unmatched" : "folkways.book.facilities.unmatched",
            residents ? FACE : LOOSE, new AccessTree.Owner<>() {
                @Override
                public void mode(String mode) {
                    CompoundTag action = action("access");
                    action.putString("mode", mode);
                    send(action);
                }

                @Override
                public void list(UUID entry, boolean whole, boolean on) {
                    CompoundTag action = action("list_entry");
                    action.putUUID("entry", entry);
                    action.putBoolean("whole", whole);
                    action.putBoolean("on", on);
                    send(action);
                }

                @Override
                public void source(UUID level) {
                    jump.accept(level);
                }

                @Override
                public void dress(Entry entry, UIElement line, List<Component> tip) {
                    AccessPanel.this.dress(entry, line, tip);
                }
            });
        TextField search = new TextField();
        search.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        search.textFieldStyle(style -> style.placeholder(
            Rows.placeholder(Component.translatable("folkways.picker.search"))));
        search.setTextResponder(text -> {
            query = text.trim();
            show();
        });
        Tokens.name(search, token + "search");
        this.search = search;
        summary = tree.summary();
        finding = Rows.page().addChildren(Rows.strip().addChildren(search), tree.unmatched());
    }

    /** The box that puts the list in force and what it lets in. */
    UIElement summary() {
        return summary;
    }

    /** Leaves out the heading, where what the panel is shown in has it already. */
    void untitled() {
        tree.untitled();
    }

    /** The search over the list. */
    UIElement finding() {
        return finding;
    }

    /** Whether the player is typing in the search, which must then stay where it is. */
    boolean typing() {
        return search.isFocused();
    }

    /** Whether only what is listed is let in, once the server has told. */
    Optional<Boolean> limited() {
        return Optional.ofNullable(state).map(AccessTree.State::limited);
    }

    UIElement list() {
        return tree.list();
    }

    private CompoundTag action(String op) {
        CompoundTag action = NameEditor.action(op);
        action.putUUID("scope", scope);
        return action;
    }

    private void send(CompoundTag action) {
        sender.accept(action, reply -> {
            // The page may have turned to another level since.
            if (reply.ok() && reply.detail().hasUUID("scope") && reply.detail().getUUID("scope").equals(scope)) {
                show(reply.detail(), registries);
            }
        });
    }

    // ---------------------------------------------------------------- the server side

    /** What holds at a level, everything that can be on its list, and what the other side turns away. */
    public static CompoundTag tag(MinecraftServer server, Colony colony, UUID scope, boolean facilitySide) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("colony", colony.id());
        tag.putUUID("scope", scope);
        Operators operators = Operators.read(colony);
        GroupTree own = facilitySide ? FacilityGroups.read(colony) : ResidentGroups.read(colony);
        GroupTree listed = facilitySide ? ResidentGroups.read(colony) : FacilityGroups.read(colony);
        Inherited<Access> held = operators.access(scope, facilitySide);
        tag.put("title", Pages.text(server.registryAccess(), scope.equals(GroupTree.COLONY)
            ? Component.translatable("folkways.level.colony")
            : own.groups().containsKey(scope) ? Component.literal(own.path(scope))
            : Operations.find(colony, scope).map(facility -> facility.shownTitle(colony)).orElse(Component.empty())));
        tag.putBoolean("own", operators.own(scope, facilitySide).isPresent());
        tag.putBoolean("limited", held.value().limited());
        UUID next = own.above(scope);
        // Nothing stands over the topmost facilities. Where no group sets anything, the nearest is the one to follow.
        if (!scope.equals(GroupTree.COLONY) && !(facilitySide && next.equals(GroupTree.COLONY))) {
            UUID from = operators.access(next, facilitySide).from();
            UUID above = facilitySide && from.equals(GroupTree.COLONY) ? next : from;
            tag.putUUID("above", above);
            tag.putString("above_name", own.path(above));
        }
        tag.put("listed", ids(held.value().members()));
        tag.put("listed_groups", ids(held.value().groups()));
        tag.put("groups", GroupReply.groups(colony, facilitySide ? GroupScope.RESIDENT : GroupScope.FACILITY));
        boolean member = !scope.equals(GroupTree.COLONY) && !own.groups().containsKey(scope);
        ListTag entries = facilitySide ? residents(server, colony) : facilities(server.registryAccess(), colony);
        for (Tag each : entries) {
            CompoundTag entry = (CompoundTag) each;
            UUID id = entry.getUUID("id");
            listed.groupOf(id).ifPresent(group -> entry.putUUID("group", group.id()));
            if (member && !(facilitySide ? operators.permits(id, scope) : operators.admits(id, scope))) {
                UUID from = operators.access(id, !facilitySide).from();
                entry.putString("refused", from.equals(id) ? "own" : from.equals(GroupTree.COLONY) ? "colony"
                    : listed.path(from));
            }
        }
        tag.put("entries", entries);
        return tag;
    }

    private static ListTag ids(Set<UUID> ids) {
        ListTag list = new ListTag();
        ids.stream().sorted().forEach(value -> list.add(NbtUtils.createUUID(value)));
        return list;
    }

    private static ListTag residents(MinecraftServer server, Colony colony) {
        ListTag residents = new ListTag();
        for (var resident : colony.residents()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", resident.id());
            entry.put("name", Pages.text(server.registryAccess(), Residents.name(colony, server, resident.id())));
            residents.add(entry);
        }
        return residents;
    }

    private static ListTag facilities(HolderLookup.Provider registries, Colony colony) {
        ListTag facilities = new ListTag();
        for (Operating facility : Operations.shown(colony)) {
            if (!facility.operatorAssignment()) {
                continue;
            }
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", facility.id());
            entry.put("name", Pages.text(registries, facility.shownTitle(colony)));
            entry.putString("kind", facility.kind().toString());
            entry.put("kind_name", Pages.text(registries, BookFacilities.kindName(facility)));
            facility.icon().ifPresent(icon -> entry.putString("kind_icon", icon.toString()));
            facility.shownIcon(colony).ifPresent(icon -> entry.putString("icon", icon.toString()));
            try {
                entry.putLong("at", facility.facility().site().cell().asLong());
            } catch (RuntimeException unplaced) {
                // A facility with no place of its own is told by its title alone.
            }
            facilities.add(entry);
        }
        return facilities;
    }

    // ---------------------------------------------------------------- drawing

    /** Draws what the server told, when it differs from what stands. */
    void show(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.equals(drawn) || !tag.hasUUID("colony")) {
            return;
        }
        drawn = tag;
        this.registries = registries;
        colony = tag.getUUID("colony");
        scope = tag.getUUID("scope");
        boolean residents = side == GroupScope.FACILITY;
        groups = GroupList.parse(residents ? GroupScope.RESIDENT : GroupScope.FACILITY,
            tag.getList("groups", Tag.TAG_COMPOUND));
        state = new AccessTree.State(tag.getBoolean("own"), tag.getBoolean("limited"),
            tag.hasUUID("above") ? Optional.of(tag.getUUID("above")) : Optional.empty(), tag.getString("above_name"),
            read(tag, "listed"), read(tag, "listed_groups"));
        List<Entry> read = new ArrayList<>();
        titles.clear();
        for (Tag each : tag.getList("entries", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            Component title = Pages.readText(registries, entry.get("name"));
            titles.merge(title.getString(), 1, Integer::sum);
            read.add(new Entry(entry.getUUID("id"), title,
                kind(entry, registries),
                residents ? FACE : icon(entry, "icon"),
                entry.hasUUID("group") ? Optional.of(entry.getUUID("group")) : Optional.empty(),
                entry.contains("at") ? Optional.of(BlockPos.of(entry.getLong("at"))) : Optional.empty(),
                entry.contains("refused") ? Optional.of(entry.getString("refused")) : Optional.empty()));
        }
        entries = read;
        show();
    }

    private static Optional<AccessTree.Kind> kind(CompoundTag entry, HolderLookup.Provider registries) {
        return !entry.contains("kind") ? Optional.empty() : Optional.of(new AccessTree.Kind(
            PlatformIds.parse(entry.getString("kind")), Pages.readText(registries, entry.get("kind_name")),
            icon(entry, "kind_icon")));
    }

    private static ResourceLocation icon(CompoundTag entry, String key) {
        ResourceLocation icon = entry.contains(key) ? ResourceLocation.tryParse(entry.getString(key)) : null;
        return icon == null ? LEVER : icon;
    }

    private static Set<UUID> read(CompoundTag tag, String key) {
        Set<UUID> ids = new HashSet<>();
        tag.getList(key, Tag.TAG_INT_ARRAY).forEach(task -> ids.add(NbtUtils.loadUUID(task)));
        return ids;
    }

    private void show() {
        if (state == null) {
            return;
        }
        Predicate<FacilityQuery.Entry> wanted = FacilityQuery.parse(query);
        tree.show(state, entries, groups, new AccessTree.Search<>(!query.isEmpty(),
            entry -> wanted.test(new FacilityQuery.Entry(entry.title().getString(), entry.kind().map(kind -> kind.name().getString()).orElse(""),
                FacilityQuery.around(groups, entry.group()), "")),
            group -> wanted.test(new FacilityQuery.Entry("", "",
                FacilityQuery.around(groups, Optional.of(group.id())), ""))));
    }

    private void dress(Entry entry, UIElement line, List<Component> tip) {
        entry.at().ifPresent(at -> {
            tip.add(Component.translatable("folkways.book.facilities.at", at.getX(), at.getY(), at.getZ())
                .withStyle(ChatFormatting.GRAY));
            // Two facilities of one title, two furnaces, are told apart by where they stand.
            // Not where the other side denies: that line is about who does.
            if (titles.getOrDefault(entry.title().getString(), 0) > 1 && entry.refusedBy().isEmpty()) {
                Label place = Rows.value(Component.literal(at.getX() + ", " + at.getY() + ", " + at.getZ()));
                place.textStyle(style -> style.textColor(Rows.QUIET));
                place.layout(layout -> layout.flexShrink(0));
                line.addChildren(place);
            }
        });
    }
}

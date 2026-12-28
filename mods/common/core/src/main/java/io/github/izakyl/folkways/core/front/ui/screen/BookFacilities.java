package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.client.CardLines;
import io.github.izakyl.folkways.core.card.client.GroupList;
import io.github.izakyl.folkways.core.card.net.GroupReply;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.FacilityGroups;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyScopes;
import io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities;
import io.github.izakyl.folkways.core.front.engine.colony.PanelFacilities;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The colony's facilities as the book lists them: each one's name, icon and kind, the status line that says most
 * (what stands in its way, else its first), and where it is. The server reads them at most once a second per open
 * book; the client draws each as a row that opens the facility's card, or shows its place.
 */
final class BookFacilities {
    static final String SNAPSHOT = "facilities.list";
    static final int MOST = 512;
    private static final int PERIOD = 20;
    private static final int TITLE_SHARE = 40;
    private static final int TITLE_SHUT = 60;
    static final int TROUBLE = Inks.BAD;
    static final ResourceLocation DEFINED = PlatformIds.of("folkways_core", "defined");
    private static final ResourceLocation DISTRICT = PlatformIds.vanilla("grass_block");
    private static final ResourceLocation FACILITY = PlatformIds.vanilla("lever");

    /**
     * One facility; {@code grouped} when it can be put in a group, {@code in} the one it is in;
     * {@code shut} when its access list lets nobody in. A district has no card.
     */
    record Entry(UUID id, Component title, ResourceLocation icon, ResourceLocation kind, Component kindName,
                 Optional<Line> line, boolean trouble, Optional<BlockPos> at, ResourceLocation kindIcon, boolean grouped,
                 Optional<UUID> in, boolean district, boolean shut) {
    }

    /** What a page last heard: the facilities it lists, how many more there were, and the colony they belong to. */
    record Listing(UUID colony, List<Entry> entries, int more, GroupList groups) {
        static final Listing NONE = new Listing(new UUID(0, 0), List.of(), 0, GroupList.NONE);
    }

    /** The server side of one page's listing, read again once its period has passed. */
    static final class Reader {
        private long readAt = -PERIOD;
        private Tag read = new CompoundTag();
        private FacilityGroups grouped;
        private Operators listed;
        private final boolean drafted;

        /** {@code drafted} reads what the player's draft would make of the colony. */
        Reader(boolean drafted) {
            this.drafted = drafted;
        }

        Tag tag(Player player) {
            Optional<Colony> colony = Pages.colonyOf(player);
            Optional<ServerLevel> level = Pages.levelOf(player);
            if (colony.isEmpty() || level.isEmpty()) {
                return new CompoundTag();
            }
            MinecraftServer server = level.get().getServer();
            long now = server.getTickCount();
            // Names and groups a player just changed show without waiting for the period.
            Colony view = drafted ? SettingsDraft.view(player, colony.get()) : colony.get();
            FacilityGroups groups = FacilityGroups.read(view);
            Operators operators = Operators.read(view);
            if (now - readAt >= PERIOD || now < readAt || groups != grouped || operators != listed) {
                readAt = now;
                grouped = groups;
                listed = operators;
                read = BookFacilities.tag(player.level().registryAccess(), view.id(), read(server, view),
                    GroupReply.groups(view));
            }
            return read;
        }
    }

    private BookFacilities() {
    }

    /** Every facility the colony lists, troubled ones first; a module's book sections and its settings are not. */
    static List<Entry> read(MinecraftServer server, Colony colony) {
        List<Entry> entries = new ArrayList<>();
        for (Operating operating : Operations.shown(colony)) {
            if (operating instanceof ColonyScopes.Scope || operating instanceof PanelFacilities.Section) {
                continue;
            }
            entries.add(entry(server, colony, operating));
        }
        for (var district : Districts.all(colony)) {
            ResourceLocation kind = district.kind();
            Component title = Component.translatableWithFallback(
                "folkways.district.kind." + kind.getNamespace() + "." + kind.getPath(), kind.getPath());
            Line line = Line.text(Component.translatable("folkways.district.tool.status.lots",
                district.plan().lots().size()));
            entries.add(new Entry(district.id(), title, DISTRICT, kind, title,
                Optional.of(line), false, district.cells().stream().sorted().findFirst().map(SurfaceCell::block),
                DISTRICT, false, Optional.empty(), true, false));
        }
        entries.sort(Comparator.comparing((Entry entry) -> !entry.trouble())
            .thenComparing(entry -> entry.kind().toString()));
        return entries;
    }

    private static Entry entry(MinecraftServer server, Colony colony, Operating operating) {
        ResourceLocation kind = operating.kind();
        Component kindName = kindName(operating);
        List<Line> lines = List.of();
        boolean invalid = false;
        Optional<BlockPos> at = Optional.empty();
        try {
            at = Optional.of(operating.facility().site().cell());
            ServerLevel level = operating.loaded(server).orElse(null);
            if (level != null) {
                invalid = operating.facility().invalidReason(level).isPresent();
                Map<String, Value> taken = new LinkedHashMap<>();
                operating.facility().readings(level)
                    .forEach((name, reading) -> reading.read(level).ifPresent(value -> taken.put(name, value)));
                lines = operating.facility().lines(level, taken);
            }
        } catch (RuntimeException unreadable) {
            lines = List.of();
        }
        List<Line> told = lines;
        Optional<Line> blocked = told.stream().filter(Line.Blocked.class::isInstance).findFirst();
        Optional<Line> line = blocked.or(() -> told.stream().findFirst());
        return new Entry(operating.id(), operating.shownTitle(colony), operating.shownIcon(colony).orElse(FACILITY), kind,
            kindName,
            line, invalid || blocked.isPresent(), at, operating.icon().orElse(FACILITY),
            operating.operatorAssignment(),
            FacilityGroups.read(colony).groupOf(operating.id()).map(FacilityGroups.Group::id), false,
            operating.operatorAssignment() && Operators.read(colony).access(operating.id(), true).value().shut());
    }

    static Component kindName(Operating operating) {
        ResourceLocation kind = operating.kind();
        return operating instanceof HeldFacilities.Held held ? held.kindName() : Component.translatableWithFallback(
            "folkways.book.facilities.kind." + kind.getNamespace() + "." + kind.getPath(), kind.toString());
    }

    static Tag tag(RegistryAccess access, UUID colony, List<Entry> entries, ListTag groups) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("colony", colony);
        tag.put("groups", groups);
        ListTag list = new ListTag();
        for (Entry entry : entries.subList(0, Math.min(MOST, entries.size()))) {
            CompoundTag row = new CompoundTag();
            row.putUUID("id", entry.id());
            row.put("title", Pages.text(access, entry.title()));
            row.putString("icon", entry.icon().toString());
            row.putString("kind", entry.kind().toString());
            row.put("kindName", Pages.text(access, entry.kindName()));
            row.putBoolean("trouble", entry.trouble());
            row.putString("kindIcon", entry.kindIcon().toString());
            row.putBoolean("grouped", entry.grouped());
            row.putBoolean("district", entry.district());
            row.putBoolean("shut", entry.shut());
            entry.in().ifPresent(group -> row.putUUID("in", group));
            entry.at().ifPresent(at -> row.putLong("at", at.asLong()));
            entry.line().ifPresent(line -> {
                var buffer = NativeFields.buffer(access);
                try {
                    Line.encodeAll(buffer, List.of(line), 1);
                    byte[] bytes = new byte[buffer.readableBytes()];
                    buffer.readBytes(bytes);
                    row.putByteArray("line", bytes);
                } finally {
                    buffer.release();
                }
            });
            list.add(row);
        }
        tag.put("entries", list);
        tag.putInt("more", Math.max(0, entries.size() - MOST));
        return tag;
    }

    static Listing parse(RegistryAccess access, Tag tag) {
        if (!(tag instanceof CompoundTag data) || !data.hasUUID("colony")) {
            return Listing.NONE;
        }
        List<Entry> entries = new ArrayList<>();
        for (Tag each : data.getList("entries", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) each;
            Optional<Line> line = Optional.empty();
            if (row.contains("line")) {
                var buffer = NativeFields.buffer(access, Unpooled.wrappedBuffer(row.getByteArray("line")));
                try {
                    line = Line.decodeAll(buffer, 1).stream().findFirst();
                } catch (RuntimeException malformed) {
                    line = Optional.empty();
                } finally {
                    buffer.release();
                }
            }
            ResourceLocation icon = ResourceLocation.tryParse(row.getString("icon"));
            ResourceLocation kind = ResourceLocation.tryParse(row.getString("kind"));
            ResourceLocation kindIcon = ResourceLocation.tryParse(row.getString("kindIcon"));
            entries.add(new Entry(row.getUUID("id"), Pages.readText(access, row.get("title")),
                icon == null ? FACILITY : icon, kind == null ? DEFINED : kind,
                Pages.readText(access, row.get("kindName")), line, row.getBoolean("trouble"),
                row.contains("at") ? Optional.of(BlockPos.of(row.getLong("at"))) : Optional.empty(),
                kindIcon == null ? FACILITY : kindIcon, row.getBoolean("grouped"), row.hasUUID("in") ? Optional.of(row.getUUID("in")) : Optional.empty(),
                row.getBoolean("district"), row.getBoolean("shut")));
        }
        return new Listing(data.getUUID("colony"), List.copyOf(entries), data.getInt("more"),
            GroupList.parse(data.getList("groups", Tag.TAG_COMPOUND)));
    }

    /**
     * One facility on a page. A press opens its card beside the book; the map at its end puts the book away for the
     * view from above, looking at the place with the card docked beside it.
     */
    static UIElement row(UUID colony, Entry entry, boolean unsaved) {
        UIElement mark = new UIElement()
            .layout(layout -> layout.width(2).heightPercent(100).flexShrink(0))
            .style(style -> style.background(new ColorRectTexture(entry.trouble() ? TROUBLE : 0)));
        Label title = Rows.value(entry.title());
        title.setOverflowVisible(false);
        title.layout(layout -> layout.width(Minecraft.getInstance().font.width(entry.title()) + 1).flexShrink(1)
            .minWidth(0));
        title.textStyle(style -> style.textWrap(TextWrap.HOVER_ROLL).adaptiveWidth(false));
        UIElement named = new UIElement().addChildren(title);
        named.layout(layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
            .widthPercent(entry.shut() ? TITLE_SHUT : TITLE_SHARE).heightPercent(100).flexShrink(0).minWidth(0)
            .gapAll(Rows.GAP));
        if (entry.shut()) {
            named.addChildren(shut("folkways.book.facility.shut." + entry.id(), false));
        }
        if (unsaved) {
            named.addChildren(BookDraft.mark());
        }
        UIElement status = new UIElement()
            .layout(layout -> layout.flexDirection(FlexDirection.ROW).flexGrow(1).flexShrink(1).minWidth(0)
                .heightPercent(100).alignItems(AlignItems.CENTER));
        status.setOverflowVisible(false);
        entry.line().ifPresent(line -> status.addChildren(status(line)));
        Button press = new Button().noText();
        press.layout(layout -> layout.flexDirection(FlexDirection.ROW).flexGrow(1).flexShrink(1).minWidth(0)
            .heightPercent(100).alignItems(AlignItems.CENTER).gapAll(Rows.GAP).paddingAll(1).paddingRight(Rows.GAP));
        press.addClass("folkways_nav");
        press.setOverflowVisible(false);
        press.addChildren(mark, Rows.icon(SettingsPage.iconOf(entry.icon())), named, status);
        List<Component> tip = new ArrayList<>();
        tip.add(entry.title());
        tip.add(entry.kindName().copy().withStyle(ChatFormatting.GRAY));
        entry.line().map(CardLines::words).filter(words -> !words.getString().isEmpty())
            .ifPresent(words -> tip.add(words.copy().withStyle(entry.trouble() ? ChatFormatting.RED
                : ChatFormatting.GRAY)));
        if (!entry.district()) {
            tip.add(Component.translatable("folkways.book.facilities.open").withStyle(ChatFormatting.GRAY));
            press.setOnClick(event -> BookCards.open(colony, entry.id()));
        }
        press.style(style -> style.tooltips(tip.toArray(Component[]::new)));
        Tokens.name(press, "folkways.book.facility." + entry.id());
        UIElement row = new UIElement()
            .layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100).height(Rows.ROW_HEIGHT)
                .flexShrink(0).alignItems(AlignItems.CENTER).gapAll(2));
        row.setOverflowVisible(false);
        row.addChildren(press);
        entry.at().ifPresent(at -> {
            Button ping = Rows.act();
            ping.addChildren(Rows.actIcon(new ItemStack(Items.FILLED_MAP)));
            ping.style(style -> style.tooltips(Component.translatable("folkways.card.on_map"),
                Component.translatable("folkways.book.facilities.at", at.getX(), at.getY(), at.getZ())
                    .withStyle(ChatFormatting.GRAY)));
            ping.setOnClick(event -> BookDraft.leaving(ping, () -> {
                if (entry.district()) {
                    BookCards.onMapOnly(at);
                } else {
                    BookCards.onMap(colony, entry.id(), at);
                }
            }));
            Tokens.name(ping, "folkways.book.facility.show." + entry.id());
            row.addChildren(ping);
        });
        return row;
    }

    /** Stands after the name of what lets nobody in. */
    static Label shut(String token, boolean group) {
        Label warning = Rows.value(Component.translatable("folkways.operators.residents.shut" + (group ? ".group" : "")));
        warning.layout(layout -> layout.flexShrink(0));
        warning.textStyle(style -> style.textColor(TROUBLE));
        warning.style(style -> style.tooltips(Component.translatable("folkways.operators.residents.nobody")));
        Tokens.name(warning, token);
        return warning;
    }

    // The line in a row's height: words on one line, rolling when long; pictures as they are.
    private static UIElement status(Line line) {
        Component words = CardLines.words(line);
        if (!words.getString().isEmpty()) {
            Label label = Rows.name(words);
            int ink = line instanceof Line.Blocked ? CardLines.WARN : Rows.QUIET;
            label.textStyle(style -> style.textColor(ink));
            return label;
        }
        List<UIElement> drawn = CardLines.of(line, Rows.QUIET);
        return drawn.isEmpty() ? new UIElement() : drawn.get(0);
    }
}

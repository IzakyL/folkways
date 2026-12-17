package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.library.FileNames;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.front.api.ui.TwoStep;
import io.github.izakyl.folkways.core.build.draft.Templates;
import com.lowdragmc.lowdraglib2.utils.data.BlockInfo;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import java.util.Set;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.front.api.ui.Draw;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.library.Shelves;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

// The blueprints there are to set down: the server's shelf and the player's own folder, each filed in its folders,
// beside how big the one the pointer is on stands. Which there are and how one is held are the client's to know, so
// on the server this page is an empty shelf, with no synced value to disagree on.
public final class BlueprintsPage implements Draw {

    static final String TOKEN = "folkways.blueprints";

    private static final float SIDE_WIDTH = 92f;
    // A blueprint of more blocks than this is shown by its first ones only, so a hover never stalls the screen.
    private static final int MOST_PREVIEWED = 32_768;
    private static final String AIR = "minecraft:air";

    // file is the structure as it was read, when it was.
    public record Entry(ResourceLocation id, Component name, boolean own, boolean local, @Nullable CompoundTag file) {

        String key() {
            return (local ? "local:" : own ? "own:" : "shared:") + id;
        }

        // Kept under the server's or the player's own, then the folders after blueprint/; a pack's blueprints
        // stand in a folder of their namespace.
        String filed() {
            String path = FileNames.decodePath(id.getPath().substring(Templates.BLUEPRINT.length()));
            boolean ours = id.getNamespace().equals("folkways_vanilla") || id.getNamespace().equals(Shelves.NAMESPACE);
            return group() + ":" + (ours ? "" : id.getNamespace() + "/") + path;
        }

        String group() {
            return local ? "own" : own ? "blueprints_own" : "blueprints_shared";
        }
    }

    /** What the page offers for airships, once the client has installed the editor. */
    public interface Ships {
        void design(List<Entry> entries);

        void fresh();

        void built();

        // How to open a ship blueprint in the editor; empty when the entry is not one.
        Optional<Runnable> edit(Entry entry);
    }

    private static Ships ships;
    private static Supplier<List<Entry>> shelf = List::of;
    private static Consumer<Entry> taking = entry -> { };

    public static void install(Supplier<List<Entry>> shelved, Consumer<Entry> takes) {
        shelf = shelved;
        taking = takes;
    }

    public static void installShips(Ships offered) {
        ships = offered;
    }

    @Override
    public UIElement build(Player viewer) {
        if (!viewer.level().isClientSide()) {
            return Rows.page();
        }
        Map<String, Entry> byKey = new LinkedHashMap<>();
        Side side = new Side();
        UIElement actions = new UIElement();
        actions.layout(layout -> layout.flexDirection(FlexDirection.COLUMN).flexShrink(0).gapAll(3));
        Entry[] selected = {null};
        Runnable[] updating = {() -> { }};
        Picker picker = new Picker(TOKEN, false, (word, key) -> {
            selected[0] = byKey.get(key);
            side.show(selected[0]);
            showActions(actions, selected[0], updating[0]);
        }).openRoots().emptySaying(Component.translatable(TOKEN + ".empty"));
        Runnable refresh = () -> {
            List<Entry> entries = shelf.get();
            if (entries.equals(List.copyOf(byKey.values())) && selected[0] != null) {
                return;
            }
            String previous = selected[0] == null ? "" : selected[0].key();
            byKey.clear();
            entries.forEach(entry -> byKey.put(entry.key(), entry));
            selected[0] = byKey.getOrDefault(previous, entries.isEmpty() ? null : entries.getFirst());
            picker.fill(leaves(entries));
            picker.mark(selected[0] == null ? Set.of() : Set.of(selected[0].key()));
            side.show(selected[0]);
            showActions(actions, selected[0], updating[0]);
        };
        updating[0] = refresh;
        refresh.run();
        Map<?, ?>[] offered = {Templates.offeredFiles()};
        UIElement body = Rows.page();
        body.addEventListener(UIEvents.TICK, event -> {
            if (offered[0] != Templates.offeredFiles()) {
                offered[0] = Templates.offeredFiles();
                refresh.run();
            }
        });
        body.layout(layout -> layout.flexDirection(FlexDirection.ROW).flexGrow(1).minHeight(0).gapAll(Rows.GAP));
        var preview = Rows.box();
        preview.layout(layout -> layout.width(SIDE_WIDTH + 10).flexShrink(0).minHeight(0));
        preview.addScrollViewChild(side.element);
        UIElement list = Rows.page();
        list.layout(layout -> layout.width(0).flexGrow(1).flexShrink(1).minWidth(0).minHeight(0));
        if (ships != null) {
            Button design = new Button().setText(Component.translatable("folkways.design.title"));
            Tokens.name(design, "folkways.design.open");
            design.setOnClick(event -> ships.design(shelf.get()));
            list.addChildren(design);
            Button fresh = new Button().setText(Component.translatable(TOKEN + ".new_ship"));
            Tokens.name(fresh, TOKEN + ".new_ship");
            fresh.setOnClick(event -> ships.fresh());
            Button built = new Button().setText(Component.translatable(TOKEN + ".edit_built"));
            Tokens.name(built, TOKEN + ".edit_built");
            built.setOnClick(event -> ships.built());
            list.addChildren(Rows.strip().addChildren(fresh, built));
        }
        list.addChildren(picker.list(), actions);
        return body.addChildren(list, preview);
    }

    private static void showActions(UIElement actions, @Nullable Entry entry, Runnable refresh) {
        actions.clearAllChildren();
        if (entry == null) {
            return;
        }
        Button pick = new Button().setText(Component.translatable(TOKEN + ".pick_up"));
        Tokens.name(pick, TOKEN + ".pick_up");
        pick.setOnClick(event -> taking.accept(entry));
        Optional<Runnable> editing = ships == null ? Optional.empty() : ships.edit(entry);
        Button[] edit = editing.map(open -> {
            String label = entry.own() && !entry.local() ? TOKEN + ".edit_ship" : "folkways.design.fork";
            Button press = new Button().setText(Component.translatable(label));
            Tokens.name(press, TOKEN + ".edit_ship");
            press.setOnClick(event -> open.run());
            return new Button[] {press};
        }).orElse(new Button[0]);
        if (!entry.own()) {
            actions.addChildren(Rows.actions(edit).addChildren(pick));
            return;
        }
        TextField name = new TextField();
        name.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0));
        name.textFieldStyle(style -> style.placeholder(Rows.placeholder(entry.name())));
        name.setTextRegexValidator(".{0,128}");
        Tokens.name(name, TOKEN + ".rename.name");
        Button rename = new Button().setText(Component.translatable(TOKEN + ".rename"));
        Tokens.name(rename, TOKEN + ".rename");
        rename.setOnClick(event -> {
            HeldBlueprints.edit(entry, BlueprintShelf.Action.RENAME, name.getValue());
            refresh.run();
        });
        Button delete = TwoStep.of(Component.translatable(TOKEN + ".delete"), () -> {
            HeldBlueprints.edit(entry, BlueprintShelf.Action.DELETE, "");
            refresh.run();
        });
        Tokens.name(delete, TOKEN + ".delete");
        boolean shared = entry.file() != null && BlueprintShelf.shared(entry.file()).isPresent();
        Button share = new Button().setText(Component.translatable(TOKEN + (shared ? ".unshare" : ".share")));
        Tokens.name(share, TOKEN + (shared ? ".unshare" : ".share"));
        share.setOnClick(event -> HeldBlueprints.edit(entry,
            shared ? BlueprintShelf.Action.UNSHARE : BlueprintShelf.Action.SHARE, ""));
        actions.addChildren(Rows.row().addChildren(name, rename), Rows.actions(edit).addChildren(pick, share, delete));
    }

    private static List<Picker.Leaf> leaves(List<Entry> entries) {
        return entries.stream().map(entry -> new Picker.Leaf(entry.key(), entry.filed(),
            entry.name(), TOKEN + ".entry." + Tokens.of(entry.id()) + (entry.local() ? ".local" : ""), Optional.empty(),
            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER),
            entry.id().getNamespace(), List.of())).toList();
    }

    static Dialog open(UIElement host, List<Entry> entries, Consumer<Entry> takes) {
        Map<String, Entry> byKey = new LinkedHashMap<>();
        entries.forEach(entry -> byKey.put(entry.key(), entry));
        Side side = new Side();
        Picker picker = new Picker(TOKEN, false).openRoots().immediate(true).size(300, 230)
            .emptySaying(Component.translatable(TOKEN + ".empty"))
            .side(side.element).hovered(key -> side.show(byKey.get(key)));
        picker.fill(leaves(entries));
        if (!entries.isEmpty()) {
            side.show(entries.getFirst());
        }
        return picker.open(host, Component.translatable(TOKEN + ".choose"), Set.of(), picked -> {
            if (!picked.isEmpty()) {
                takes.accept(byKey.get(picked.getFirst()));
            }
        });
    }

    // The blueprint the pointer is on: its name, how big it stands and how many blocks it takes, and whose it is.
    private static final class Side {
        private Entry shown;
        private final UIElement element = new UIElement();
        private final Label named = Rows.text(Component.empty());
        private final Label size = Rows.note(Component.empty());
        private final Label blocks = Rows.note(Component.empty());
        private final Label whose = Rows.note(Component.empty());
        private final Label materials = Rows.note(Component.empty());
        private final Label missing = Rows.text(Component.empty());

        // The blueprint itself, built in a world of its own and turned to be seen from a corner above.
        private final UIElement box = new UIElement();
        private final Scene model = new Scene();
        private final TrackedDummyWorld world = new TrackedDummyWorld();

        private Side() {
            element.layout(layout -> layout.flexDirection(FlexDirection.COLUMN)
                .width(SIDE_WIDTH).flexShrink(0).gapAll(3));
            box.layout(layout -> layout.widthPercent(100).height(SIDE_WIDTH).flexShrink(0)).addClass("preview_bg");
            box.setOverflowVisible(false);
            model.layout(layout -> layout.widthPercent(100).heightPercent(100));
            model.createScene(world);
            model.useOrtho(false).setDraggable(true).setScalable(true).setIntractable(false)
                .setRenderFacing(false).setRenderSelect(false).setShowHoverBlockTips(false);
            box.addChildren(model);
            Tokens.name(box, TOKEN + ".preview");
            Tokens.name(named, TOKEN + ".previewed");
            Tokens.name(size, TOKEN + ".size");
            Tokens.name(blocks, TOKEN + ".blocks");
            element.addChildren(box, named, size, blocks, whose, materials, missing);
        }

        // Builds the shown blueprint in the preview's own world; one too big to build here leaves it empty.
        private void build(@Nullable CompoundTag file) {
            world.clear();
            var level = net.minecraft.client.Minecraft.getInstance().level;
            Map<BlockPos, BlockInfo> laid = new LinkedHashMap<>();
            if (file != null && level != null) {
                var lookup = level.registryAccess().lookupOrThrow(Registries.BLOCK);
                ListTag palette = file.getList("palette", Tag.TAG_COMPOUND);
                List<Optional<BlockState>> states = new ArrayList<>();
                for (int at = 0; at < palette.size(); at++) {
                    states.add(BlueprintBlock.read(lookup, palette.getCompound(at)));
                }
                ListTag cells = file.getList("blocks", Tag.TAG_COMPOUND);
                for (int at = 0; at < cells.size() && laid.size() < MOST_PREVIEWED; at++) {
                    CompoundTag cell = cells.getCompound(at);
                    int index = cell.getInt("state");
                    ListTag pos = cell.getList("pos", Tag.TAG_INT);
                    if (index < 0 || index >= states.size() || pos.size() != 3) {
                        continue;
                    }
                    states.get(index).filter(state -> !state.isAir()).ifPresent(state -> laid.put(
                        new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2)), BlockInfo.fromBlockState(state)));
                }
            }
            world.addBlocks(laid);
            model.setRenderedCore(laid.keySet());
            int[] sides = Optional.ofNullable(file).flatMap(Side::sizeOf).orElse(new int[] {1, 1, 1});
            model.setCenter(new Vector3f(sides[0] / 2f, sides[1] / 2f, sides[2] / 2f));
            // Seen from a corner above, from far enough off that the whole of it fits the box.
            model.setZoom(Math.max(sides[0], Math.max(sides[1], sides[2])) * 1.25f + 0.5f);
            model.setCameraYawAndPitch(135, 30);
        }

        private void show(@Nullable Entry entry) {
            if (entry == null) {
                shown = null;
                element.setDisplay(false);
                return;
            }
            element.setDisplay(true);
            if (entry.equals(shown)) {
                return;
            }
            shown = entry;
            build(entry.file());
            named.setText(entry.name());
            Optional<CompoundTag> file = Optional.ofNullable(entry.file());
            Optional<int[]> stands = file.flatMap(Side::sizeOf);
            size.setText(stands.<Component>map(sides -> Component.translatable(TOKEN + ".size",
                sides[0], sides[1], sides[2])).orElse(Component.empty()));
            blocks.setText(file.<Component>map(tag -> Component.translatable(TOKEN + ".blocks", blocksOf(tag)))
                .orElse(Component.empty()));
            whose.setText(Component.translatable("folkways.picker.root." + entry.group()));
            materials.setText(describe(entry));
            missing.setText(file.map(MissingBlocks::palette).map(MissingBlocks::warning).orElse(Component.empty()));
        }

        private static Component describe(Entry entry) {
            var level = net.minecraft.client.Minecraft.getInstance().level;
            if (level == null || entry.file() == null) {
                return Component.empty();
            }
            try {
                var text = Component.empty();
                for (Component line : BlueprintMaterials.describe(entry.file(), level.registryAccess())) {
                    if (!text.getSiblings().isEmpty()) {
                        text.append("\n");
                    }
                    text.append(line);
                }
                return text;
            } catch (io.github.izakyl.folkways.core.work.api.StructureCompat.Failure failed) {
                return failed.component();
            } catch (RuntimeException failed) {
                return Component.translatable("folkways.refusal.build.micro_data_invalid");
            }
        }

        private static Optional<int[]> sizeOf(CompoundTag file) {
            ListTag size = file.getList("size", Tag.TAG_INT);
            return size.size() == 3
                ? Optional.of(new int[] {size.getInt(0), size.getInt(1), size.getInt(2)})
                : Optional.empty();
        }

        // The blocks it sets, not the air it clears.
        private static int blocksOf(CompoundTag file) {
            ListTag palette = file.getList("palette", Tag.TAG_COMPOUND);
            ListTag cells = file.getList("blocks", Tag.TAG_COMPOUND);
            int set = 0;
            for (int at = 0; at < cells.size(); at++) {
                int state = cells.getCompound(at).getInt("state");
                if (state < 0 || state >= palette.size() || !palette.getCompound(state).getString("Name").equals(AIR)) {
                    set++;
                }
            }
            return set;
        }
    }
}

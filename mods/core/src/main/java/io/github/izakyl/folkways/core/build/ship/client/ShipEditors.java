package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.BlueprintsPage;
import io.github.izakyl.folkways.core.build.ShipEditorPackets;
import io.github.izakyl.folkways.core.build.ship.AssemblyDrawing;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.ui.LonePanel;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.PacketDistributor;

/** Where the editor is opened from: a new airship, a ship blueprint on the shelf, or a ship the colony built. */
@OnlyIn(Dist.CLIENT)
public final class ShipEditors {

    private static final String TOKEN = ShipLook.TOKEN;
    private static final String CHOOSER = "folkways_ship_chooser";

    private ShipEditors() {
    }

    public static void install() {
        BlueprintsPage.installShips(new BlueprintsPage.Ships() {
            @Override
            public void design(List<BlueprintsPage.Entry> entries) {
                BuildingEditor.open(entries);
            }

            @Override
            public void fresh() {
                ShipEditor.open(new ShipAssembly(List.of(), List.of()),
                    new ShipEditor.Fresh(Component.translatable(TOKEN + ".default_name").getString()));
            }

            @Override
            public void built() {
                var player = Minecraft.getInstance().player;
                Optional<java.util.UUID> colony = player == null ? Optional.empty() : Books.heldColony(player);
                if (colony.isEmpty()) {
                    if (player != null) {
                        player.displayClientMessage(Component.translatable(TOKEN + ".no_book"), true);
                    }
                    return;
                }
                PacketDistributor.sendToServer(new ShipEditorPackets.Ask(colony.get()));
            }

            @Override
            public Optional<Runnable> edit(BlueprintsPage.Entry entry) {
                if (entry.file() == null || !entry.file().contains(AssemblyDrawing.TAG, Tag.TAG_COMPOUND)) {
                    return Optional.empty();
                }
                ShipAssembly assembly;
                try {
                    assembly = AssemblyDrawing.load(Reader.of(entry.file().getCompound(AssemblyDrawing.TAG)))
                        .assembly();
                } catch (RuntimeException unreadable) {
                    return Optional.empty();
                }
                String name = entry.name().getString();
                return Optional.of(() -> ShipEditor.open(assembly, entry.own() && !entry.local()
                    ? new ShipEditor.Shelved(name) : new ShipEditor.Fresh(name)));
            }
        });
        ShipEditorPackets.install(ShipEditors::choose);
    }

    // The colony's built ships, to pick the one to change.
    private static void choose(List<ShipEditorPackets.Ship> ships) {
        var player = Minecraft.getInstance().player;
        if (ships.isEmpty()) {
            if (player != null) {
                player.displayClientMessage(Component.translatable(TOKEN + ".no_ships"), true);
            }
            return;
        }
        LonePanel.open(CHOOSER, Component.translatable(TOKEN + ".choose"), 220f, 200f, pane -> {
            UIElement list = Rows.page();
            list.layout(layout -> layout.gapAll(1));
            for (ShipEditorPackets.Ship ship : ships) {
                ShipAssembly assembly = ShipAssembly.load(ship.assembly());
                Button row = new Button().noText();
                Tokens.name(row, TOKEN + ".ship." + ship.id());
                row.addClass("folkways_nav");
                row.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100)
                    .height(Rows.ROW_HEIGHT).flexShrink(0).alignItems(AlignItems.CENTER).gapAll(Rows.GAP)
                    .paddingAll(1));
                row.addChildren(Rows.icon(ShipLook.icon(assembly.rooms().isEmpty()
                        ? net.minecraft.resources.ResourceLocation.withDefaultNamespace("paper")
                        : assembly.rooms().getFirst().pattern())),
                    Rows.name(Component.literal(ship.name())),
                    Rows.value(Component.translatable(TOKEN + ".rooms_count", assembly.rooms().size())));
                row.setOnClick(event -> {
                    pane.close();
                    ShipEditor.open(assembly, new ShipEditor.Built(ship.id(), ship.name()));
                });
                list.addChildren(row);
            }
            ScrollerView box = Rows.fills(Rows.box());
            box.addScrollViewChild(list);
            UIElement page = Rows.page();
            page.layout(layout -> layout.flexGrow(1).minHeight(0));
            return page.addChildren(Rows.note(Component.translatable(TOKEN + ".choose.explain")), box);
        });
    }
}

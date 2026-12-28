package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import io.github.izakyl.folkways.core.FolkwaysClientConfig;
import io.github.izakyl.folkways.core.front.api.ui.Tick;
import io.github.izakyl.folkways.core.item.api.OptionQuery.Syntax;
import io.github.izakyl.folkways.core.front.api.ui.Draw;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.engine.colony.LaborDebug;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class SettingsPage implements Draw {

    private SettingsPage() {
    }

    public static SettingsPage of() {
        return new SettingsPage();
    }

    @Override
    public UIElement build(Player player) {
        UIElement table = Rows.table();
        Button resetLayout = new Button()
            .setText(Component.translatable("folkways.settings.reset_layout"))
            .setOnClick(event -> Desk.resetLayout());
        Tokens.name(resetLayout, "folkways.settings.reset_layout");
        table.addChildren(Rows.row().addChildren(
            Rows.icon(ItemStack.EMPTY),
            Rows.name(Component.translatable("folkways.settings.layout")),
            resetLayout));

        // These preferences belong to the player's client.
        Toggle invertWheel = Tick.bare();
        invertWheel.setOn(FolkwaysClientConfig.invertWheel(), false);
        invertWheel.setOnToggleChanged(FolkwaysClientConfig::invertWheel);
        Tokens.name(invertWheel, "folkways.settings.invert_wheel");
        table.addChildren(Rows.row().addChildren(
            Rows.icon(ItemStack.EMPTY),
            Rows.name(Component.translatable("folkways.settings.invert_wheel")),
            invertWheel));

        Toggle forgetDrawingSettings = Tick.bare();
        forgetDrawingSettings.setOn(!FolkwaysClientConfig.rememberDrawingSettings(), false);
        forgetDrawingSettings.setOnToggleChanged(on -> FolkwaysClientConfig.rememberDrawingSettings(!on));
        Tokens.name(forgetDrawingSettings, "folkways.settings.forget_drawing_settings");
        table.addChildren(Rows.row().addChildren(
            Rows.icon(ItemStack.EMPTY),
            Rows.name(Component.translatable("folkways.settings.forget_drawing_settings")),
            forgetDrawingSettings));

        Toggle overlaysWithoutBook = Tick.bare();
        overlaysWithoutBook.setOn(FolkwaysClientConfig.overlaysWithoutBook(), false);
        overlaysWithoutBook.setOnToggleChanged(FolkwaysClientConfig::overlaysWithoutBook);
        Tokens.name(overlaysWithoutBook, "folkways.settings.overlays_without_book");
        Component overlaysTip = Component.translatable("folkways.settings.overlays_without_book.tooltip");
        overlaysWithoutBook.style(style -> style.tooltips(overlaysTip));
        UIElement overlaysName = Rows.name(Component.translatable("folkways.settings.overlays_without_book"));
        overlaysName.style(style -> style.tooltips(overlaysTip));
        table.addChildren(Rows.row().addChildren(Rows.icon(ItemStack.EMPTY), overlaysName, overlaysWithoutBook));

        Toggle edgeScrollCamera = Tick.bare();
        edgeScrollCamera.setOn(FolkwaysClientConfig.edgeScrollCamera(), false);
        edgeScrollCamera.setOnToggleChanged(FolkwaysClientConfig::edgeScrollCamera);
        Tokens.name(edgeScrollCamera, "folkways.settings.edge_scroll_camera");
        Component edgeTip = Component.translatable("folkways.settings.edge_scroll_camera.tooltip");
        edgeScrollCamera.style(style -> style.tooltips(edgeTip));
        UIElement edgeName = Rows.name(Component.translatable("folkways.settings.edge_scroll_camera"));
        edgeName.style(style -> style.tooltips(edgeTip));
        table.addChildren(Rows.row().addChildren(Rows.icon(ItemStack.EMPTY), edgeName, edgeScrollCamera));

        String syntaxKey = "folkways.settings.item_search_syntax";
        Button syntax = new Button();
        syntax.setText(Component.literal(FolkwaysClientConfig.itemSearchSyntax().name()));
        List<Picker.Row> viewers = Stream.of(Syntax.values())
            .map(viewer -> new Picker.Row(viewer.name(), Component.literal(viewer.name()), ItemStack.EMPTY))
            .toList();
        syntax.setOnClick(event -> Picker.open(syntax, syntaxKey, viewers,
            FolkwaysClientConfig.itemSearchSyntax().name(), selected -> {
                FolkwaysClientConfig.itemSearchSyntax(Syntax.valueOf(selected));
                syntax.setText(Component.literal(selected));
            }));
        Tokens.name(syntax, syntaxKey);
        table.addChildren(Rows.row().addChildren(
            Rows.icon(ItemStack.EMPTY), Rows.name(Component.translatable(syntaxKey)), syntax));

        Razing razing = new Razing();
        UIElement advanced = Rows.table();
        Toggle debugLogs = Tick.bare();
        PanelClient.watch("settings.debug", tag -> {
            if (tag instanceof CompoundTag state) {
                debugLogs.setOn(state.getBoolean("enabled"), false);
            }
        });
        debugLogs.setOnToggleChanged(on -> {
            CompoundTag request = new CompoundTag();
            request.putBoolean("enabled", on);
            PanelClient.send("settings.debug", request);
        });
        Tokens.name(debugLogs, "folkways.settings.debug_logs");
        debugLogs.style(style -> style.tooltips(Component.translatable("folkways.settings.debug_logs.tip")));
        advanced.addChildren(Rows.row().addChildren(
            Rows.icon(ItemStack.EMPTY), Rows.name(Component.translatable("folkways.settings.debug_logs")), debugLogs));
        advanced.addChildren(Rows.row().addChildren(
            Rows.icon(ItemStack.EMPTY),
            Rows.name(Component.translatable("folkways.settings.colony")),
            razing.asker(player)));

        // The colony's settings first, scope by scope, then this player's own, then what is rarely wanted.
        ScrollerView scroller = Rows.fills(Rows.box());
        scroller.addScrollViewChild(Rows.page().addChildren(integrationNotices(player),
            new ScopeCards().build(player),
            Rows.heading(Component.translatable("folkways.book.settings.client")), table,
            Rows.heading(Component.translatable("folkways.book.settings.advanced")), advanced));

        UIElement page = Rows.page().addChildren(scroller, razing.confirmation(player, scroller));
        page.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
        return page;
    }

    @Override
    public void connect(PanelSession session) {
        ServerPlayer player = session.player();
        ScopeCards.connect(session);
        new Razing().connect(session);
        session.watch("settings.debug", () -> {
            CompoundTag state = new CompoundTag();
            state.putBoolean("enabled", LaborDebug.enabled(player));
            return state;
        });
        session.action("settings.debug", request -> LaborDebug.set(player, request.getBoolean("enabled")));

        // The set of installed integrations stays fixed while the book is open.
        ListTag messages = new ListTag();
        for (var status : OptionalIntegrations.disabled()) {
            Component message = switch (status.reason()) {
                case MANUAL -> Component.translatable("folkways.settings.integration.manual", status.name());
                case INCOMPATIBLE -> Component.translatable("folkways.settings.integration.incompatible",
                    status.name(), status.installedVersion(), status.verifiedRange());
            };
            messages.add(Pages.text(player.level().registryAccess(), message));
        }
        session.watch("settings.integrations", () -> messages);
    }

    private static UIElement integrationNotices(Player player) {
        UIElement notices = Rows.table();
        notices.setDisplay(false);
        PanelClient.watch("settings.integrations", tag -> {
            notices.clearAllChildren();
            if (tag instanceof ListTag messages) {
                for (Tag message : messages) {
                    Label label = Rows.name(Pages.readText(player.level().registryAccess(), message));
                    label.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
                    UIElement row = Rows.row().addChildren(Rows.icon(new ItemStack(Items.PAPER)), label);
                    row.layout(layout -> layout.heightAuto().minHeight(Rows.ROW_HEIGHT));
                    notices.addChildren(row);
                }
            }
            notices.setDisplay(!notices.getChildren().isEmpty());
        });
        return notices;
    }

    static ItemStack iconOf(ResourceLocation id) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id).orElse(Items.BARRIER));
    }
}

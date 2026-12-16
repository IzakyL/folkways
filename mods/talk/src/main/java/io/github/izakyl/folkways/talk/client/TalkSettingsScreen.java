package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.jpi.mc.JpiMini;
import io.github.izakyl.jpi.profile.Profile;
import io.github.izakyl.jpi.profile.ProviderPresets;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

final class TalkSettingsScreen extends Screen {

    private static final int SHADE = 0xB0000000;

    private final ModContainer container;
    private final Screen parent;
    private List<Profile> profiles;
    private String chosen = "";
    private Component status = Component.empty();

    TalkSettingsScreen(ModContainer container, Screen parent) {
        super(Component.translatable("folkways.talk.settings.title"));
        this.container = container;
        this.parent = parent;
    }

    /** A short label for a shared profile, used by both talk screens. */
    static Component label(Profile profile) {
        if (!profile.name().isBlank()) {
            return Component.literal(profile.name());
        }
        return Component.literal(ProviderPresets.get(profile.provider()).displayName())
            .append(profile.model().isBlank() ? "" : " · " + profile.model());
    }

    @Override
    protected void init() {
        int left = width / 2 - 150;
        addRenderableWidget(Button.builder(Component.translatable("folkways.talk.settings.configure"),
            button -> minecraft.setScreen(new ConfigurationScreen(container, this)))
            .bounds(left, height / 2 - 35, 300, 20).build());
        if (profiles == null) {
            load();
        } else {
            List<String> ids = new ArrayList<>();
            ids.add("");
            profiles.forEach(profile -> ids.add(profile.id()));
            addRenderableWidget(CycleButton.<String>builder(id -> id.isEmpty()
                    ? Component.translatable("folkways.talk.settings.profile_none")
                    : profiles.stream().filter(profile -> profile.id().equals(id)).findFirst()
                        .map(TalkSettingsScreen::label).orElse(Component.literal(id)))
                .withValues(ids).withInitialValue(ids.contains(chosen) ? chosen : "")
                .create(left, height / 2 - 10, 300, 20, Component.translatable("folkways.talk.settings.profile"),
                    (button, id) -> select(id)));
        }
        addRenderableWidget(Button.builder(Component.translatable("folkways.talk.settings.manage"),
            button -> minecraft.setScreen(new TalkProfilesScreen(this, () -> profiles = null)))
            .bounds(left, height / 2 + 15, 300, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
            .bounds(left, height / 2 + 40, 300, 20).build());
    }

    private void load() {
        CompletableFuture.supplyAsync(() -> {
            try {
                var store = JpiMini.profiles();
                return new Loaded(store.list(), store.selectedId(TalkModels.CONSUMER));
            } catch (IOException failure) {
                throw new IllegalStateException(failure);
            }
        }).whenComplete((loaded, failure) -> minecraft.execute(() -> {
            if (failure != null) {
                status = Component.translatable("folkways.talk.profiles.error");
                return;
            }
            profiles = loaded.profiles();
            chosen = loaded.chosen().orElse("");
            if (minecraft.screen == this) {
                rebuildWidgets();
            }
        }));
    }

    private record Loaded(List<Profile> profiles, Optional<String> chosen) {
    }

    private void select(String id) {
        chosen = id;
        CompletableFuture.runAsync(() -> {
            try {
                JpiMini.profiles().select(TalkModels.CONSUMER, id.isEmpty() ? null : id);
            } catch (IOException failure) {
                throw new IllegalStateException(failure);
            }
        }).whenComplete((ignored, failure) -> minecraft.execute(() -> status = failure == null
            ? Component.empty() : Component.translatable("folkways.talk.profiles.error")));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        shade(graphics, width, height);
    }

    /**
     * Darkens the blurred world behind a talk screen, as the desk's glass does, so its light words hold over snow
     * under a noon sky too.
     */
    static void shade(GuiGraphics graphics, int width, int height) {
        graphics.fill(0, 0, width, height, SHADE);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 80, 0xFFFFFF);
        // The AI notice describes visibility; concurrency and the daily cap are in Configure.
        graphics.drawWordWrap(font, Component.translatable("folkways.talk.settings.notice"),
            width / 2 - 150, height / 2 - 65, 300, 0xFFFFFF);
        graphics.drawCenteredString(font, status, width / 2, height / 2 + 66, 0xFFFFFF);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}

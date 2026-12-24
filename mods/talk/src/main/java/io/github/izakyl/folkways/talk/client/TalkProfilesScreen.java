package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.jpi.ai.ProviderRegistry;
import io.github.izakyl.jpi.mc.JpiMini;
import io.github.izakyl.jpi.profile.Profile;
import io.github.izakyl.jpi.profile.ProfileStore;
import io.github.izakyl.jpi.profile.ProviderPreset;
import io.github.izakyl.jpi.profile.ProviderPresets;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

// Edits jpi-mini's shared profiles, so resident talk can be set up without the assistant installed.
final class TalkProfilesScreen extends Screen {

    private static final int TOP = 40;
    private static final int ROW = 19;
    private static final int CONTROL_HEIGHT = 18;

    private final Screen parent;
    private final Runnable changed;
    private List<Profile> profiles;
    private String editing;
    private boolean keyStored;
    private boolean image;
    private String api;
    private String adding = Profile.DEEPSEEK;
    private EditBox name;
    private EditBox url;
    private EditBox model;
    private EditBox key;
    private Component status = Component.empty();

    TalkProfilesScreen(Screen parent, Runnable changed) {
        super(Component.translatable("folkways.talk.profiles.title"));
        this.parent = parent;
        this.changed = changed;
    }

    @Override
    protected void init() {
        int left = width / 2 - 150;
        int top = TOP;
        name = null;
        if (profiles == null) {
            load(editing);
        } else if (profiles.isEmpty()) {
            editing = null;
        } else {
            addRenderableWidget(CycleButton.<String>builder(id -> TalkSettingsScreen.label(profile(id)))
                .withValues(profiles.stream().map(Profile::id).toList()).withInitialValue(editing)
                .create(left, top, 300, CONTROL_HEIGHT, Component.translatable("folkways.talk.profiles.editing"),
                    (button, id) -> load(id)));
        }
        addRenderableWidget(CycleButton.<String>builder(
                type -> Component.literal(ProviderPresets.get(type).displayName()))
            .withValues(ProviderPresets.all().stream().map(ProviderPreset::id).toList()).withInitialValue(adding)
            .create(left, top + ROW, 220, CONTROL_HEIGHT, Component.translatable("folkways.talk.profiles.provider"),
                (button, type) -> adding = type));
        addRenderableWidget(Button.builder(Component.translatable("folkways.talk.profiles.add"), button -> add(adding))
            .bounds(left + 225, top + ROW, 75, CONTROL_HEIGHT).build());
        Profile current = editing == null ? null : profile(editing);
        if (current != null) {
            List<String> apis = new ArrayList<>(JpiMini.providers().apis());
            if (!apis.contains(current.api())) {
                apis.add(current.api());
            }
            addRenderableWidget(CycleButton.<String>builder(id -> Component.literal(ProviderRegistry.displayName(id)))
                .withValues(apis).withInitialValue(api)
                .create(left, top + ROW * 2, 300, CONTROL_HEIGHT,
                    Component.translatable("folkways.talk.profiles.api"), (button, value) -> api = value));
            int fields = left + 100;
            name = field(fields, top + ROW * 3, "folkways.talk.profiles.name", current.name());
            url = field(fields, top + ROW * 4, "folkways.talk.settings.base_url", current.baseUrl());
            model = field(fields, top + ROW * 5, "folkways.talk.settings.model", current.model());
            key = field(fields, top + ROW * 6, keyStored ? "folkways.talk.profiles.key_stored"
                : "folkways.talk.settings.api_key", "");
            key.setFormatter((value, offset) -> Component.literal("*".repeat(value.length())).getVisualOrderText());
            addRenderableWidget(CycleButton.onOffBuilder(image).create(left, top + ROW * 7, 300, CONTROL_HEIGHT,
                Component.translatable("folkways.talk.profiles.image_input"), (button, value) -> image = value));
            addRenderableWidget(Button.builder(Component.translatable("folkways.talk.profiles.save"),
                button -> save(current)).bounds(left, top + ROW * 8, 145, CONTROL_HEIGHT).build());
            addRenderableWidget(Button.builder(Component.translatable("folkways.talk.profiles.delete").withStyle(ChatFormatting.RED),
                button -> delete(current)).bounds(left + 155, top + ROW * 8, 145, CONTROL_HEIGHT).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
            .bounds(left, top + ROW * 9, 300, CONTROL_HEIGHT).build());
    }

    private EditBox field(int x, int y, String hint, String value) {
        EditBox box = new EditBox(font, x, y, 200, CONTROL_HEIGHT, Component.translatable(hint));
        box.setMaxLength(1024);
        box.setValue(value);
        box.setHint(Component.translatable(hint));
        return addRenderableWidget(box);
    }

    private Profile profile(String id) {
        return profiles.stream().filter(profile -> profile.id().equals(id)).findFirst().orElse(null);
    }

    private void load(String focus) {
        CompletableFuture.supplyAsync(() -> {
            try {
                var store = JpiMini.profiles();
                List<Profile> list = store.list();
                String id = list.stream().anyMatch(profile -> profile.id().equals(focus)) ? focus
                    : list.isEmpty() ? null : list.getFirst().id();
                return new Loaded(list, id, id != null && store.hasApiKey(id));
            } catch (IOException failure) {
                throw new IllegalStateException(failure);
            }
        }).whenComplete((loaded, failure) -> minecraft.execute(() -> {
            if (failure != null) {
                status = Component.translatable("folkways.talk.profiles.error");
                return;
            }
            profiles = loaded.profiles();
            editing = loaded.editing();
            keyStored = loaded.keyStored();
            Profile current = editing == null ? null : profile(editing);
            image = current != null && current.imageInput();
            api = current == null ? null : current.api();
            if (minecraft.screen == this) {
                rebuildWidgets();
            }
        }));
    }

    private record Loaded(List<Profile> profiles, String editing, boolean keyStored) {
    }

    private void add(String provider) {
        Profile created = Profile.preset(provider);
        change(store -> store.put(created), created.id(), Component.empty());
    }

    private void save(Profile current) {
        Profile edited = current.withName(name.getValue().trim()).withBaseUrl(url.getValue())
            .withModel(model.getValue()).withImageInput(image).withApi(api);
        String entered = key.getValue().trim();
        change(store -> {
            store.put(edited);
            if (!entered.isEmpty()) {
                store.putApiKey(edited.id(), entered);
            }
        }, edited.id(), Component.translatable("folkways.talk.profiles.saved"));
    }

    private void delete(Profile current) {
        change(store -> store.remove(current.id()), null, Component.translatable("folkways.talk.profiles.deleted"));
    }

    private interface Change {

        void apply(ProfileStore store) throws IOException;
    }

    /** Writes off the render thread, then reloads the list focused on {@code focus}. */
    private void change(Change change, String focus, Component done) {
        CompletableFuture.runAsync(() -> {
            try {
                change.apply(JpiMini.profiles());
            } catch (IOException failure) {
                throw new IllegalStateException(failure);
            }
        }).whenComplete((ignored, failure) -> minecraft.execute(() -> {
            status = failure == null ? done : Component.translatable("folkways.talk.profiles.error");
            changed.run();
            load(focus);
        }));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        TalkSettingsScreen.shade(graphics, width, height);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        graphics.drawWordWrap(font, Component.translatable("folkways.talk.profiles.notice"),
            width / 2 - 150, 22, 300, Inks.QUIET);
        int left = width / 2 - 150;
        if (profiles != null && profiles.isEmpty()) {
            graphics.drawString(font, Component.translatable("folkways.talk.profiles.empty"), left, TOP + 5, Inks.QUIET);
        }
        if (name != null && editing != null) {
            graphics.drawString(font, Component.translatable("folkways.talk.profiles.name"), left, TOP + ROW * 3 + 5,
                0xFFFFFF);
            graphics.drawString(font, Component.translatable("folkways.talk.settings.base_url"), left,
                TOP + ROW * 4 + 5, 0xFFFFFF);
            graphics.drawString(font, Component.translatable("folkways.talk.settings.model"), left,
                TOP + ROW * 5 + 5, 0xFFFFFF);
            graphics.drawString(font, Component.translatable("folkways.talk.settings.api_key"), left,
                TOP + ROW * 6 + 5, 0xFFFFFF);
        }
        graphics.drawCenteredString(font, status, width / 2, TOP + ROW * 10, 0xFFFFFF);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}

package io.github.izakyl.folkways.assistant.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.FlexWrap;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.jpi.ai.ProviderRegistry;
import io.github.izakyl.jpi.mc.JpiMini;
import io.github.izakyl.jpi.profile.Profile;
import io.github.izakyl.jpi.profile.ProviderPresets;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

final class AssistantPreferences {

    private final AssistantSession session;

    private final List<Profile> entries = new ArrayList<>();

    private final Map<String, String> keys = new HashMap<>();

    private final Set<String> deleted = new HashSet<>();

    private final UIElement entryList = Rows.table();

    private final UIElement choices = Rows.strip()
            .layout(layout -> layout.flexWrap(FlexWrap.WRAP).flexShrink(0));

    private final Label providerLabel = Rows.text(Component.empty());

    private String selectedId;

    private final Set<String> approvals = new HashSet<>();

    private final Toggle images = new Toggle().noText();

    private final TextField url = AssistantPanel.field("folkways.assistant.base_url", "");

    private final TextField model = AssistantPanel.field("folkways.assistant.model", "");

    private final TextField key = AssistantPanel.field("folkways.assistant.api_key", "");

    private final Button apiChoice = new Button();

    private final Label keyHint = AssistantPanel.quiet(Rows.text(Component.translatable("folkways.assistant.key_hint")));

    private String api;

    AssistantPreferences(AssistantSession session) {
        this.session = session;
        try {
            approvals.addAll(AssistantSettings.loadConfig().autoApprove());
            entries.addAll(JpiMini.profiles().list());
            selectedId = JpiMini.profiles().selectedId(AssistantSettings.CONSUMER).orElse(null);
        } catch (IOException | RuntimeException failure) {
            session.note(Component.translatable("folkways.assistant.config_error"));
        }
        // Entries are shared with other mods through jpi-mini; an empty list starts with an unsaved preset.
        if (entries.isEmpty()) {
            entries.add(Profile.preset(Profile.OPENAI_COMPATIBLE));
        }
        if (selectedId == null || entries.stream().noneMatch(entry -> entry.id().equals(selectedId))) {
            selectedId = entries.getFirst().id();
        }
    }

    UIElement build() {
        choices.setDisplay(false);
        for (var preset : ProviderPresets.all()) {
            Button button = new Button().setText(Component.literal(preset.displayName()))
                    .setOnClick(event -> add(preset.id()));
            button.layout(layout -> layout.widthAuto().flexShrink(0));
            button.addClass("folkways_assistant_outline");
            choices.addChildren(button);
        }
        Tokens.name(apiChoice, "folkways.assistant.api");
        apiChoice.layout(layout -> layout.widthAuto().flexShrink(0));
        apiChoice.addClass("folkways_assistant_outline");
        apiChoice.setOnClick(event -> {
            var apis = JpiMini.providers().apis();
            if (!apis.isEmpty()) {
                api = apis.get((apis.indexOf(api) + 1) % apis.size());
                apiChoice.setText(Component.literal(ProviderRegistry.displayName(api)));
            }
        });
        key.setFormatter(value -> Component.literal("*".repeat(value.length())));
        UIElement categories = Rows.table();
        Tokens.name(images, "folkways.assistant.image_input");
        UIElement imageRow = Rows.row().addChildren(
                Rows.name(Component.translatable("folkways.assistant.image_input")), images);
        for (String category : List.of("settings", "work", "residents", "drawings")) {
            Toggle toggle = new Toggle().noText();
            Tokens.name(toggle, "folkways.assistant.auto." + category);
            toggle.setOn(approvals.contains(category), false);
            toggle.setOnToggleChanged(on -> {
                if (on) {
                    approvals.add(category);
                } else {
                    approvals.remove(category);
                }
            });
            Component label = category.equals("settings") ? Component.translatable("folkways.assistant.auto_settings")
                    : Component.translatable("folkways.assistant.auto",
                            Component.translatable("folkways.assistant.category." + category));
            categories.addChildren(Rows.row().addChildren(Rows.name(label), toggle));
        }
        fill();
        UIElement form = Rows.table();
        form.layout(layout -> layout.gapAll(4));
        Button add = AssistantPanel.button("folkways.assistant.add_entry",
                () -> choices.setDisplay(!choices.isDisplayed()));
        add.addClass("folkways_assistant_outline");
        Button save = AssistantPanel.button("folkways.assistant.save", this::save);
        save.addClass("folkways_assistant_primary");
        return form.addChildren(entryList, add, choices, providerLabel,
                Rows.row().addChildren(Rows.name(Component.translatable("folkways.assistant.api")), apiChoice),
                AssistantPanel.quiet(Rows.text(Component.translatable("folkways.assistant.base_url"))), url,
                AssistantPanel.quiet(Rows.text(Component.translatable("folkways.assistant.model"))), model, key,
                keyHint, imageRow,
                AssistantPanel.section(Component.translatable("folkways.assistant.auto_section")), categories,
                Rows.actions(save));
    }

    private Profile selected() {
        return entries.stream().filter(entry -> entry.id().equals(selectedId)).findFirst().orElseThrow();
    }

    private void remember() {
        Profile old = selected();
        int index = entries.indexOf(old);
        Profile edited = old.withBaseUrl(url.getText().trim()).withModel(model.getText().trim())
                .withImageInput(images.isOn()).withApi(api);
        // A key never follows its entry to another host; saving the new endpoint drops the stored key too.
        if (!old.baseUrl().equals(edited.baseUrl()) && !AssistantSettings.sameOrigin(old.baseUrl(), edited.baseUrl())) {
            keys.remove(old.id());
            key.setText("");
        } else if (!key.getText().isBlank()) {
            keys.put(selectedId, key.getText().trim());
        }
        entries.set(index, edited);
    }

    private void add(String type) {
        remember();
        Profile entry = Profile.preset(type);
        entries.add(entry);
        selectedId = entry.id();
        choices.setDisplay(false);
        fill();
    }

    private void refreshEntries() {
        entryList.clearAllChildren();
        for (Profile entry : List.copyOf(entries)) {
            Component name = entry.name() == null || entry.name().isBlank()
                    ? Component.literal(ProviderPresets.get(entry.provider()).displayName())
                            .append(" · " + entry.model()) : Component.literal(entry.name());
            Button select = new Button().setText(name).setOnClick(event -> {
                        remember();
                        selectedId = entry.id();
                        fill();
                    });
            Tokens.name(select, "folkways.assistant.entry." + entry.id());
            select.layout(layout -> layout.width(0).flexGrow(1).flexShrink(1).minWidth(0)
                    .justifyContent(AlignContent.FLEX_START).paddingHorizontal(4));
            select.textStyle(style -> style.textAlignHorizontal(Horizontal.LEFT).textWrap(TextWrap.HIDE));
            if (entry.id().equals(selectedId)) {
                select.addClass("folkways_chosen");
            }
            Button delete = AssistantPanel.iconButton("folkways.assistant.delete_entry", "delete", () -> {
                if (entries.size() > 1) {
                    entries.removeIf(candidate -> candidate.id().equals(entry.id()));
                    keys.remove(entry.id());
                    deleted.add(entry.id());
                    if (entry.id().equals(selectedId)) {
                        selectedId = entries.getFirst().id();
                    }
                    fill();
                }
            });
            delete.getChildren().getFirst().style(style -> style.background(AssistantPanel.texture("delete")
                    .setColor(Inks.BAD)));
            Tokens.name(delete, "folkways.assistant.delete." + entry.id());
            entryList.addChildren(Rows.row().addChildren(select, delete));
        }
    }

    private void fill() {
        AssistantSettings settings = AssistantSettings.of(selected(), approvals);
        providerLabel.setText(Component.literal(ProviderPresets.get(settings.provider()).displayName()));
        api = settings.api();
        apiChoice.setText(Component.literal(ProviderRegistry.displayName(api)));
        refreshEntries();
        url.setText(settings.baseUrl());
        model.setText(settings.model());
        images.setOn(settings.imageInput(), false);
        key.setText(keys.getOrDefault(selectedId, ""));
        String selected = selectedId;
        CompletableFuture.supplyAsync(() -> {
            try {
                return JpiMini.profiles().hasApiKey(selected);
            } catch (IOException failure) {
                return false;
            }
        }).thenAccept(stored -> Minecraft.getInstance().execute(() -> {
            if (selectedId.equals(selected)) {
                key.textFieldStyle(style -> style.placeholder(Component.translatable(
                        stored ? "folkways.assistant.key_saved" : "folkways.assistant.api_key")));
            }
        }));
    }

    private void save() {
        if (session.running()) {
            return;
        }
        remember();
        AssistantSettings.Config config = new AssistantSettings.Config(approvals);
        List<Profile> saved = List.copyOf(entries);
        String chosen = selectedId;
        Map<String, String> entered = Map.copyOf(keys);
        Set<String> removed = Set.copyOf(deleted);
        CompletableFuture.runAsync(() -> {
            var profiles = JpiMini.profiles();
            try {
                for (Profile entry : saved) {
                    profiles.put(entry);
                }
                for (var item : entered.entrySet()) {
                    profiles.putApiKey(item.getKey(), item.getValue());
                }
                for (String id : removed) {
                    profiles.remove(id);
                }
                profiles.select(AssistantSettings.CONSUMER, chosen);
                config.save();
            } catch (IOException failure) {
                throw new IllegalStateException("Could not save assistant settings", failure);
            }
        }).whenComplete((ignored, error) -> Minecraft.getInstance().execute(() -> {
            if (AssistantSession.current() != session) {
                return;
            }
            if (error == null) {
                keys.clear();
                deleted.removeAll(removed);
                fill();
                if (!session.running()) {
                    session.configure();
                }
                session.note(Component.translatable("folkways.assistant.saved"));
            } else {
                session.note(Component.translatable("folkways.assistant.config_error"));
            }
        }));
    }
}

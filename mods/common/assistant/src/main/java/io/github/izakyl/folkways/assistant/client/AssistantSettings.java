package io.github.izakyl.folkways.assistant.client;

import io.github.izakyl.folkways.core.base.GameRuntime;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import io.github.izakyl.folkways.assistant.AssistantMod;
import io.github.izakyl.jpi.mc.JpiMini;
import io.github.izakyl.jpi.profile.Profile;
import io.github.izakyl.jpi.profile.ProfileStore;
import io.github.izakyl.jpi.profile.ProviderPresets;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import org.slf4j.Logger;

// Provider entries and keys live in jpi-mini's shared profiles; this file keeps assistant-only preferences.
record AssistantSettings(String provider, String api, String baseUrl, String model, Set<String> autoApprove,
        Boolean imageInput, String id) {

    /** The assistant's selection in {@link JpiMini#profiles()}. */
    static final String CONSUMER = AssistantMod.ID;

    AssistantSettings {
        provider = ProviderPresets.get(provider == null || provider.isBlank() ? ProviderPresets.CUSTOM : provider).id();
        api = api == null || api.isBlank() ? Profile.defaultApi(provider) : api.trim();
        baseUrl = baseUrl == null || baseUrl.isBlank() ? Profile.defaultBaseUrl(provider) : baseUrl.trim();
        model = model == null ? "" : model.trim();
        autoApprove = autoApprove == null ? Set.of() : Set.copyOf(autoApprove);
        // Models are assumed to see images; a saved false stays, for a text-only model.
        imageInput = imageInput == null || imageInput;
    }

    AssistantSettings(String provider, String baseUrl, String model, Set<String> autoApprove, Boolean imageInput) {
        this(provider, null, baseUrl, model, autoApprove, imageInput, null);
    }

    AssistantSettings(String provider, String baseUrl, String model, Set<String> autoApprove) {
        this(provider, baseUrl, model, autoApprove, null);
    }

    static AssistantSettings of(Profile profile, Set<String> autoApprove) {
        return new AssistantSettings(profile.provider(), profile.api(), profile.baseUrl(), profile.model(), autoApprove,
                profile.imageInput(), profile.id());
    }

    AssistantSettings effective() {
        String providerOverride = System.getProperty("folkways.assistant.provider");
        String apiOverride = System.getProperty("folkways.assistant.api");
        String baseUrlOverride = System.getProperty("folkways.assistant.baseUrl");
        String modelOverride = System.getProperty("folkways.assistant.model");
        var fields = new StringJoiner(", ");
        if (providerOverride != null) {
            fields.add("provider");
        }
        if (apiOverride != null) {
            fields.add("api");
        }
        if (baseUrlOverride != null) {
            fields.add("baseUrl");
        }
        if (modelOverride != null) {
            fields.add("model");
        }
        if (fields.length() > 0 && !overrideWarned) {
            overrideWarned = true;
            LOGGER.warn("Assistant settings overridden by JVM system properties: {}", fields);
        }

        String selected = providerOverride == null ? provider : ProviderPresets.get(providerOverride).id();
        AssistantSettings defaults = selected.equals(provider) ? this : preset(selected, autoApprove);
        String endpoint = baseUrlOverride == null ? defaults.baseUrl() : baseUrlOverride;
        return new AssistantSettings(selected, apiOverride == null ? defaults.api() : apiOverride, endpoint,
                modelOverride == null ? defaults.model() : modelOverride, autoApprove, defaults.imageInput(),
                selected.equals(provider) && sameOrigin(baseUrl, endpoint) ? id : null);
    }

    static boolean sameOrigin(String first, String second) {
        return Profile.sameOrigin(first, second);
    }

    static AssistantSettings preset(String provider, Set<String> autoApprove) {
        var preset = ProviderPresets.get(provider);
        return new AssistantSettings(preset.id(), preset.api(), preset.defaultBaseUrl(), preset.defaultModel(),
                autoApprove, true, null);
    }

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Overrides only come from JVM flags, so naming them once per process is enough. */
    private static volatile boolean overrideWarned;

    private static volatile boolean migrated;

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();

    private static final Path FILE = GameRuntime.configDir().resolve("folkways-assistant.json");

    /** Assistant-only preferences; the provider entry is the selected shared profile. */
    record Config(Set<String> autoApprove) {

        Config {
            autoApprove = autoApprove == null ? Set.of() : Set.copyOf(autoApprove);
        }

        void save() throws IOException {
            save(FILE);
        }

        void save(Path file) throws IOException {
            Files.createDirectories(file.getParent());
            Files.writeString(file, JSON.toJson(this) + "\n");
        }
    }

    /** An entry as released builds kept it in folkways-assistant.json, read only to migrate it. */
    record LegacyEntry(String id, String provider, String name, String baseUrl, String model, Boolean imageInput) {
    }

    record Legacy(List<LegacyEntry> entries, String selectedEntryId, Set<String> autoApprove) {
    }

    /** The key released builds stored each entry's API key under. */
    static String legacyCredentialKey(String id) {
        return AssistantMod.ID + ".entry." + id;
    }

    static Config loadConfig() throws IOException {
        if (!migrated) {
            migrate(FILE, JpiMini.profiles());
            migrated = true;
        }
        return parse(FILE);
    }

    static Config parse(Path file) throws IOException {
        if (!Files.exists(file)) {
            return new Config(Set.of());
        }
        try {
            Config config = JSON.fromJson(Files.readString(file), Config.class);
            return config == null ? new Config(Set.of()) : config;
        } catch (RuntimeException failure) {
            throw new IOException("Invalid assistant settings", failure);
        }
    }

    /**
     * Moves entries from a released settings file into the shared profiles, keeping their ids. A profile that
     * already has the id wins. Keys move to the profile key unless one is stored, the assistant's selection is set
     * when it has none, and the file is rewritten with only assistant preferences. Repeating it changes nothing.
     */
    static synchronized void migrate(Path file, ProfileStore profiles) throws IOException {
        if (!Files.exists(file)) {
            return;
        }
        Legacy legacy;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (!root.has("entries") && !root.has("selectedEntryId")) {
                return;
            }
            legacy = JSON.fromJson(root, Legacy.class);
        } catch (RuntimeException failure) {
            throw new IOException("Invalid assistant settings", failure);
        }
        var credentials = profiles.credentials();
        List<LegacyEntry> entries = legacy.entries() == null ? List.of() : legacy.entries();
        for (LegacyEntry entry : entries) {
            Profile profile;
            try {
                String endpoint = entry.baseUrl();
                if (Profile.OPENAI_COMPATIBLE.equals(entry.provider()) && (endpoint == null || endpoint.isBlank())) {
                    endpoint = Profile.defaultBaseUrl("openai");
                }
                profile = new Profile(entry.id(), entry.provider(), Profile.defaultApi(entry.provider()),
                        entry.name(), endpoint, entry.model(),
                        entry.imageInput() == null || entry.imageInput());
            } catch (RuntimeException invalid) {
                LOGGER.warn("Skipped an invalid assistant entry while moving settings to jpi-mini profiles");
                continue;
            }
            profiles.putIfAbsent(profile);
            var key = credentials.get(legacyCredentialKey(profile.id()));
            if (key.isPresent() && !profiles.hasApiKey(profile.id())) {
                profiles.putApiKey(profile.id(), key.get().apiKey());
            }
        }
        String selected = legacy.selectedEntryId();
        if (selected != null && !selected.isBlank() && profiles.selected(CONSUMER).isEmpty()
                && profiles.get(selected).isPresent()) {
            profiles.select(CONSUMER, selected);
        }
        new Config(legacy.autoApprove()).save(file);
        for (LegacyEntry entry : entries) {
            if (entry.id() != null && !entry.id().isBlank()) {
                credentials.remove(legacyCredentialKey(entry.id()));
            }
        }
    }

    /** The assistant's selected profile, or an unconfigured preset without a model when none is selected. */
    static AssistantSettings load() throws IOException {
        Config config = loadConfig();
        return JpiMini.profiles().selected(CONSUMER).map(profile -> of(profile, config.autoApprove()))
                .orElseGet(() -> preset(Profile.OPENAI_COMPATIBLE, config.autoApprove()));
    }
}

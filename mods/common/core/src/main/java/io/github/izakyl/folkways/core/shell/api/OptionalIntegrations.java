package io.github.izakyl.folkways.core.shell.api;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import io.github.izakyl.folkways.core.base.ModBootstrap;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.InvalidVersionSpecificationException;
import org.apache.maven.artifact.versioning.VersionRange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Startup-only decisions shared by the mixin plugin and integration installers. */
public enum OptionalIntegrations {
    VALKYRIEN_SKIES("valkyrienskies", IntegrationVersions.VALKYRIEN_SKIES),
    CREATE("create", IntegrationVersions.CREATE),
    CBC("createbigcannons", IntegrationVersions.CBC),
    CREATE_LIBERATE("createliberate", IntegrationVersions.CREATE_LIBERATE),
    FIREFIGHTING("createfirefightingadd", "[0.2.3-beta,)"),
    // Create Simulated, standalone or bundled with Create Aeronautics.
    SIMULATED("simulated", "[1.3.2,)"),
    MODULAR_GOLEMS("modulargolems", IntegrationVersions.MODULAR_GOLEMS),
    EPIC_FIGHT("epicfight", IntegrationVersions.EPIC_FIGHT),
    CHISELS_AND_BITS("chiselsandbits", IntegrationVersions.CHISELS_AND_BITS),
    COOKERY("kaleidoscope_cookery", IntegrationVersions.COOKERY),
    TAVERN("kaleidoscope_tavern", IntegrationVersions.TAVERN),
    // Orchard 0.0.2 reports itself as 1.0.0, and loads only beside Cookery and Tavern.
    ORCHARD("kaleidoscope_orchard", "[1.0.0,)"),
    LOOTR("lootr", IntegrationVersions.LOOTR),
    CARTS("astikorcartsredux", IntegrationVersions.CARTS),
    TACZ("tacz", IntegrationVersions.TACZ),
    SUPERB_WARFARE("superbwarfare", "[0.8.9.2,0.8.9.3)"),
    JECHARACTERS("jecharacters", "[4.5,6)"),
    LET_IT_WALK("let_it_walk", "[0.1.5,0.2)");

    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-integrations");
    private final String modId;
    private final String verifiedRange;
    private final VersionRange verified;

    OptionalIntegrations(String modId, String verified) {
        this.modId = modId;
        this.verifiedRange = verified;
        try {
            this.verified = verified == null ? null : VersionRange.createFromVersionSpec(verified);
        } catch (InvalidVersionSpecificationException invalid) {
            throw new IllegalArgumentException(verified, invalid);
        }
    }

    public String modId() {
        return modId;
    }

    /** Whether a required mod is loaded and, if Core integrates with it, that integration is enabled. */
    public static boolean modEnabled(String modId) {
        return ModBootstrap.present(modId) && Arrays.stream(values())
            .filter(integration -> integration.modId().equals(modId)).allMatch(OptionalIntegrations::enabled);
    }

    public boolean enabled() {
        return Startup.DECISIONS.stream().anyMatch(decision -> decision.integration() == this && decision.reason() == null) && (this != TAVERN || COOKERY.enabled())
            && (this != ORCHARD || TAVERN.enabled())
            && (this != FIREFIGHTING && this != CBC && this != SIMULATED || CREATE.enabled());
    }

    public enum Reason {
        MANUAL, INCOMPATIBLE
    }

    public record Decision(OptionalIntegrations integration, String name, String installedVersion,
                           String verifiedRange, Reason reason) {
    }

    record Installed(String name, ArtifactVersion version, boolean allowed) {
    }

    public static List<Decision> disabled() {
        return disabled(Startup.DECISIONS);
    }

    static List<Decision> disabled(List<Decision> decisions) {
        return decisions.stream().filter(decision -> decision.reason() != null).toList();
    }

    static List<Decision> decide(Function<OptionalIntegrations, Installed> installed) {
        return Arrays.stream(values()).filter(integration -> integration.verified != null).map(integration -> {
            Installed mod = installed.apply(integration);
            if (mod == null) {
                return null;
            }
            Reason reason = !mod.allowed() ? Reason.MANUAL
                : integration.verified.containsVersion(mod.version()) ? null : Reason.INCOMPATIBLE;
            return new Decision(integration, mod.name(), mod.version().toString(), integration.verifiedRange, reason);
        }).filter(Objects::nonNull).toList();
    }

    private static final class Startup {
        private static final List<Decision> DECISIONS = read();

        private static List<Decision> read() {
            // Mixin selection takes place before the loader reads mod-owned configs.
            var file = ModBootstrap.configDir().resolve("folkways_core-integrations.toml");
            try (var config = CommentedFileConfig.builder(file).sync().build()) {
                config.load();
                boolean changed = false;
                for (var integration : values()) {
                    if (integration.verified != null && !config.contains(integration.modId)) {
                        config.set(integration.modId, true);
                        config.setComment(integration.modId, "Enable this integration. Requires a restart.");
                        changed = true;
                    }
                }
                if (changed) {
                    config.save();
                }
                List<Decision> decisions = decide(integration -> {
                    var mod = ModBootstrap.find(integration.modId);
                    return mod == null ? null : new Installed(mod.name(), mod.version(),
                        !Boolean.FALSE.equals(config.getRaw(integration.modId)));
                });
                for (Decision decision : disabled(decisions)) {
                    if (decision.reason() == Reason.INCOMPATIBLE) {
                        LOGGER.warn("Disabled {} integration: installed version {} is outside verified range {}",
                            decision.integration().modId, decision.installedVersion(), decision.verifiedRange());
                    }
                }
                return decisions;
            }
        }
    }
}

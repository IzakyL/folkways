package io.github.izakyl.folkways.core.resident.internal;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.persist.Required;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.BodyStateAccess;
import io.github.izakyl.folkways.core.resident.api.Licences;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.slf4j.LoggerFactory;

public final class FolkwaysAttachments implements Bodies.StateSource {
    private static final String BODY_MARKER = "folkways_core:body";
    private static final AttachmentType<CompoundTag> PLAYER_DATA = AttachmentRegistry.createPersistent(
        PlatformIds.of("folkways_core", "player_data"), CompoundTag.CODEC);
    private static final AttachmentType<Stores> RESIDENT = AttachmentRegistry.createPersistent(
        PlatformIds.of("folkways_core", "resident"), CompoundTag.CODEC.xmap(Stores::new, Stores::save));

    private FolkwaysAttachments() {
    }

    public static void register() {
        PersistentTags.install();
        Bodies.install(new FolkwaysAttachments());
        ServerPlayerEvents.COPY_FROM.register((original, replacement, alive) -> {
            CompoundTag data = original.getAttached(PLAYER_DATA);
            if (data != null) {
                replacement.setAttached(PLAYER_DATA, data.copy());
            }
        });
    }

    public static CompoundTag persistent(Entity entity) {
        return entity.getAttachedOrCreate(PLAYER_DATA, CompoundTag::new);
    }

    // The marker lets a lost attachment be distinguished from a fresh summon.
    public static void saving(Entity entity, CompoundTag raw) {
        if (entity instanceof Body || entity.hasAttached(RESIDENT)) {
            assign(entity);
            raw.putBoolean(BODY_MARKER, true);
        }
    }

    public static void loading(Entity entity, CompoundTag raw) {
        if (!raw.contains(BODY_MARKER)) {
            return;
        }
        var data = raw.getCompound("fabric:attachments").getCompound("folkways_core:resident");
        if (!data.contains("State", Tag.TAG_COMPOUND) || !data.contains("Licences", Tag.TAG_COMPOUND)) {
            LoggerFactory.getLogger("folkways-persist").error(
                "Missing resident state or licences for {} ({})", entity.getUUID(), entity.getType());
        }
    }

    private static Stores existing(Entity entity) {
        Stores stores = entity.getAttached(RESIDENT);
        if (stores != null) {
            stores.bind(entity);
        }
        return stores;
    }

    private static Stores assign(Entity entity) {
        Stores stores = existing(entity);
        if (stores == null) {
            stores = new Stores(null);
            stores.bind(entity);
            entity.setAttached(RESIDENT, stores);
        }
        return stores;
    }

    @Override
    public BodyStateAccess state(Body body) {
        Entity entity = body.mob();
        Stores stores = existing(entity);
        if (stores != null) {
            return stores.state;
        }
        return new ResidentStateView(() -> {
            Stores current = existing(entity);
            return current == null ? null : current.state;
        }, () -> assign(entity).state);
    }

    @Override
    public Licences licences(Body body) {
        Entity entity = body.mob();
        Stores stores = existing(entity);
        if (stores != null) {
            return stores.licences;
        }
        return new ResidentLicences(body.kind().id(), () -> ResidentLicences.Above.of(entity), () -> {
            Stores current = existing(entity);
            return current == null ? null : current.licences;
        }, () -> assign(entity).licences);
    }

    @Override
    public Optional<UUID> colonyOf(Entity entity) {
        Stores stores = existing(entity);
        return stores == null ? Optional.empty() : stores.state.colony();
    }

    public static void updateLicences(Body body, Consumer<Licences> update) {
        update.accept(body.licences());
    }

    // Fabric's codec receives no owning entity. Keep the original tag until
    // we know the resident type and have the level's registry access.
    private static final class Stores {
        private CompoundTag pending;
        private Entity owner;
        private final BodyState state = new BodyState();
        private ResidentLicences licences;

        private Stores(CompoundTag pending) {
            this.pending = pending;
        }

        private void bind(Entity entity) {
            if (owner == entity) {
                return;
            }
            if (licences == null) {
                licences = new ResidentLicences(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()),
                    () -> ResidentLicences.Above.of(entity), this::licencesChanged);
            }
            if (pending != null) {
                var registries = entity.level().registryAccess();
                state.deserializeNBT(registries, Required.compound(pending, "State"));
                licences.deserializeNBT(registries, Required.compound(pending, "Licences"));
                pending = null;
            }
            owner = entity;
        }

        private void licencesChanged() {
            if (owner != null && owner.level() instanceof ServerLevel level) {
                state.colony().flatMap(id -> Colonies.of(level.getServer(), id))
                    .ifPresent(colony -> colony.licencesChanged());
            }
        }

        private CompoundTag save() {
            if (pending != null) {
                return pending;
            }
            var registries = owner.level().registryAccess();
            CompoundTag data = new CompoundTag();
            data.put("State", state.serializeNBT(registries));
            data.put("Licences", licences.serializeNBT(registries));
            return data;
        }
    }
}

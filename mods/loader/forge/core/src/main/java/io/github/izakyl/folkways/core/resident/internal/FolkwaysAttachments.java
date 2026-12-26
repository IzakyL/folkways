package io.github.izakyl.folkways.core.resident.internal;

import com.google.common.collect.MapMaker;
import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.effect.perk.GlobalPerks;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Licences;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.shell.MobFitting;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.internal.VocationRegistry;
import io.github.izakyl.folkways.core.work.internal.HaulWork;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.AutoRegisterCapability;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;

public final class FolkwaysAttachments implements Bodies.StateSource {
    private static final ResourceLocation ID = new ResourceLocation("folkways_core", "resident");
    private static final Capability<Stores> STORES = CapabilityManager.get(new CapabilityToken<>() { });

    // A runner can still be releasing work after Entity.remove invalidated its capabilities.
    // Keep access to the original provider for that exact entity only. A replacement with the
    // same UUID must have its own state. Neither the entity nor its provider is kept alive here.
    private static final Map<Entity, Stores> REMOVED = new MapMaker().weakKeys().weakValues().makeMap();

    private FolkwaysAttachments() {
    }

    public static void register() {
        VocationRegistry.install();
        MobFitting.install();
        TaskToolLoans.install();
        EquipmentCoordinator.install();
        PackKeepRegistry.install();
        GlobalPerks.install(FolkwaysConfig::asceticAppetite);
        Vocations.register(HaulWork.SPEC.ordered(0).grouped(VocationGroup.TRANSPORT));
        Bodies.install(new FolkwaysAttachments());
        MinecraftForge.EVENT_BUS.addGenericListener(Entity.class, FolkwaysAttachments::attach);
    }

    private static void attach(AttachCapabilitiesEvent<Entity> event) {
        Entity entity = event.getObject();
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (entity instanceof Body || ResidentKinds.of(type).isPresent()) {
            Stores stores = new Stores(entity, type);
            event.addCapability(ID, stores);
            event.addListener(() -> {
                REMOVED.put(entity, stores);
                stores.self.invalidate();
            });
        }
    }

    public static List<Body> residents(ServerLevel level, UUID colony) {
        List<Body> members = new ArrayList<>();
        Colonies.of(level.getServer(), colony).ifPresent(home -> {
            for (Resident resident : home.residents()) {
                Entity entity = level.getEntity(resident.id());
                if (entity != null && entity.isAlive()) {
                    Bodies.of(entity).ifPresent(members::add);
                }
            }
        });
        return List.copyOf(members);
    }

    private Stores stores(Body body) {
        Entity entity = body.mob();
        if (entity.isRemoved()) {
            Stores removed = REMOVED.get(entity);
            if (removed != null) {
                return removed;
            }
        }
        return entity.getCapability(STORES).orElseThrow(() ->
            new IllegalStateException("Missing resident capability on " + body.id()));
    }

    @Override
    public BodyState state(Body body) {
        return stores(body).state;
    }

    @Override
    public Licences licences(Body body) {
        return stores(body).licences;
    }

    @Override
    public Optional<UUID> colonyOf(Entity entity) {
        return entity.getCapability(STORES).resolve().flatMap(stores -> stores.state.colony());
    }

    @AutoRegisterCapability
    private static final class Stores implements ICapabilitySerializable<CompoundTag> {
        private final Entity entity;
        private final BodyState state = new BodyState();
        private final ResidentLicences licences;
        private final LazyOptional<Stores> self = LazyOptional.of(() -> this);

        private Stores(Entity entity, ResourceLocation type) {
            this.entity = entity;
            licences = new ResidentLicences(type, () -> ResidentLicences.Above.of(entity), () -> {
                if (entity.level() instanceof ServerLevel level) {
                    state.colony().flatMap(id -> Colonies.of(level.getServer(), id))
                        .ifPresent(colony -> colony.licencesChanged());
                }
            });
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            return STORES.orEmpty(capability, self);
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag data = new CompoundTag();
            data.put("State", state.serializeNBT(entity.level().registryAccess()));
            data.put("Licences", licences.serializeNBT(entity.level().registryAccess()));
            return data;
        }

        @Override
        public void deserializeNBT(CompoundTag data) {
            state.deserializeNBT(entity.level().registryAccess(), data.getCompound("State"));
            licences.deserializeNBT(entity.level().registryAccess(), data.getCompound("Licences"));
        }
    }

    public static void updateLicences(Body body, Consumer<Licences> update) {
        update.accept(body.licences());
    }
}

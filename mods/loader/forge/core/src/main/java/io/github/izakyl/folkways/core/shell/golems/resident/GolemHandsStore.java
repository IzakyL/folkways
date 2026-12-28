package io.github.izakyl.folkways.core.shell.golems.resident;

import com.google.common.collect.MapMaker;
import dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.AutoRegisterCapability;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;

/** Keeps {@link GolemHands} in a capability of every golem, with content only while a weapon is drawn. */
final class GolemHandsStore {
    private static final ResourceLocation ID = new ResourceLocation("folkways_core", "golem_hands");
    private static final Capability<Record> HANDS = CapabilityManager.get(new CapabilityToken<>() { });

    // An attack can still be ending after Entity.remove invalidated the capability of that same golem.
    private static final Map<Entity, Record> REMOVED = new MapMaker().weakKeys().weakValues().makeMap();

    private GolemHandsStore() {
    }

    static void register() {
        MinecraftForge.EVENT_BUS.addGenericListener(Entity.class, GolemHandsStore::attach);
    }

    private static void attach(AttachCapabilitiesEvent<Entity> event) {
        if (event.getObject() instanceof AbstractGolemEntity<?, ?> golem) {
            Record record = new Record();
            event.addCapability(ID, record);
            event.addListener(() -> {
                REMOVED.put(golem, record);
                record.self.invalidate();
            });
        }
    }

    static GolemHands of(Entity golem) {
        GolemHands hands = existing(golem);
        if (hands == null) {
            throw new IllegalStateException("Missing hand record on golem " + golem.getUUID());
        }
        return hands;
    }

    static GolemHands existing(Entity golem) {
        Record record = golem.isRemoved() ? REMOVED.get(golem) : null;
        if (record == null) {
            record = golem.getCapability(HANDS).resolve().orElse(null);
        }
        return record == null ? null : record.hands;
    }

    @AutoRegisterCapability
    private static final class Record implements ICapabilitySerializable<CompoundTag> {
        private final LazyOptional<Record> self = LazyOptional.of(() -> this);
        private GolemHands hands = new GolemHands();

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            return HANDS.orEmpty(capability, self);
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag data = new CompoundTag();
            if (hands.drawn()) {
                data.put(GolemHands.TAG_OWN, hands.own().save(new CompoundTag()));
            }
            return data;
        }

        @Override
        public void deserializeNBT(CompoundTag data) {
            hands = data.contains(GolemHands.TAG_OWN)
                ? GolemHands.saved(ItemStack.of(data.getCompound(GolemHands.TAG_OWN))) : new GolemHands();
        }
    }
}

package io.github.izakyl.folkways.vanilla.cookery.tools;

import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.base.persist.Required;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import java.util.Map;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Slot ownership names a physical loan, never a player's pre-existing item. */
final class LoanClothing {
    private static final String KEY = "folkways_vanilla:cookery_clothing";
    private static final String ITEMS = "folkways_vanilla:cookery_clothing_items";

    private LoanClothing() {
    }

    static boolean borrowedSlot(Mob body, EquipmentSlot slot) {
        return PersistentTags.get(body).getCompound(KEY).hasUUID(slot.getName());
    }

    static Optional<EquipmentSlot> slot(TaskTools service, Mob body, KitchenTools.Lease lease) {
        return slot(service.tool(lease).orElse(ItemStack.EMPTY), body, lease)
            .filter(slot -> service.stock.owns(lease, body.getItemBySlot(slot)));
    }

    private static Optional<EquipmentSlot> slot(ItemStack expected, Mob body, KitchenTools.Lease lease) {
        CompoundTag worn = PersistentTags.get(body).getCompound(KEY);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (!worn.hasUUID(slot.getName()) || !worn.getUUID(slot.getName()).equals(lease.id())) { continue; }
            ItemStack actual = body.getItemBySlot(slot);
            if (same(actual, expected)) { return Optional.of(slot); }
        }
        return Optional.empty();
    }

    static ItemStack held(TaskTools service, Mob body, KitchenTools.Lease lease) {
        return slot(service, body, lease).map(body::getItemBySlot).orElse(ItemStack.EMPTY);
    }

    static ItemStack held(ItemStack expected, Mob body, KitchenTools.Lease lease) {
        return slot(expected, body, lease).map(body::getItemBySlot).orElse(ItemStack.EMPTY);
    }

    static boolean equip(TaskTools service, Worker who, Map<EquipmentSlot, KitchenTools.Lease> clothes) {
        // Preflight the whole set before changing any slot. Reservation already covers every missing piece.
        for (var entry : clothes.entrySet()) {
            KitchenTools.Lease lease = entry.getValue();
            if (slot(service, who.body(), lease).filter(entry.getKey()::equals).isPresent()) { continue; }
            if (!who.body().getItemBySlot(entry.getKey()).isEmpty()
                    || service.carriedSlot(who.pack(), lease, service.tool(lease).orElse(ItemStack.EMPTY)) < 0) {
                service.stock.staleResident(lease.resident());
                return false;
            }
        }
        CompoundTag worn = PersistentTags.get(who.body()).getCompound(KEY);
        CompoundTag items = PersistentTags.get(who.body()).getCompound(ITEMS);
        for (var entry : clothes.entrySet()) {
            KitchenTools.Lease lease = entry.getValue();
            if (slot(service, who.body(), lease).filter(entry.getKey()::equals).isPresent()) { continue; }
            int source = service.carriedSlot(who.pack(), lease, service.tool(lease).orElse(ItemStack.EMPTY));
            ItemStack actual = who.pack().removeItem(source, 1);
            who.body().setItemSlot(entry.getKey(), actual);
            who.body().setDropChance(entry.getKey(), 2.0F);
            worn.putUUID(entry.getKey().getName(), lease.id());
            items.put(entry.getKey().getName(), StackIdentity.save(who.body().level().registryAccess(), actual));
            service.stock.equipped(lease, entry.getKey(), actual);
        }
        if (!worn.isEmpty()) { PersistentTags.get(who.body()).put(KEY, worn); }
        if (!items.isEmpty()) { PersistentTags.get(who.body()).put(ITEMS, items); }
        who.pack().setChanged();
        service.colony.inventoryFeedback().changedResident(who.resident().id());
        service.persist();
        return true;
    }

    static boolean recover(TaskTools service, KitchenTools.Lease lease, Body body) {
        if (service.stock.waitingForResident(lease)) { return false; }
        if (service.stock.reloaded(lease)) {
            slot(service.tool(lease).orElse(ItemStack.EMPTY), body.mob(), lease)
                .filter(found -> service.stock.equipmentSlot(lease).filter(found::equals).isPresent())
                .ifPresent(found -> service.stock.equipped(lease, found, body.mob().getItemBySlot(found)));
        }
        var slot = slot(service, body.mob(), lease);
        if (slot.isEmpty()) {
            for (EquipmentSlot equipment : EquipmentSlot.values()) {
                CompoundTag marked = PersistentTags.get(body.mob()).getCompound(KEY);
                if (marked.hasUUID(equipment.getName()) && marked.getUUID(equipment.getName()).equals(lease.id())) {
                    unmark(body.mob(), equipment);
                    service.stock.staleResident(lease.resident());
                }
            }
            return true;
        }
        ItemStack actual = body.mob().getItemBySlot(slot.get());
        // Do not drop or destroy clothing when cargo is temporarily full. Recovery waits for real room.
        if (!ToolStock.room(body.pack(), actual)) { return false; }
        var before = ToolAction.snapshot(body.pack());
        body.mob().setItemSlot(slot.get(), ItemStack.EMPTY);
        ItemStack left = Containers.insert(body.pack(), actual);
        if (!left.isEmpty()) {
            ToolAction.restore(body.pack(), before);
            body.mob().setItemSlot(slot.get(), actual);
            return false;
        }
        int inserted = ToolAction.insertedSlot(body.pack(), before, actual);
        if (inserted < 0) {
            ToolAction.restore(body.pack(), before);
            body.mob().setItemSlot(slot.get(), actual);
            return false;
        }
        unmark(body.mob(), slot.get());
        service.record(lease, body.pack().getItem(inserted), body.pack());
        service.colony.inventoryFeedback().changedResident(lease.resident());
        return true;
    }

    static void release(TaskTools service, KitchenTools.Lease lease, Body body) {
        if (recover(service, lease, body)) { return; }
        // A razed colony cannot wait for cargo space: preserve its exact loan before the body leaves.
        slot(service, body.mob(), lease).ifPresent(slot -> release(body, slot));
    }

    static void joined(Entity entity, Level world) {
        if (!(world instanceof ServerLevel level)) { return; }
        Bodies.of(entity).filter(body -> body.colonyId()
            .filter(id -> Colonies.razed(level.getServer(), id)).isPresent()).ifPresent(body -> {
                // The colony's service may have closed while this body was unloaded. Its saved identity
                // snapshot permits only the original physical garment to leave the native slot on reload.
                CompoundTag worn = PersistentTags.get(body.mob()).getCompound(KEY);
                CompoundTag items = PersistentTags.get(body.mob()).getCompound(ITEMS);
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    if (!worn.hasUUID(slot.getName())) { continue; }
                    ItemStack expected = StackIdentity.readOptional(level.registryAccess(),
                        Required.compound(items, slot.getName()));
                    if (expected.isEmpty()) {
                        throw new IllegalArgumentException("Invalid persisted clothing snapshot for " + slot.getName());
                    }
                    if (same(body.mob().getItemBySlot(slot), expected)) { release(body, slot); }
                    else { unmark(body.mob(), slot); }
                }
            });
    }

    private static void release(Body body, EquipmentSlot slot) {
        ItemStack actual = body.mob().getItemBySlot(slot);
        body.mob().setItemSlot(slot, ItemStack.EMPTY);
        unmark(body.mob(), slot);
        ItemStack left = Containers.insert(body.pack(), actual);
        if (!left.isEmpty()) { body.mob().spawnAtLocation(left); }
    }

    static boolean same(ItemStack actual, ItemStack expected) {
        ItemStack compared = actual.copy();
        // Armor's native durability can change between actions. Other components identify the loan.
        if (expected.isDamageableItem() && compared.isDamageableItem()) {
            compared.setDamageValue(expected.getDamageValue());
        }
        return !expected.isEmpty() && StackIdentity.same(compared, expected);
    }

    private static void unmark(Mob body, EquipmentSlot slot) {
        for (String key : java.util.List.of(KEY, ITEMS)) {
            CompoundTag held = PersistentTags.get(body).getCompound(key);
            held.remove(slot.getName());
            if (held.isEmpty()) { PersistentTags.get(body).remove(key); }
            else { PersistentTags.get(body).put(key, held); }
        }
    }
}

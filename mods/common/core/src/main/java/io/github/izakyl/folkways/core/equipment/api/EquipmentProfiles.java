package io.github.izakyl.folkways.core.equipment.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * A colony's equipment profiles and the one profile, if any, that holds for each resident. Changes are made on the server
 * thread; every resident whose profile changed is announced through {@link EquipmentSuppliers#listen}.
 */
public interface EquipmentProfiles {
    ResourceLocation ID = PlatformIds.of("folkways_core", "equipment");

    static EquipmentProfiles of(Colony colony) {
        return colony.service(ID, EquipmentProfiles.class).orElseThrow();
    }

    List<EquipmentProfile> all();

    Optional<EquipmentProfile> get(UUID id);

    Optional<EquipmentProfile> assigned(UUID resident);

    List<UUID> residents(UUID profile);

    /** Whether a route includes one of this resident's pending personal deliveries. */
    default boolean supplying(UUID resident, Collection<UUID> route) {
        return false;
    }

    /** Drawing a weapon failed: the resident counts as unarmed until its personal stock is complete again. */
    default void awaitWeapon(UUID resident) {
    }

    default boolean awaitingWeapon(UUID resident) {
        return false;
    }

    /** Its personal stock is complete, so it may try its weapons again. */
    default void weaponReady(UUID resident) {
    }

    /** Increases with every accepted change, so an editor can refuse to overwrite a newer one. */
    long revision(UUID profile);

    EquipmentProfile create(String name);

    EquipmentProfile duplicate(UUID id);

    void replace(EquipmentProfile profile);

    void delete(UUID id);

    /** A loaded resident cannot use what a profile gives it. The reason names both. */
    final class Unfit extends IllegalArgumentException {
        private final transient Component reason;

        public Unfit(Component reason) {
            super(reason.getString());
            this.reason = reason;
        }

        public Component reason() {
            return reason;
        }
    }

    /** Why a loaded resident could not be given this profile for the sake of its weapons. */
    default Optional<Component> misfit(UUID resident, EquipmentProfile profile) {
        return Optional.empty();
    }

    /**
     * Sets each resident's own choice; empty means none, whatever its groups follow. All are checked before any
     * changes, and a loaded resident that cannot use one of the weapons refuses with {@link Unfit}.
     */
    void assign(Collection<UUID> residents, Optional<UUID> profile);

    /** Appends an entry. A weapon also adds its ammunition as a carried entry, unless the profile carries it. */
    EquipmentProfile add(UUID profile, EquipmentProfile.Entry entry);

    /** Fills or replaces a slot, keeping the entry's identity when it was filled. */
    default EquipmentProfile put(UUID profile, ResourceLocation slot, ItemSpec items) {
        EquipmentProfile current = get(profile).orElseThrow();
        Optional<EquipmentProfile.Entry> held = current.in(slot);
        if (held.isEmpty()) {
            return add(profile, EquipmentProfile.Entry.slotted(slot, items));
        }
        replace(current.with(current.entries().stream()
            .map(entry -> entry == held.get() ? entry.withItems(items) : entry).toList()));
        return get(profile).orElseThrow();
    }
}

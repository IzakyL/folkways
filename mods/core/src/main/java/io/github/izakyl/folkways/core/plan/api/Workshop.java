package io.github.izakyl.folkways.core.plan.api;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Hold;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface Workshop extends Refinement {

    UUID key();

    WorkSite site();

    /** Display details supplied by a player-built processing facility. */
    record FacilityDetails(UUID id, Component name, Optional<ResourceLocation> recipeType,
                         List<WorkshopRecipes.Recipe> explicitRecipes) {

        public FacilityDetails {
            explicitRecipes = List.copyOf(explicitRecipes);
        }
    }

    default Optional<FacilityDetails> facilityDetails() {
        return Optional.empty();
    }

    default Optional<UUID> facilityId() {
        return facilityDetails().map(FacilityDetails::id);
    }

    default Workshop atFacility(UUID facility) {
        return new Located(this, facility);
    }

    record Located(Workshop workshop, UUID facility) implements Workshop {
        public UUID key() { return workshop.key(); }

        public ResourceLocation id() { return workshop.id(); }

        public WorkSite site() { return workshop.site(); }

        public Optional<UUID> facilityId() { return Optional.of(facility); }

        public Optional<FacilityDetails> facilityDetails() { return workshop.facilityDetails(); }

        public Optional<UUID> bearer() { return workshop.bearer(); }

        public boolean alike() { return workshop.alike(); }

        public List<Change> options(Intent intent, Grown graph) { return workshop.options(intent, graph); }

        public List<WorkshopRecipes.Recipe> recipes(Set<ItemSpec> products) { return workshop.recipes(products); }

        public Optional<CompoundTag> saveWork(Grown work, List<Hold> holds, HolderLookup.Provider registries) {
            return workshop.saveWork(work, holds, registries);
        }

        public Optional<Change> resumeWork(CompoundTag data, HolderLookup.Provider registries) {
            return workshop.resumeWork(data, registries);
        }
    }

    /** Optional durable continuation of an accepted external recipe, including its original operating supplies. */
    default Optional<CompoundTag> saveWork(Grown work, List<Hold> holds, HolderLookup.Provider registries) {
        return Optional.empty();
    }

    /** Restores the original steps and booking without repricing already consumed inputs. Holds are not taken yet. */
    default Optional<Refinement.Change> resumeWork(CompoundTag data, HolderLookup.Provider registries) {
        return Optional.empty();
    }

    // Override for dynamic component outputs not enumerable from registered items or Minecraft recipe results.
    // This is the derived-demand repertoire, not the colony's submitted root work.
    default List<WorkshopRecipes.Recipe> recipes(Set<ItemSpec> products) {
        return WorkshopRecipes.discover(this, products);
    }

    /** Carried work uses this resident alone, at its AtEntity site, with inputs and output in its pack.
     * Every offered node must declare the same worker and use WHEREVER stances. */
    default Optional<UUID> bearer() {
        return Optional.empty();
    }

    // Whether its offers for one ask are ways to the same goods that spoken for hold the same, and differ only in
    // where the work is done: the plan takes whichever suits the crew where it stands, and weighs that again until the
    // work is begun. A node that may still be swapped for another way says so by being replannable.
    default boolean alike() {
        return false;
    }
}

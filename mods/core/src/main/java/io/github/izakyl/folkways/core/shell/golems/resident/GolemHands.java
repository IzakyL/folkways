package io.github.izakyl.folkways.core.shell.golems.resident;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.combat.api.WeaponAttack;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Who owns what a golem's main hand holds. The hand is the golem's own until Folkways draws a weapon from the pack;
 * the golem's item then waits here, and comes back when the weapon does. Both are saved, so a golem saved, picked up
 * or unloaded with a drawn weapon still has each item once. The attack and the picture of a tool are not saved.
 */
final class GolemHands implements INBTSerializable<CompoundTag> {

    private static final String TAG_OWN = "own";
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
        DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, FolkwaysCoreMod.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<GolemHands>> HANDS =
        ATTACHMENTS.register("golem_hands", () -> AttachmentType.serializable(GolemHands::new).build());

    private boolean drawn;
    private ItemStack own = ItemStack.EMPTY;
    private WeaponAttack attack;
    private ItemStack shown = ItemStack.EMPTY;

    private GolemHands() {
    }

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    /** The golem's record, made when it is first needed. */
    static GolemHands of(Entity golem) {
        return golem.getData(HANDS);
    }

    static boolean drawn(Entity golem) {
        GolemHands hands = golem.getExistingDataOrNull(HANDS);
        return hands != null && hands.drawn;
    }

    static WeaponAttack attack(Entity golem) {
        GolemHands hands = golem.getExistingDataOrNull(HANDS);
        return hands == null ? null : hands.attack;
    }

    /** The tool the golem is pictured with, or nothing. */
    static ItemStack shown(Entity golem) {
        GolemHands hands = golem.getExistingDataOrNull(HANDS);
        return hands == null ? ItemStack.EMPTY : hands.shown;
    }

    void engage(WeaponAttack now) {
        attack = now;
    }

    void show(ItemStack picture) {
        shown = picture;
    }

    void draw(ItemStack golemsOwn) {
        own = golemsOwn;
        drawn = true;
    }

    /** Ends the loan of the hand and gives back what the golem held before it. */
    ItemStack putAway() {
        ItemStack back = own;
        own = ItemStack.EMPTY;
        drawn = false;
        return back;
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        if (!drawn) {
            return null;
        }
        CompoundTag tag = new CompoundTag();
        tag.put(TAG_OWN, own.saveOptional(registries));
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        drawn = true;
        own = ItemStack.parseOptional(registries, tag.getCompound(TAG_OWN));
    }
}

package io.github.izakyl.folkways.core.shell.golems.resident;

import io.github.izakyl.folkways.core.combat.api.WeaponAttack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * Who owns what a golem's main hand holds. The hand is the golem's own until Folkways draws a weapon from the pack;
 * the golem's item then waits here, and comes back when the weapon does. Both are saved, so a golem saved, picked up
 * or unloaded with a drawn weapon still has each item once. The attack and the picture of a tool are not saved.
 * Each loader's {@code GolemHandsStore} keeps the record with the golem.
 */
final class GolemHands {

    static final String TAG_OWN = "own";

    private boolean drawn;
    private ItemStack own = ItemStack.EMPTY;
    private WeaponAttack attack;
    private ItemStack shown = ItemStack.EMPTY;

    /** The record of a golem saved with a drawn weapon. */
    static GolemHands saved(ItemStack own) {
        GolemHands hands = new GolemHands();
        hands.draw(own);
        return hands;
    }

    /** The golem's record, made when it is first needed. */
    static GolemHands of(Entity golem) {
        return GolemHandsStore.of(golem);
    }

    static boolean drawn(Entity golem) {
        GolemHands hands = GolemHandsStore.existing(golem);
        return hands != null && hands.drawn;
    }

    static WeaponAttack attack(Entity golem) {
        GolemHands hands = GolemHandsStore.existing(golem);
        return hands == null ? null : hands.attack;
    }

    /** The tool the golem is pictured with, or nothing. */
    static ItemStack shown(Entity golem) {
        GolemHands hands = GolemHandsStore.existing(golem);
        return hands == null ? ItemStack.EMPTY : hands.shown;
    }

    boolean drawn() {
        return drawn;
    }

    ItemStack own() {
        return own;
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
}

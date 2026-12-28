package io.github.izakyl.folkways.vanilla.person.look;

import io.github.izakyl.folkways.core.combat.api.Portraits;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.minecraft.client.gui.components.PlayerFaceRenderer;

/** A person's command card shows the face of its skin, as a player's would. */
public final class PersonPortrait {
    private PersonPortrait() {
    }

    public static void install() {
        Portraits.register((graphics, resident, x, y, size) -> {
            if (!(resident instanceof ResidentEntity person)) {
                return false;
            }
            PlayerFaceRenderer.draw(graphics, ResidentLooks.of(person).appearance().skin().texture(), x, y, size);
            return true;
        });
    }
}

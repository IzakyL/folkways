package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.ui.screen.Desk;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class WindowKeys {

    private WindowKeys() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        ModularUI ui = ModularUI.of(event.getScreen());
        if (Minecraft.getInstance().player == null || ui == null) {
            return;
        }
        if (event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE ? Desk.closeTopmost(ui) || Desk.asksToLeave(ui)
                : leaves(ui, event) && Desk.asksToLeave(ui)) {
            event.setCanceled(true);
        }
    }

    // The inventory key closes the book as well, unless it is a letter being typed.
    private static boolean leaves(ModularUI ui, ScreenEvent.KeyPressed event) {
        return !(ui.getFocusedElement() instanceof TextField) && Minecraft.getInstance().options.keyInventory
            .isActiveAndMatches(InputConstants.getKey(event.getKeyCode(), event.getScanCode()));
    }
}

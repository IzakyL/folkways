package io.github.izakyl.folkways.core.shell.golems.resident;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.NeoForgePlatform;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Keeps {@link GolemHands} in an attachment, saved only while a weapon is drawn. */
final class GolemHandsStore {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
        DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, FolkwaysCoreMod.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<GolemHands>> HANDS =
        ATTACHMENTS.register("golem_hands", () -> NeoForgePlatform.attachment(GolemHands::new,
            ItemStack.OPTIONAL_CODEC.fieldOf(GolemHands.TAG_OWN).xmap(GolemHands::saved, GolemHands::own),
            GolemHands::drawn).build());

    private GolemHandsStore() {
    }

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    static GolemHands of(Entity golem) {
        return golem.getData(HANDS);
    }

    static GolemHands existing(Entity golem) {
        return golem.getExistingDataOrNull(HANDS);
    }
}

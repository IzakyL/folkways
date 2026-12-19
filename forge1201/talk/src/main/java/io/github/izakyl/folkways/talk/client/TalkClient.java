package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.core.front.client.WorldText;
import io.github.izakyl.folkways.talk.TalkConfig;
import io.github.izakyl.folkways.talk.TalkLines;
import io.github.izakyl.folkways.talk.TalkMod;
import io.github.izakyl.folkways.talk.TalkNetwork;
import io.github.izakyl.folkways.talk.TalkPacket;
import io.github.izakyl.jpi.ai.CancellationToken;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory;

@EventBusSubscriber(modid = TalkMod.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TalkClient {

    private static final class Exchange {
        final TalkPacket packet;
        final long started;
        boolean attempted;
        CancellationToken request;
        long waitStartNanos;
        boolean discarded;
        long lineStart;
        List<TalkOutput.Line> generated;

        Exchange(TalkPacket packet, long started) {
            this.packet = packet;
            this.started = started;
            this.lineStart = started;
        }

        TalkPacket packet() {
            return packet;
        }

        long started() {
            return started;
        }
    }

    private static final List<Exchange> EXCHANGES = new ArrayList<>();
    private static ClientLevel level;

    private TalkClient() {
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            if (System.getProperty("jpimini.gameDir") == null) {
                System.setProperty("jpimini.gameDir", Minecraft.getInstance().gameDirectory.getAbsolutePath());
            }
            TalkMemory.initializeUsage();
            TalkNetwork.receiver(TalkClient::receive);
            WorldText.register(TalkClient::render);
            ModList.get().getModContainerById(TalkMod.ID).ifPresent(container ->
                container.registerExtensionPoint(ConfigScreenFactory.class, () -> new ConfigScreenFactory((mc, parent) -> new TalkSettingsScreen(container, parent))));
        });
    }

    private static void receive(TalkPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && TalkConfig.residentTalk()) {
            if (level != minecraft.level) {
                disconnect();
                level = minecraft.level;
            }
            EXCHANGES.add(new Exchange(packet, minecraft.level.getGameTime()));
        }
    }

    private static void render(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || level != minecraft.level || !TalkConfig.residentTalk()) {
            disconnect();
            level = minecraft.level;
            return;
        }
        long now = minecraft.level.getGameTime();
        EXCHANGES.removeIf(exchange -> {
            boolean remove = expired(exchange, now) || (exchange.attempted
                && (entity(exchange.packet().first().entityId(), exchange.packet().first().id()) == null
                    || (!exchange.packet().monologue()
                        && entity(exchange.packet().second().entityId(), exchange.packet().second().id()) == null)));
            if (remove) {
                cancel(exchange);
            }
            return remove;
        });
        float partial = event.getPartialTick();
        for (Exchange exchange : EXCHANGES) {
            if (!exchange.attempted) {
                Entity first = entity(exchange.packet().first().entityId(), exchange.packet().first().id());
                Entity second = entity(exchange.packet().second().entityId(), exchange.packet().second().id());
                String world = worldIdentity(minecraft);
                if (!visible(first, event) || (!exchange.packet().monologue() && !visible(second, event))) {
                    continue;
                }
                exchange.attempted = true;
                if (world != null) {
                    exchange.waitStartNanos = System.nanoTime();
                    exchange.request = TalkGenerator.request(exchange.packet(), world,
                        minecraft.getLanguageManager().getSelected(),
                        lines -> completed(exchange, world, lines)).orElse(null);
                }
                if (exchange.request == null) {
                    fallback(exchange, now);
                }
            }
            if (exchange.request != null) {
                if (!timedOut(exchange)) {
                    continue;
                }
                cancel(exchange);
                fallback(exchange, now);
            }
            if (exchange.discarded) {
                continue;
            }
            int line = (int) ((now - exchange.lineStart) / 100);
            TalkLines.Line selected = TalkLines.line(exchange.packet(), line);
            TalkPacket.Speaker speaker = selected.speaker();
            Component text = Component.translatable(selected.key());
            if (exchange.generated != null) {
                if (line >= exchange.generated.size()) {
                    continue;
                }
                TalkOutput.Line generated = exchange.generated.get(line);
                speaker = generated.speaker().equals(exchange.packet().first().id())
                    ? exchange.packet().first() : exchange.packet().second();
                text = Component.literal(generated.text());
            } else if (!Language.getInstance().has(selected.key())) {
                text = Component.translatable("folkways.talk.topic.smalltalk.positive.1");
            }
            Entity entity = entity(speaker.entityId(), speaker.id());
            if (entity == null || !event.getFrustum().isVisible(entity.getBoundingBox())) {
                continue;
            }
            // Leave room for the resident WorldCard beneath the speech bubble.
            var anchor = entity.getPosition(partial).add(0, entity.getBbHeight() + 1.5, 0);
            if (anchor.distanceToSqr(event.getCamera().getPosition()) > 1024) {
                continue;
            }
            WorldText.queueBubble(anchor, text, event.getCamera().getPosition());
        }
    }

    private static boolean visible(Entity entity, RenderLevelStageEvent event) {
        return entity != null && entity.distanceToSqr(event.getCamera().getPosition()) <= 576
            && event.getFrustum().isVisible(entity.getBoundingBox())
            && entity.level().clip(new ClipContext(event.getCamera().getPosition(), entity.getEyePosition(),
                ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity)).getType() == HitResult.Type.MISS;
    }

    private static boolean timedOut(Exchange exchange) {
        return System.nanoTime() - exchange.waitStartNanos >= TalkConfig.generationWaitSeconds() * 1_000_000_000L;
    }

    private static void cancel(Exchange exchange) {
        if (exchange.request != null) {
            TalkGenerator.cancel(exchange.request);
            exchange.request = null;
        }
    }

    private static void fallback(Exchange exchange, long now) {
        exchange.lineStart = now;
        exchange.discarded = TalkConfig.ai() && !TalkConfig.fallbackToTemplates();
    }

    private static boolean expired(Exchange exchange, long now) {
        if (exchange.discarded || now >= exchange.started() + 1200) {
            return true;
        }
        if (!exchange.attempted) {
            return now >= exchange.started() + exchange.packet().duration();
        }
        if (exchange.request != null) {
            return false;
        }
        long duration = exchange.generated == null
            ? Math.min(exchange.packet().duration(), exchange.packet().monologue() ? 100 : 400)
            : exchange.generated.size() * 100L;
        return now >= exchange.lineStart + duration;
    }

    private static void completed(Exchange exchange, String world, Optional<List<TalkOutput.Line>> result) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!EXCHANGES.contains(exchange) || minecraft.level != level || level == null || exchange.request == null) {
            return;
        }
        long now = level.getGameTime();
        exchange.request = null;
        if (timedOut(exchange) || result.isEmpty()) {
            fallback(exchange, now);
            return;
        }
        exchange.lineStart = now;
        exchange.generated = result.get();
        TalkMemory.remember(world, exchange.packet().first().id(), exchange.packet().second().id(), exchange.generated);
    }

    static void disconnect() {
        TalkGenerator.disconnect();
        EXCHANGES.clear();
        level = null;
    }

    private static String worldIdentity(Minecraft minecraft) {
        if (minecraft.getSingleplayerServer() != null) {
            return "local:" + minecraft.getSingleplayerServer().getWorldPath(LevelResource.ROOT)
                .toAbsolutePath().normalize();
        }
        return minecraft.getCurrentServer() == null ? null : "server:" + minecraft.getCurrentServer().ip;
    }

    private static Entity entity(int entityId, UUID id) {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) {
            return null;
        }
        Entity found = world.getEntity(entityId);
        return found != null && found.getUUID().equals(id) ? found : null;
    }
}

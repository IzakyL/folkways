package io.github.izakyl.folkways.vanilla.person.living.client;

import io.github.izakyl.folkways.vanilla.person.living.MoodSparks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MoodFaceParticle extends TextureSheetParticle {
    private final boolean positive;

    private MoodFaceParticle(ClientLevel level, double x, double y, double z, boolean positive) {
        super(level, x, y, z);
        this.positive = positive;
        quadSize = 0.11F + random.nextFloat() * 0.035F;
        lifetime = 25 + random.nextInt(10);
        hasPhysics = false;
        xd = (random.nextDouble() - 0.5D) * 0.014D;
        yd = 0.018D + random.nextDouble() * 0.010D;
        zd = (random.nextDouble() - 0.5D) * 0.014D;
    }

    public boolean positive() {
        return positive;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }

    @Override
    public int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @SubscribeEvent
    public static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(MoodSparks.HAPPY.get(), sprites -> (type, level, x, y, z, dx, dy, dz) ->
            create(level, x, y, z, true, sprites));
        event.registerSpriteSet(MoodSparks.SAD.get(), sprites -> (type, level, x, y, z, dx, dy, dz) ->
            create(level, x, y, z, false, sprites));
        event.registerSpriteSet(MoodSparks.PLUS.get(), sprites -> (type, level, x, y, z, dx, dy, dz) ->
            create(level, x, y, z, true, sprites));
        event.registerSpriteSet(MoodSparks.MINUS.get(), sprites -> (type, level, x, y, z, dx, dy, dz) ->
            create(level, x, y, z, false, sprites));
    }

    private static MoodFaceParticle create(ClientLevel level, double x, double y, double z, boolean positive,
            net.minecraft.client.particle.SpriteSet sprites) {
        MoodFaceParticle particle = new MoodFaceParticle(level, x, y, z, positive);
        particle.pickSprite(sprites);
        return particle;
    }
}

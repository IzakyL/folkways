package io.github.izakyl.folkways.vanilla.person.living.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;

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

    public static MoodFaceParticle create(ClientLevel level, double x, double y, double z, boolean positive,
            net.minecraft.client.particle.SpriteSet sprites) {
        MoodFaceParticle particle = new MoodFaceParticle(level, x, y, z, positive);
        particle.pickSprite(sprites);
        return particle;
    }
}

package io.github.izakyl.folkways.core.shell;

import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.equipment.api.WornGearLayers;
import java.lang.reflect.Constructor;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.LivingEntity;

/** Hands residents' renderers the worn-gear layers of the frameworks installed, in a player renderer's order. */
public final class WornGear {
    private WornGear() {
    }

    public static void install() {
        if (GameRuntime.isLoaded("sophisticatedbackpacks")) {
            register("net.p3pp3rf1y.sophisticatedbackpacks.client.render.BackpackLayerRenderer");
        }
        // With a Curios compatibility layer, Curios items render through Accessories' layer instead.
        if (GameRuntime.isLoaded("curios") && !GameRuntime.isLoaded("cclayer")
            && !GameRuntime.isLoaded("accessories_compat_layer")) {
            register("top.theillusivec4.curios.client.render.CuriosLayer", "top.theillusivec4.curios.client.CuriosLayer");
        }
        if (GameRuntime.isLoaded("accessories")) {
            register("io.wispforest.accessories.client.AccessoriesRenderLayer");
        }
    }

    // Only the optional mod class name is fixed. The native parent type is remapped with the game.
    private static void register(String name) {
        register(name, null);
    }

    private static void register(String name, String contextualName) {
        try {
            var loader = WornGear.class.getClassLoader();
            try {
                var type = Class.forName(name, false, loader).asSubclass(RenderLayer.class);
                WornGearLayers.register(new Layer(type.getConstructor(RenderLayerParent.class)));
            } catch (ClassNotFoundException missing) {
                // Curios 26 moved its layer and now needs the renderer's model context.
                if (contextualName == null) {
                    throw missing;
                }
                var type = Class.forName(contextualName, false, loader).asSubclass(RenderLayer.class);
                WornGearLayers.register(new Layer(type.getConstructor(RenderLayerParent.class,
                    EntityRendererProvider.Context.class)));
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind worn gear layer " + name, error);
        }
    }

    private record Layer(Constructor<?> constructor) implements WornGearLayers.Worn {
        @Override
        @SuppressWarnings("unchecked")
        public <T extends LivingEntity, M extends HumanoidModel<T>> RenderLayer<T, M> worn(
                RenderLayerParent<T, M> parent, EntityRendererProvider.Context context) {
            try {
                Object layer = constructor.getParameterCount() == 1
                    ? constructor.newInstance(parent) : constructor.newInstance(parent, context);
                return (RenderLayer<T, M>) layer;
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot create worn gear layer " + constructor.getName(), error);
            }
        }
    }
}

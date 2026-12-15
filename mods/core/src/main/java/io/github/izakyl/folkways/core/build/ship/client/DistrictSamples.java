package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.draft.DesignPreview.Samples;
import io.github.izakyl.folkways.core.build.draft.Face;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.front.api.ui.Picker;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Try a different building for each use without changing the district's script. */
final class DistrictSamples {
    private static final String KEY = "folkways.design.sample.";
    private static final String AUTOMATIC = "automatic";

    private DistrictSamples() {
    }

    static void controls(UIElement tools, DistrictKind kind, Map<ResourceLocation, Pattern> library,
            Samples samples, Consumer<Samples> changed) {
        var roles = new LinkedHashSet<String>();
        for (var entry : kind.layout()) {
            if (entry.role().isEmpty()) {
                entry.weights().keySet().stream().sorted().forEach(roles::add);
            } else {
                roles.add(entry.role());
            }
        }
        if (roles.isEmpty()) {
            return;
        }
        tools.addChildren(Rows.heading(Component.translatable(KEY + "title")));
        var toggle = Rows.wearing();
        toggle.addChildren(Rows.worn(Component.translatable(KEY + (samples.visible() ? "hide" : "show"))));
        toggle.setOnClick(event -> changed.accept(new Samples(!samples.visible(), samples.choices(), samples.locked(), samples.swaps())));
        Tokens.name(toggle, KEY + "toggle");
        tools.addChildren(toggle);
        if (!samples.visible()) {
            return;
        }
        var automatic = Component.translatable(KEY + AUTOMATIC);
        var options = new ArrayList<Picker.Row>();
        options.add(new Picker.Row(AUTOMATIC, automatic, new ItemStack(Items.MAP)));
        String language = Minecraft.getInstance().options.languageCode;
        library.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            var pattern = entry.getValue();
            if (pattern.accepts().contains(Hint.ZONE) && pattern.mounts().contains("floor")
                    && pattern.footprint().isPresent()) {
                options.add(new Picker.Row(entry.getKey().toString(), title(pattern, language),
                    new ItemStack(Items.BRICKS)));
            }
        });
        for (String role : roles) {
            var id = samples.choices().get(role);
            var chosen = id == null ? null : library.get(id);
            Component name = kind.face().word(language, role).<Component>map(Component::literal)
                .orElseGet(() -> Component.translatableWithFallback(KEY + "role." + role, role));
            var press = Rows.wearing();
            Tokens.name(press, KEY + role);
            press.layout(layout -> layout.widthAuto().flexShrink(1).maxWidthPercent(65));
            press.addChildren(Rows.worn(chosen == null ? automatic : title(chosen, language)));
            press.setOnClick(event -> Picker.open(press, name, options, id == null ? AUTOMATIC : id.toString(),
                key -> changed.accept(samples.choose(role, key.equals(AUTOMATIC) ? null : ResourceLocation.parse(key)))));
            tools.addChildren(Rows.row().addChildren(Rows.name(name), press));
        }
    }

    private static Component title(Pattern pattern, String language) {
        return pattern.face().word(language, Face.TITLE).<Component>map(Component::literal)
            .orElseGet(() -> Component.literal(pattern.id().getPath()));
    }
}

package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.CodeEditor;
import io.github.izakyl.folkways.core.build.draft.Drafting;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.ShipSource;
import io.github.izakyl.folkways.core.build.draft.client.DesignLibrary;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.io.IOException;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Manual source is kept verbatim. A visual rewrite must never discard arbitrary user code or pending edits. */
final class ShipScript {
    private static final String TOKEN = ShipLook.TOKEN + ".";
    private final CodeEditor code = new CodeEditor();
    private final EditorChrome chrome;
    private String applied;
    private DesignLibrary.Document file;
    private int request;
    final Window window;

    ShipScript(EditorChrome chrome, ShipAssembly initial, Supplier<String> name, BiConsumer<ShipAssembly, String> apply) {
        this.chrome = chrome;
        var screen = Minecraft.getInstance().getWindow();
        float width = Math.min(440, screen.getGuiScaledWidth() - 20);
        float height = Math.min(290, screen.getGuiScaledHeight() - EditorChrome.barHeight() - 14);
        window = Window.of("editor.ship.source", title(), (screen.getGuiScaledWidth() - width) / 2,
            EditorChrome.barHeight() + 6, width, height, 190, 96).anchored();
        Tokens.name(code, TOKEN + "code");
        DesignProgram.configureCode(code);
        window.body().addChildren(code, Rows.actions(action("apply", () -> preview(apply)),
            action("reset", () -> set(applied)), action("load", () -> {
                if (clean()) {
                    try {
                        var saved = DesignLibrary.readDocument(name.get());
                        code.setValue(saved.source().split("\\R", -1), false);
                        preview((assembly, source) -> {
                            apply.accept(assembly, source);
                            file = saved;
                        });
                    } catch (IOException | RuntimeException error) {
                        failure(error);
                    }
                }
            }), action("export", () -> {
                if (clean()) {
                    try {
                        file = DesignLibrary.save(name.get(), false, applied, file);
                        chrome.toast(Component.translatable("folkways.design.saved", file.name() + ".star"),
                            EditorChrome.Tone.GOOD);
                    } catch (IOException | RuntimeException error) {
                        failure(error);
                    }
                }
            })));
        set(ShipSource.write(initial));
    }

    private void preview(BiConsumer<ShipAssembly, String> apply) {
        var client = Minecraft.getInstance();
        var screen = client.screen;
        String source = text();
        int ticket = ++request;
        chrome.busy(true);
        Drafting.prepare(() -> Pattern.inline(ResourceLocation.parse("local:ship_editor"), source).ship())
            .whenCompleteAsync((assembly, error) -> {
                if (ticket != request || client.screen != screen) {
                    return;
                }
                chrome.busy(false);
                if (!text().equals(source)) {
                    return;
                }
                if (error != null) {
                    failure(error.getCause() == null ? error : error.getCause());
                    return;
                }
                try {
                    apply.accept(assembly, source);
                    chrome.settled();
                } catch (RuntimeException invalid) {
                    failure(invalid);
                }
            }, client);
    }

    private static Button action(String key, Runnable pressed) {
        Button button = EditorChrome.small(Component.translatable(TOKEN + key), pressed);
        Tokens.name(button, TOKEN + key);
        return button;
    }

    static Component title() {
        return Component.translatable(TOKEN + "source");
    }

    private void failure(Throwable error) {
        chrome.toast(Component.translatable(TOKEN + "invalid_source", String.valueOf(error.getMessage())),
            EditorChrome.Tone.BAD);
    }

    private String text() {
        return String.join("\n", code.getValue());
    }

    boolean clean() {
        if (text().equals(applied)) {
            return true;
        }
        chrome.toast(Component.translatable(TOKEN + "pending"), EditorChrome.Tone.BAD);
        window.open();
        return false;
    }

    boolean editable(ShipAssembly current) {
        if (!clean()) {
            return false;
        }
        if (applied.equals(ShipSource.write(current))) {
            return true;
        }
        chrome.toast(Component.translatable(TOKEN + "custom"), EditorChrome.Tone.BAD);
        window.open();
        return false;
    }

    String applied() {
        return applied;
    }

    void set(String source) {
        request++;
        chrome.busy(false);
        applied = source;
        code.setValue(source.split("\\R", -1), false);
    }
}

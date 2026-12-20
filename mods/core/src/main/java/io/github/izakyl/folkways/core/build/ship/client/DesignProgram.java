package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.CodeEditor;
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.language.LanguageDefinition;
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.language.TokenType;
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.language.TokenTypes;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** The enclosing draw(site). Never overwrite untried text with a refresh of the scene. */
final class DesignProgram {
    private static final String KEY = "folkways.design.program";
    private final Window window;
    private final CodeEditor editor = new CodeEditor();
    private String applied = "";
    private boolean dirty;

    DesignProgram(Consumer<String> preview, Consumer<String> save) {
        var screen = Minecraft.getInstance().getWindow();
        float w = screen.getGuiScaledWidth();
        float h = screen.getGuiScaledHeight();
        window = Window.of("editor.design.program", Component.translatable(KEY), w * 0.2f, EditorChrome.barHeight() + 8,
            w * 0.6f, h * 0.7f, 200, 100).anchored();
        Tokens.name(editor, KEY + ".code");
        configureCode(editor);
        editor.setLinesResponder(lines -> dirty = !applied.equals(String.join("\n", lines)));
        window.body().addChildren(editor, Rows.actions(
            button("preview", "preview", () -> preview.accept(text())),
            button("save", "save_source", () -> save.accept(text())),
            button("reset", "program.reset", () -> replace(applied))));
    }

    static void configureCode(CodeEditor code) {
        code.setLanguage(new LanguageDefinition("Starlark", List.of(
            TokenTypes.KEYWORD.createTokenType(List.of("def", "return", "for", "in", "if", "else", "elif",
                "and", "or", "not", "break", "continue", "pass", "load", "True", "False", "None")),
            TokenTypes.STRING, new TokenType(TokenTypes.COMMENT.name).setPattern("#.*"), TokenTypes.NUMBER,
            TokenTypes.IDENTIFIER, TokenTypes.OPERATOR, TokenTypes.WHITESPACE, TokenTypes.OTHER),
            Set.of(":", "(", "[", "{")).compileTokenPattern());
        code.layout(l -> l.widthPercent(100).flexGrow(1).minHeight(0));
    }

    private static Button button(String id, String key, Runnable run) {
        Button button = new Button().setText(Component.translatable("folkways.design." + key));
        button.setOnClick(event -> run.run());
        Tokens.name(button, KEY + "." + id);
        return button;
    }

    UIElement frame() {
        return window.frame();
    }

    boolean dirty() {
        return dirty;
    }

    boolean visible() {
        return window.isOpen();
    }

    void open() {
        window.open();
    }

    String text() {
        return String.join("\n", editor.getValue());
    }

    void replace(String source) {
        if (dirty || !applied.equals(source)) {
            applied = source;
            editor.setValue(source.split("\\R", -1), false);
            dirty = false;
        }
    }
}

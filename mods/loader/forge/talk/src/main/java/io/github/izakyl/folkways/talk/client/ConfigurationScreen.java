package io.github.izakyl.folkways.talk.client;

import io.github.izakyl.folkways.talk.TalkConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModContainer;

final class ConfigurationScreen extends Screen {
    private final Screen parent;

    ConfigurationScreen(ModContainer container, Screen parent) {
        super(label("title"));
        this.parent = parent;
    }

    private static Component label(String key) {
        return Component.translatable("folkways.talk.settings." + key);
    }

    @Override
    protected void init() {
        int y = height / 2 - 72;
        toggle("resident_talk", TalkConfig.RESIDENT_TALK, y);
        toggle("ai", TalkConfig.AI, y + 24);
        toggle("fallback", TalkConfig.FALLBACK, y + 48);
        number("concurrent", TalkConfig.CONCURRENT, y + 72, 1, 8);
        number("daily_cap", TalkConfig.DAILY_CAP, y + 96, 0, 100000);
        number("wait", TalkConfig.WAIT, y + 120, 1, 30);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
            .bounds(width / 2 - 100, y + 144, 200, 20).build());
    }

    private void toggle(String key, ForgeConfigSpec.BooleanValue value, int y) {
        addRenderableWidget(CycleButton.onOffBuilder(value.get())
            .create(width / 2 - 150, y, 300, 20, label(key), (button, enabled) -> value.set(enabled)));
    }

    private void number(String key, ForgeConfigSpec.IntValue value, int y, int min, int max) {
        var input = new EditBox(font, width / 2 + 78, y, 72, 20, label(key));
        input.setValue(value.get().toString());
        input.setFilter(text -> text.matches("[0-9]{0,6}"));
        input.setResponder(text -> {
            int parsed = text.isEmpty() ? -1 : Integer.parseInt(text);
            boolean valid = parsed >= min && parsed <= max;
            input.setTextColor(valid ? 0xFFFFFF : 0xFF6666);
            if (valid) {
                value.set(parsed);
            }
        });
        addRenderableWidget(input);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partial);
        graphics.drawWordWrap(font, label("notice"), width / 2 - 150, height / 2 - 98, 300, 0xFFFFFF);
        graphics.drawString(font, label("concurrent"), width / 2 - 150, height / 2 + 6, 0xFFFFFF);
        graphics.drawString(font, label("daily_cap"), width / 2 - 150, height / 2 + 30, 0xFFFFFF);
        graphics.drawString(font, label("wait"), width / 2 - 150, height / 2 + 54, 0xFFFFFF);
    }

    @Override
    public void onClose() {
        TalkConfig.SPEC.save();
        minecraft.setScreen(parent);
    }
}

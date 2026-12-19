package io.github.izakyl.folkways.vanilla.toms;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Ordering one of the goods the colony can make from a Tom's terminal, after its level emitter's amount buttons: how
 * many, and whether residents bring them once or keep that many on the network with a standing order.
 */
final class TomsOrderScreen extends TomsWindow {

    private static final String KEY = TomsOrdersClient.KEY;
    private static final int WIDTH = 200;
    private static final int HEIGHT = 152;
    private static final int MOST = 9999;
    private static final int[] STEPS = {64, 10, 1};
    private static final int STEP_WIDTH = 22;

    enum Mode {
        ONCE, KEEP
    }

    private final Item item;
    private final ItemStack icon;
    private int count;
    private Mode mode = Mode.ONCE;
    private Component said = Component.empty();
    private boolean waiting;
    private EditBox amount;
    private Button confirm;

    TomsOrderScreen(Screen terminal, Item item) {
        super(terminal, Component.translatable(KEY + ".order_title"), WIDTH, HEIGHT);
        this.item = item;
        icon = new ItemStack(item);
        count = icon.getMaxStackSize();
    }

    @Override
    protected void init() {
        super.init();
        int x = left + 7;
        int row = top + 42;
        for (int i = 0; i < STEPS.length; i++) {
            addStep(-STEPS[i], x + i * (STEP_WIDTH + 1), row);
        }
        int box = x + 3 * (STEP_WIDTH + 1) + 2;
        amount = new EditBox(font, box + 1, row + 1, 38, 18, Component.translatable(KEY + ".amount")) {
            @Override
            public void insertText(String text) {
                if (text.chars().allMatch(Character::isDigit)) {
                    super.insertText(text);
                }
            }
        };
        amount.setMaxLength(4);
        amount.setValue(Integer.toString(count));
        amount.setResponder(text -> {
            try {
                count = text.isEmpty() ? 0 : Integer.parseInt(text);
            } catch (NumberFormatException ignored) {
                count = 0;
            }
            refresh();
        });
        addRenderableWidget(amount);
        for (int i = 0; i < STEPS.length; i++) {
            addStep(STEPS[STEPS.length - 1 - i], box + 42 + i * (STEP_WIDTH + 1), row);
        }
        addRenderableWidget(CycleButton.<Mode>builder(value -> Component.translatable(
                KEY + ".mode." + (value == Mode.ONCE ? "once" : "keep")))
            .withValues(Mode.values())
            .withInitialValue(mode)
            .create(x, top + 66, WIDTH - 14, 20, Component.translatable(KEY + ".mode"), (button, value) -> {
                mode = value;
                said = Component.empty();
            }));
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
            .bounds(left + WIDTH - 7 - 124, top + HEIGHT - 27, 60, 20).build());
        confirm = addRenderableWidget(Button.builder(Component.translatable(KEY + ".confirm"), button -> place())
            .bounds(left + WIDTH - 7 - 60, top + HEIGHT - 27, 60, 20).build());
        refresh();
    }

    private void addStep(int step, int x, int y) {
        addRenderableWidget(Button.builder(Component.literal((step > 0 ? "+" : "") + step), button -> {
            count = Math.max(1, Math.min(count + step, MOST));
            amount.setValue(Integer.toString(count));
        }).bounds(x, y, STEP_WIDTH, 20).build());
    }

    private void refresh() {
        if (confirm != null) {
            confirm.active = !waiting && count >= 1 && count <= MOST;
        }
    }

    @Override
    protected void renderPanel(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        TomsLook.slot(graphics, left + 7, top + 18);
        graphics.renderItem(icon, left + 8, top + 19);
        graphics.drawString(font, icon.getHoverName(), left + 30, top + 23, TomsLook.TEXT, false);
        Component help = Component.translatable(KEY + (mode == Mode.ONCE ? ".once.help" : ".keep.help"),
            Math.max(count, 0), icon.getHoverName());
        int y = top + 91;
        for (var line : font.split(help, WIDTH - 14)) {
            graphics.drawString(font, line, left + 7, y, TomsLook.QUIET, false);
            y += 10;
        }
        if (!said.getString().isEmpty()) {
            var lines = font.split(said, WIDTH - 14);
            graphics.drawString(font, lines.get(0), left + 7, top + HEIGHT - 39, TomsLook.WARN, false);
        }
    }

    private void place() {
        if (count < 1) {
            said = Component.translatable("folkways.refusal.order.no_count");
            return;
        }
        waiting = true;
        said = Component.empty();
        refresh();
        TomsOrdersClient.ask(mode == Mode.ONCE ? TomsOrderNetwork.Action.PLACE : TomsOrderNetwork.Action.KEEP,
            BuiltInRegistries.ITEM.getKey(item).toString(), count);
    }

    void heard(TomsOrderNetwork.Board board) {
        if (board.answering() != TomsOrderNetwork.Action.PLACE && board.answering() != TomsOrderNetwork.Action.KEEP) {
            return;
        }
        waiting = false;
        if (board.open() && board.went()) {
            onClose();
            return;
        }
        said = board.closed().or(board::said).orElse(Component.empty());
        refresh();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if ((key == 257 || key == 335) && confirm.active) {
            place();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    static void open(Screen terminal, Item item) {
        Minecraft.getInstance().setScreen(new TomsOrderScreen(terminal, item));
    }
}

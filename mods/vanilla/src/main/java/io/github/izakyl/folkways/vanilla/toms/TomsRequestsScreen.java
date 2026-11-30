package io.github.izakyl.folkways.vanilla.toms;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

// The colony orders filed into this terminal's network, each with its state and a button that withdraws it.
@OnlyIn(Dist.CLIENT)
final class TomsRequestsScreen extends TomsWindow {

    private static final String KEY = TomsOrdersClient.KEY;
    private static final int WIDTH = 260;
    private static final int ROW = 24;
    private static final int ROWS = 6;
    private static final int HEIGHT = 18 + ROWS * ROW + 34;
    private static final int READ_TICKS = 40;
    private static final ResourceLocation DENY = ResourceLocation.fromNamespaceAndPath("toms_storage", "icons/deny");

    private List<TomsOrders.Request> requests = List.of();
    private Optional<Component> closed = Optional.empty();
    private int first;
    private int ticks;

    TomsRequestsScreen(Screen terminal) {
        super(terminal, Component.translatable(KEY + ".title"), WIDTH, HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        rebuild();
        TomsOrdersClient.ask(TomsOrderNetwork.Action.OPEN);
    }

    @Override
    public void tick() {
        if (++ticks % READ_TICKS == 0) {
            TomsOrdersClient.ask(TomsOrderNetwork.Action.OPEN);
        }
    }

    void heard(TomsOrderNetwork.Board board) {
        if (board.answering() != TomsOrderNetwork.Action.OPEN && board.answering() != TomsOrderNetwork.Action.CANCEL) {
            return;
        }
        closed = board.closed();
        if (board.open()) {
            requests = board.requests();
        }
        first = Math.max(0, Math.min(first, requests.size() - ROWS));
        rebuild();
    }

    private void rebuild() {
        clearWidgets();
        int x = left + 7;
        int inner = WIDTH - 14;
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
            .bounds(left + WIDTH - 7 - 60, top + HEIGHT - 27, 60, 20).build());
        if (closed.isPresent()) {
            addRenderableWidget(new TomsLook.Text(x, top + 24, inner, closed.get(), TomsLook.WARN, false));
            return;
        }
        if (requests.isEmpty()) {
            addRenderableWidget(new TomsLook.Text(x, top + 24, inner,
                Component.translatable(KEY + ".here.empty"), TomsLook.QUIET, false));
            return;
        }
        for (int i = 0; i < ROWS && first + i < requests.size(); i++) {
            TomsOrders.Request request = requests.get(first + i);
            int y = top + 18 + i * ROW;
            Component name = TomsOrders.icon(request.item()).getHoverName();
            int words = x + 22;
            int status = 56;
            int room = inner - 22 - 18 - status - 2;
            addRenderableWidget(new TomsLook.Text(words, y + 2, room,
                Component.translatable(KEY + ".request", request.asked(), name), TomsLook.TEXT, false));
            addRenderableWidget(new TomsLook.Text(words + room + 2, y + 2, status, status(request),
                color(request.status()), true));
            addRenderableWidget(new TomsLook.Text(words, y + 12, inner - 22 - 18, detail(request),
                TomsLook.QUIET, false));
            if (request.status() != TomsOrders.Status.DELIVERED) {
                var cancel = new TomsLook.IconButton(Component.translatable(KEY + ".cancel.item", name), () -> DENY,
                    () -> Component.translatable(KEY + ".cancel"), button -> TomsOrdersClient.ask(
                        TomsOrderNetwork.Action.CANCEL, request.item().toString(), 0));
                cancel.setPosition(x + inner - 16, y + 2);
                addRenderableWidget(cancel);
            }
        }
    }

    @Override
    protected void renderPanel(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (closed.isPresent()) {
            return;
        }
        for (int i = 0; i < ROWS && first + i < requests.size(); i++) {
            int y = top + 18 + i * ROW;
            TomsLook.slot(graphics, left + 7, y + 1);
            graphics.renderItem(TomsOrders.icon(requests.get(first + i).item()), left + 8, y + 2);
        }
        if (requests.size() > ROWS) {
            graphics.drawString(font, Component.translatable(KEY + ".more", first + 1,
                Math.min(first + ROWS, requests.size()), requests.size()), left + 7, top + HEIGHT - 21,
                TomsLook.QUIET, false);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        graphics.pose().pushPose();
        graphics.pose().translate(0f, 0f, 500f);
        children().stream().filter(TomsLook.IconButton.class::isInstance).map(TomsLook.IconButton.class::cast)
            .forEach(button -> button.renderHint(graphics, mouseX, mouseY));
        graphics.pose().popPose();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int next = Math.max(0, Math.min(first - (int) Math.signum(scrollY), requests.size() - ROWS));
        if (next != first) {
            first = next;
            rebuild();
        }
        return true;
    }

    private static Component status(TomsOrders.Request request) {
        String word = switch (request.status()) {
            case WAITING -> "waiting";
            case WORKING -> "working";
            case STALLED -> "stalled";
            case DELIVERED -> "delivered";
            case STOCKED -> "stocked";
        };
        return Component.translatable(KEY + ".status." + word);
    }

    private static int color(TomsOrders.Status status) {
        return switch (status) {
            case WAITING -> 0x8A5A00;
            case WORKING -> 0x00607A;
            case STALLED -> TomsLook.WARN;
            case DELIVERED, STOCKED -> 0x1F6B1F;
        };
    }

    private static MutableComponent detail(TomsOrders.Request request) {
        if (request.status() == TomsOrders.Status.STALLED && request.reason().isPresent()) {
            return request.reason().get().copy();
        }
        MutableComponent detail = request.standing()
            ? Component.translatable(KEY + ".keeping", request.held(), request.high())
            : Component.translatable("folkways.panel.orders.once", request.held(), request.high());
        if (request.coming() > 0) {
            detail.append(Component.translatable("folkways.panel.orders.coming", request.coming()));
        }
        return detail;
    }
}

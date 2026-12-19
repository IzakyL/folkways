import { tomsPrefix } from "../../platforms/storage";
import { java } from "../../platforms/java";
import { defineTask, input, javaTask, player, screen, tick, type MinecraftClient, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { runColonyTask, type ColonyTaskValue } from "../colony/colony-tasks";
import { frames } from "../harness/bw-helpers";

// Ordering from the colony at a Tom's Simple Storage terminal (Vanilla's `vanilla.toms`), shared by the client
// spec and the promo takes. A button in the terminal's left column mixes the goods the colony can make into the grid
// at count 0; clicking one opens the order window. A second button opens this network's requests.

type Vec = { x: number; y: number; z: number };

/** The labels the minecraft adapter finds the order widgets by, in en_us. */
export type TomsLabels = {
  /** The left-column toggle (`folkways.toms.orders.show`). */
  show: string;
  /** The left-column requests button, and the requests window's title (`folkways.toms.orders.title`). */
  requests: string;
  /** The order window's confirm button (`folkways.toms.orders.confirm`), matched exactly. */
  confirm: string;
  /** The order window's mode cycle (`folkways.toms.orders.mode`: `…mode.once` / `…mode.keep`). */
  once: string;
  keep: string;
  /** The requests window's close button (`gui.done`). */
  done: string;
};

export const TOMS_LABELS: TomsLabels = {
  show: "Colony goods",
  requests: "Colony orders",
  confirm: "Order",
  once: "Order: Once",
  keep: "Order: Keep in stock",
  done: "Done",
};

/**
 * Builds a small Tom's network facing the player, with a stock chest and a furnace beside it: two barrels behind an
 * inventory connector, a storage terminal in front of the connector ({@code terminal}, connecting south). The
 * player's current colony (founded if they have none) takes the furnace as a work station. Enrol the terminal and
 * the chest with ENROLL_TOMS_NETWORK once the network has settled for a few ticks.
 */
export const STAGE_TOMS_NETWORK = defineTask<{ player: string; terminal: Vec; stock: Record<string, number> },
  ColonyTaskValue>({
  name: "folkways.toms.stage-network",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "com.tom.storagemod.block.AbstractStorageTerminalBlock",
      "io.github.izakyl.folkways.core.colony.api.Claimed",
      "io.github.izakyl.folkways.core.colony.api.Colony",
      "io.github.izakyl.folkways.core.colony.charter.Charters",
      "io.github.izakyl.folkways.core.colony.charter.CurrentColony",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "io.github.izakyl.folkways.vanilla.wares.WaresContent",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.server.level.ServerLevel",
      "net.minecraft.world.Container",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.level.block.Blocks",
    ],
    body: `
var server = ctx.server();
var args = Args.of(ctx);
var player = server.getPlayerList().getPlayerByName(args.string("player"));
var level = (ServerLevel) player.level();
var t = (Map<?, ?>) args.value("terminal");
BlockPos terminal = new BlockPos(((Number) t.get("x")).intValue(), ((Number) t.get("y")).intValue(),
    ((Number) t.get("z")).intValue());
BlockPos connector = terminal.south();
level.setBlockAndUpdate(connector, BuiltInRegistries.BLOCK
    .getOptional(${java.parseId}("toms_storage:${tomsPrefix}inventory_connector")).orElseThrow().defaultBlockState());
level.setBlockAndUpdate(connector.east(), Blocks.BARREL.defaultBlockState());
level.setBlockAndUpdate(connector.east(2), Blocks.BARREL.defaultBlockState());
level.setBlockAndUpdate(terminal, BuiltInRegistries.BLOCK
    .getOptional(${java.parseId}("toms_storage:${tomsPrefix}storage_terminal")).orElseThrow()
    .defaultBlockState().setValue(AbstractStorageTerminalBlock.FACING, Direction.SOUTH));
BlockPos chest = connector.west(2);
BlockPos furnace = connector.west(3);
level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
level.setBlockAndUpdate(furnace, Blocks.FURNACE.defaultBlockState());
var stock = (Map<?, ?>) args.value("stock");
int slot = 0;
for (var entry : stock.entrySet()) {
    ((Container) level.getBlockEntity(chest)).setItem(slot++, new ItemStack(
        BuiltInRegistries.ITEM.getOptional(${java.parseId}(String.valueOf(entry.getKey()))).orElseThrow(),
        ((Number) entry.getValue()).intValue()));
}
Colony colony = CurrentColony.of(player).orElseGet(() -> {
    Colony founded = Charters.found(player, "");
    CurrentColony.choose(player, founded);
    return founded;
});
colony.hold(WaresContent.STATION, new Claimed.Block(WorldPos.of(level, furnace)));
Map<String, Object> out = new LinkedHashMap<String, Object>();
out.put("colony_id", colony.id().toString());
out.put("connector", List.of(connector.getX(), connector.getY(), connector.getZ()));
out.put("chest", List.of(chest.getX(), chest.getY(), chest.getZ()));
out.put("furnace", List.of(furnace.getX(), furnace.getY(), furnace.getZ()));
return out;
`,
  }),
});

/** Registers the terminal (and with it the network's barrels) and the stock chest as colony stores, as the book does. */
export const ENROLL_TOMS_NETWORK = defineTask<{ player: string; colony_id: string; terminal: Vec; chest: number[] },
  ColonyTaskValue>({
  name: "folkways.toms.enroll-network",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.front.engine.colony.MemberToggle",
      "net.minecraft.core.BlockPos",
      "net.minecraft.server.level.ServerLevel",
    ],
    body: `
var server = ctx.server();
var args = Args.of(ctx);
var player = server.getPlayerList().getPlayerByName(args.string("player"));
var colony = Colonies.of(server, UUID.fromString(args.string("colony_id"))).orElseThrow();
var t = (Map<?, ?>) args.value("terminal");
var c = args.list("chest");
Map<String, Object> out = new LinkedHashMap<String, Object>();
for (var entry : Map.of("terminal", new BlockPos(((Number) t.get("x")).intValue(), ((Number) t.get("y")).intValue(),
        ((Number) t.get("z")).intValue()), "chest", new BlockPos(((Number) c.get(0)).intValue(),
        ((Number) c.get(1)).intValue(), ((Number) c.get(2)).intValue())).entrySet()) {
    out.put(entry.getKey(), String.valueOf(MemberToggle.toggleAt((ServerLevel) player.level(), colony, entry.getValue(), player)));
}
return out;
`,
  }),
});

/** Stages and enrols a terminal network for the player; answers the colony id and where the pieces stand. */
export async function stageTomsNetwork(server: MinecraftServer, playerName: string, terminal: Vec,
  stock: Record<string, number> = {}): Promise<ColonyTaskValue> {
  const staged = await runColonyTask(server, STAGE_TOMS_NETWORK, { player: playerName, terminal, stock });
  await tick.sprint(server, 40);
  const enrolled = await runColonyTask(server, ENROLL_TOMS_NETWORK,
    { player: playerName, colony_id: staged.colony_id, terminal, chest: staged.chest });
  await tick.sprint(server, 60);
  return { ...staged, enrolled };
}

/** Waits until a widget with this label shows on the open screen. */
export async function waitForLabel(client: MinecraftClient, server: MinecraftServer, label: string, what: string) {
  for (let attempt = 0; attempt < 40; attempt++) {
    await tick.sprint(server, 1);
    await frames(client, 2);
    const widgets = await screen.widgets(client).catch(() => [] as screen.Widget[]);
    if (widgets.some(widget => widget.label?.includes(label) && widget.visible)) {
      return;
    }
  }
  throw new Error(`"${label}" never showed: ${what}`);
}

/**
 * Opens the terminal the player looks at and waits for the colony buttons in its left column (shown only on colony
 * stores).
 */
export async function openTomsTerminal(client: MinecraftClient, server: MinecraftServer, terminal: Vec,
  labels: TomsLabels = TOMS_LABELS) {
  await player.useBlock(client, terminal, { face: "north" });
  await waitForLabel(client, server, labels.show, `is the terminal at ${JSON.stringify(terminal)} a colony store?`);
}

/** Where the terminal's frame starts, read off its search field (at the frame's 82, 6). */
export async function terminalFrame(client: MinecraftClient) {
  const search = (await screen.widgets(client)).find(widget => widget.className.includes("EditBox"));
  if (!search) {
    throw new Error("the terminal shows no search field");
  }
  return { left: search.x - 82, top: search.y - 6, search };
}

/** The centre of the terminal grid's slot `index` (nine to a row, from the frame's 8, 18). */
export function gridSlot(frame: { left: number; top: number }, index = 0) {
  return { x: frame.left + 8 + (index % 9) * 18 + 8, y: frame.top + 18 + Math.floor(index / 9) * 18 + 8 };
}

/** Narrows the terminal grid to one item by typing its name into the terminal's search. */
export async function searchTerminal(client: MinecraftClient, server: MinecraftServer, text: string) {
  const { search } = await terminalFrame(client);
  // A right click on Tom's search clears it.
  await input.click(client, { x: search.x + 4, y: search.y + 4 }, { button: "right" });
  await input.click(client, { x: search.x + 4, y: search.y + 4 });
  if (text) {
    await input.key(client, { text });
  }
  await tick.sprint(server, 2);
  await frames(client, 3);
}

/** Turns the colony goods on in the terminal grid and waits for them to be mixed in. */
export async function showColonyGoods(client: MinecraftClient, server: MinecraftServer,
  labels: TomsLabels = TOMS_LABELS) {
  await screen.clickWidget(client, { label: labels.show });
  for (let attempt = 0; attempt < 6; attempt++) {
    await tick.sprint(server, 1);
    await frames(client, 2);
  }
}

export type TomsOrder = {
  /** The item's name as the terminal search finds it, en_us by default. */
  item: string;
  amount: number;
  keep?: boolean;
  button?: "left" | "middle";
  labels?: TomsLabels;
  pause?: (ms: number) => Promise<void>;
  beforeConfirm?: () => Promise<void>;
};

/**
 * Orders one of the colony goods from the terminal: searches the grid for it, clicks its count-0 entry, sets the
 * amount with the window's steps and the mode, then confirms and waits for the terminal to come back. Colony goods
 * must be shown.
 */
export async function orderAtTomsTerminal(client: MinecraftClient, server: MinecraftServer, order: TomsOrder) {
  const labels = order.labels ?? TOMS_LABELS;
  await searchTerminal(client, server, order.item);
  await order.pause?.(1200);
  await input.click(client, gridSlot(await terminalFrame(client)), { button: order.button ?? "left" });
  await waitForLabel(client, server, labels.once, "the count-0 entry opens the order window");
  await order.pause?.(1200);
  // The window starts at a stack; -64 brings it to 1 whatever the stack size, then the steps count up.
  await screen.clickWidget(client, { labelPattern: "-64" });
  let left = Math.max(0, Math.floor(order.amount) - 1);
  for (const step of [64, 10, 1] as const) {
    for (; left >= step; left -= step) {
      await screen.clickWidget(client, { labelPattern: `+${step}` });
      await order.pause?.(450);
    }
  }
  if (order.keep) {
    await screen.clickWidget(client, { label: labels.once });
    await waitForLabel(client, server, labels.keep, "the mode turns to keeping stock");
  }
  await frames(client, 2);
  await order.beforeConfirm?.();
  await screen.clickWidget(client, { labelPattern: labels.confirm });
  for (let attempt = 0; attempt < 40; attempt++) {
    await tick.sprint(server, 1);
    await frames(client, 2);
    if ((await screen.widgets(client)).some(widget => widget.label === labels.show && widget.visible)) {
      return;
    }
  }
  const said = await screen.current(client);
  throw new Error(`the terminal did not come back after the order: ${JSON.stringify(said)}`);
}

/** Opens this network's requests from the terminal's left column. */
export async function openTomsRequests(client: MinecraftClient, server: MinecraftServer,
  labels: TomsLabels = TOMS_LABELS) {
  await screen.clickWidget(client, { label: labels.requests });
  await waitForLabel(client, server, labels.done, "the requests window opens");
  for (let attempt = 0; attempt < 6; attempt++) {
    await tick.sprint(server, 1);
    await frames(client, 2);
  }
}

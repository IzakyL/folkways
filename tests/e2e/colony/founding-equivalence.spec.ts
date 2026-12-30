import { java } from "../../platforms/java";
import { expect, test } from "@playwright/test";
import { defineTask, javaTask, screen, tick } from "@izakyl/blockwright-minecraft";
import { panelElements } from "../../ldlib2";
import {
  foundColonyFast,
  foundColonyWithResidents,
  foundingBox,
  openColonyPanelViaBook,
  razeFoundingSet,
  waitForGroundedPlayer,
  type Vec,
} from "../../shared/colony/colony-founding";
import { runColonyTask, type ColonyTaskValue } from "../../shared/colony/colony-tasks";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { tracePath } from "../../shared/harness/out-paths";
import { seededServer } from "../../shared/harness/mod-settings";
import { BUDGET } from "../../shared/harness/budgets";
import { tryCommand } from "../../shared/harness/bw-helpers";
import { newRunId } from "../../shared/harness/run-id";
import { cover, twins } from "../../shared/harness/stage";

const RESIDENTS = 2;

const MEMBER_CELLS = RESIDENTS + 1;

const DUMP = defineTask<{ player: string; ox: number; oy: number; oz: number }, ColonyTaskValue>({
  name: "folkways.colony.dump",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.card.api.notice.Line",
      "io.github.izakyl.folkways.core.colony.api.Colony",
      "io.github.izakyl.folkways.core.colony.internal.Contributions",
      "io.github.izakyl.folkways.core.colony.api.Claimed",
      "io.github.izakyl.folkways.core.colony.api.Claim",
      "io.github.izakyl.folkways.core.colony.charter.CurrentColony",
      "io.github.izakyl.folkways.core.front.api.ColonyPanel",
      "io.github.izakyl.folkways.core.front.engine.colony.ColonyGround",
      "io.github.izakyl.folkways.core.front.engine.authority.ColonyAuthority",
      "net.minecraft.core.BlockPos",
      "io.github.izakyl.folkways.core.base.persist.Reader",
      "net.minecraft.nbt.CompoundTag",
      "net.minecraft.nbt.Tag",
      "net.minecraft.network.chat.contents.TranslatableContents",
      java.idClass,
      "net.minecraft.server.MinecraftServer",
      "net.minecraft.server.level.ServerPlayer",
    ],
    members: `
private static List<String> offsets(Set<BlockPos> cells, int ox, int oy, int oz) {
    List<String> out = new ArrayList<String>();
    for (BlockPos at : cells) {
        out.add((at.getX() - ox) + "," + (at.getY() - oy) + "," + (at.getZ() - oz));
    }
    Collections.sort(out);
    return out;
}

private static String shape(CompoundTag tag) {
    if (tag == null) {
        return "null";
    }
    List<String> keys = new ArrayList<String>();
    for (String key : Reader.of(tag).keys()) {
        Tag value = tag.get(key);
        keys.add(key + ":" + (value == null ? "-" : String.valueOf(value.getId())));
    }
    Collections.sort(keys);
    return keys.toString();
}
`,
    body: `
MinecraftServer server = ctx.server();
Args args = Args.of(ctx);
int ox = (int) args.integer("ox");
int oy = (int) args.integer("oy");
int oz = (int) args.integer("oz");
Map<String, Object> out = new LinkedHashMap<String, Object>();
ServerPlayer player = server.getPlayerList().getPlayerByName(args.string("player"));
if (player == null) {
    throw Fail.notFound("no online player named " + args.string("player"));
}
UUID bound = CurrentColony.id(player).orElse(null);
out.put("acts_for_colony", Boolean.valueOf(bound != null));
if (bound == null) {
    throw Fail.notFound("the player acts for no colony", out);
}
out.put("colony_id", bound.toString());
out.put("authorized", Boolean.valueOf(ColonyAuthority.forColony(player, bound).isPresent()));
Colony colony = ColonyGround.of(server, bound).orElse(null);
out.put("registry_present", Boolean.valueOf(colony != null));
if (colony == null) {
    throw Fail.notFound("the id on the book is not in the colony registry", out);
}

List<String> kinds = new ArrayList<String>();
for (Object resident : colony.residents()) {
    kinds.add(resident.getClass().getName());
}
Collections.sort(kinds);
out.put("roster", Integer.valueOf(kinds.size()));
out.put("resident_classes", kinds);
var view = colony.view((net.minecraft.server.level.ServerLevel) player.level());
out.put("view_class", view.getClass().getName());

Set<BlockPos> members = new LinkedHashSet<BlockPos>();
Set<BlockPos> claimed = new LinkedHashSet<BlockPos>();
for (Claim holding : colony.claims()) {
    boolean ledgerBed = holding.what() instanceof Claimed.Point && holding.owner().toString().equals("folkways_vanilla:bed");
    if (!(holding.what() instanceof Claimed.Block) && !ledgerBed) {
        continue;
    }
    BlockPos at = holding.what().singleCell().orElseThrow().cell();
    members.add(at);
    if (!holding.owner().toString().equals("folkways_core:store")) {
        claimed.add(at);
    }
}
out.put("members", offsets(members, ox, oy, oz));
out.put("claimed", offsets(claimed, ox, oy, oz));

List<String> domains = new ArrayList<String>();
for (Contributions.Entry domain : Contributions.all()) {
    var id = domain.owner();
    Object presence = colony.service(id, Object.class).orElse(null);
    domains.add(id + " presence=" + (presence == null ? "none" : presence.getClass().getName())
        + " kept=" + shape(colony.kept(id)));
}
Collections.sort(domains);
out.put("domains", domains);
${java.idType} person = ${java.parseId}("folkways_vanilla:person");
Object presence = colony.service(person, Object.class).orElse(null);
if (presence instanceof ColonyPanel panel) {
    for (var row : panel.rows(ColonyPanel.Page.RESIDENTS, view)) {
        if (row.title() instanceof Line.Text text
                && text.component().getContents() instanceof TranslatableContents label
                && label.getKey().equals("folkways.settlers.waiting")) {
            out.put("waiting_settlers", label.getArgs()[0]);
        }
    }
}
out.put("ok", Boolean.TRUE);
return out;
`,
  }),
});

for (const stage of twins()) test(stage.title("founding fast and founding through the panel leave the same colony state"), async ({}, testInfo) => {
  test.setTimeout(BUDGET.quick);
  const runId = newRunId();
  let pair: E2EPair | undefined;
  const evidence: any = { residents: RESIDENTS };
  let server: any;
  let client: any;
  try {
    pair = await launchPair({
      config: stage.config,
      server: {
        trace: tracePath("e2e", stage.name("equivalence-server")),
        instance: seededServer(stage.name(`equivalence-server-${runId}`)),
      },
      client: {
        trace: tracePath("e2e", stage.name("equivalence-client")),
        instance: stage.name(`equivalence-client-${runId}`),
      },
    });
    ({ server, client } = pair);

    const grounded = await waitForGroundedPlayer(server);
    const playerName = grounded.name;
    await tryCommand(server, `op ${playerName}`);
    await tryCommand(server, `gamemode creative ${playerName}`);

    const base = {
      x: Math.round(grounded.pos.x),
      y: Math.round(grounded.pos.y),
      z: Math.round(grounded.pos.z),
    };
    const fastAt: Vec = { x: base.x + 4, y: base.y, z: base.z + 4 };
    const panelAt: Vec = { x: base.x + 4, y: base.y, z: base.z + 84 };

    // Both foundings on the one stage: aboard, one ship long enough for the two of them.
    await stage.lay(server, cover(foundingBox(fastAt), foundingBox(panelAt)));
    const fastFounding = await foundColonyFast(server, client, playerName,
      { origin: fastAt, residentCount: RESIDENTS, stage, withBeds: true });
    evidence.fast_founding = fastFounding.evidence;
    const fast = await dump(server, playerName, fastAt);
    evidence.fast = fast;

    await tryCommand(server, "kill @e[type=folkways_vanilla:resident]");
    await tick.sprint(server, 20);
    evidence.razed = await razeFoundingSet(server, fastAt, stage);
    await tick.sprint(server, 20);

    const panelFounding = await foundColonyWithResidents(server, client, playerName,
      { origin: panelAt, residentCount: RESIDENTS, stage });
    evidence.panel_founding = panelFounding.evidence;
    const panel = await dump(server, playerName, panelAt);
    evidence.panel = panel;

    // The panel a founded colony opens on: its own pages, and no zones tab.
    await openColonyPanelViaBook(server, client, playerName, panelFounding.standBlock, stage);
    const tabs = (await panelElements(client)).map((element) => element.id).filter(Boolean);
    expect(tabs).toContain("folkways.tab.residents");
    expect(tabs).toContain("folkways.tab.metrics");
    expect(tabs).toContain("folkways.tab.settings");
    expect(tabs).not.toContain("folkways.tab.zones");
    await screen.dismiss(client);

    substantial(fast, "task");
    substantial(panel, "panel");

    expect(fast.colony_id, "each path should mint its own colony, not read the same one")
      .not.toBe(panel.colony_id);

    const diff = compare(fast, panel);
    evidence.diff = diff;
    expect(diff, "fast and panel founding left different colony state: every key named is missing while specs that "
      + "found with foundColonyFast run - fix that path (colony-founding.ts, colony-tasks.ts), not these assertions")
      .toEqual({});
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    testInfo.attach(stage.name("founding-equivalence"),
      { body: JSON.stringify(evidence, null, 2), contentType: "application/json" });
    await pair?.teardown(testInfo);
  }
});

async function dump(server: any, playerName: string, origin: Vec): Promise<ColonyTaskValue> {
  return runColonyTask(server, DUMP, {
    player: playerName, ox: origin.x, oy: origin.y, oz: origin.z,
  });
}

function substantial(state: ColonyTaskValue, path: string) {
  const seen = () => ` (the ${path} dump read ${JSON.stringify(state)})`;

  expect(state.acts_for_colony, `after ${path} founding the player acts for no colony${seen()}`).toBe(true);
  expect(state.authorized, `after ${path} founding the colony acted for gives the player no authority${seen()}`).toBe(true);
  expect(state.registry_present, `the colony minted by ${path} founding is not in the registry${seen()}`).toBe(true);
  expect(state.roster, `the ${path} founding roster does not hold ${RESIDENTS} people${seen()}`).toBe(RESIDENTS);
  expect(state.members, `the ${path} founding member cells are not "${RESIDENTS} beds + 1 food chest"${seen()}`)
    .toHaveLength(MEMBER_CELLS);
  expect((state.claimed as string[]).length,
    `after ${path} founding no block is held for anything but storage${seen()}`)
    .toBeGreaterThan(0);

  const domains = (state.domains ?? []) as string[];
  expect(domains.length, `after ${path} founding Contributions.all() is empty - `
    + `this dump is comparing nothing${seen()}`).toBeGreaterThan(0);
  // Fear and breathing declare body urges. Front refreshes saved UI state and registers cleanup.
  const withoutPresence = ["folkways_vanilla:fear ", "folkways_vanilla:breathing ", "folkways_core:front "];
  const unsettled = domains.filter((line) => !withoutPresence.some((prefix) => line.startsWith(prefix))
    && line.includes("presence=none"));
  expect(unsettled, `after ${path} founding some domains left no presence on the colony`).toEqual([]);
  const living = domains.find((entry) => entry.startsWith("folkways_vanilla:living "));
  expect(living, `after ${path} founding the living domain has no persisted hunger entry${seen()}`)
    .toContain("hunger:");

  // These paths admit as a creative player, so recruitment leaves the settler queue untouched.
  const person = domains.find((entry) => entry.startsWith("folkways_vanilla:person "));
  expect(person, `after ${path} founding the person domain should have a presence and an empty saved tag${seen()}`)
    .toMatch(/^folkways_vanilla:person presence=(?!none )\S+ kept=\[\]$/);
  expect(state.waiting_settlers, `after ${path} founding the settler queue should be empty${seen()}`).toBe(0);
}

const IDENTITY = new Set(["colony_id", "$task", "ok"]);

function compare(fast: ColonyTaskValue, panel: ColonyTaskValue): Record<string, { fast: unknown; panel: unknown }> {
  const off: Record<string, { fast: unknown; panel: unknown }> = {};
  for (const key of [...new Set([...Object.keys(fast), ...Object.keys(panel)])].sort()) {
    if (IDENTITY.has(key)) {
      continue;
    }
    if (JSON.stringify(fast[key]) !== JSON.stringify(panel[key])) {
      off[key] = { fast: fast[key], panel: panel[key] };
    }
  }
  return off;
}

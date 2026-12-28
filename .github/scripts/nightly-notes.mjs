// Writes the nightly release notes: a download table of every loader and Minecraft version, and what each one needs.
// Fails unless the directory holds exactly the jars the table links to, so an incomplete build never replaces a nightly.
import { readdirSync } from "node:fs";

const MODS = ["core", "vanilla", "airline", "assistant", "talk"];
const ESSENTIAL = "https://repo.essential.gg/repository/maven-public/gg/essential";
// UniversalCraft names some of its builds after the first game version they support.
const fabric = universal => "Fabric Loader 0.20.1+, [Fabric API](https://modrinth.com/mod/fabric-api). On clients also "
  + `[Elementa 787](${ESSENTIAL}/elementa/787/elementa-787.jar), `
  + `[UniversalCraft 555](${ESSENTIAL}/universalcraft-${universal}-fabric/555/universalcraft-${universal}-fabric-555.jar) and `
  + "[Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin) 1.14.4+";
const LDLIB = "[LDLib2](https://modrinth.com/mod/ldlib)";
const PLATFORMS = [
  ["NeoForge", "1.21.1", `NeoForge 21.1.233+, ${LDLIB} 2.2.37+`, "Create 6.0.10–6.0.x, Sable 2.0.6"],
  ["Forge", "1.20.1", "Forge 47.4.10+, [LDLib2 2.2.46.b](https://git.tysontheember.dev/TysonTheEmber/LDLib2/releases/tag/forge-1.20.1-v2.2.46.b), Kotlin for Forge 4.13.0", "Create 6.0.8"],
  ["NeoForge", "26.1.2", `NeoForge 26.1.2.130+, ${LDLIB} 26.1.2.51+`, "—", true],
  ["Fabric", "1.20.1", fabric("1.20.1"), "Create", true],
  ["Fabric", "1.21.1", fabric("1.21"), "—", true],
  ["Fabric", "1.21.11", fabric("1.21.11"), "—", true],
  ["Fabric", "26.4.1", fabric("26.4"), "—", true],
];

const [directory, repository, commit] = process.argv.slice(2);
if (!directory || !repository || !commit) throw new Error("Usage: nightly-notes.mjs JARS OWNER/REPO COMMIT");
const short = commit.slice(0, 7);
const jar = (mod, loader, game) => {
  const [major, version] = [`folkways-${mod}-${loader.toLowerCase()}-${game}-`, `-nightly.${short}.jar`];
  const found = jars.filter(name => name.startsWith(major) && name.endsWith(version));
  if (found.length !== 1) throw new Error(`Expected one ${major}*${version}, found ${found.length}`);
  return found[0];
};
const jars = readdirSync(directory).filter(name => name.endsWith(".jar"));
const linked = new Set();
const link = (mod, loader, game) => {
  const name = jar(mod, loader, game);
  linked.add(name);
  return `[${mod}](https://github.com/${repository}/releases/download/nightly/${name})`;
};
const row = cells => `| ${cells.join(" | ")} |`;
const title = ([loader, game, , , preview]) => `${loader} ${game}${preview ? " (development)" : ""}`;

const downloads = PLATFORMS.map(target =>
  row([`**${title(target)}**`, ...MODS.map(mod => link(mod, target[0], target[1]))]));
const extra = jars.filter(name => !linked.has(name));
if (extra.length) throw new Error(`Jars outside the download table: ${extra.join(", ")}`);

console.log(`Built automatically from master at ${short} (mod version ends in \`-nightly.${short}\`). Untested pre-release.

## Downloads

${row(["Loader and Minecraft version", "Required", "Required", "Optional", "Optional", "Optional"])}
${row(Array(6).fill("---"))}
${downloads.join("\n")}

Pick one row. All Folkways jars must come from the same row and the same build. **airline** adds airports, **assistant** the colony assistant and **talk** resident conversations.

## Requirements

${row(["Loader and Minecraft version", "Install first", "Airline also needs"])}
${row(Array(3).fill("---"))}
${PLATFORMS.map(target => row([title(target), target[2], target[3]])).join("\n")}

Development builds get less testing and support fewer integrations. Keep a separate world for each Minecraft version and loader.

When upgrading, remove the old **folkways-carts**, **folkways-carving**, **folkways-chiselsandbits**, **folkways-cookery**, **folkways-create**, **folkways-epicfight**, **folkways-firearms** and **folkways-golems** jars. Core and Vanilla now provide these integrations.

Back up your world before opening it with this build. Saves from releases and earlier nightlies upgrade automatically to Folkways data version 5. Downgrades are unsupported.`);

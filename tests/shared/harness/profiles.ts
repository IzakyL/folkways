import { readFileSync } from "node:fs";
import type { Platform } from "./platform.ts";

// Logical E2E fixture names resolve to the local dependency set for each loader.
// Forge's bare config also serves minimal server tests, so the full E2E fixture is opt-in.
const forgeFixtures = new Map([
  ["", "e2e"],
  ["rts", "e2e"],
  ["cookery-native", "cookery"],
  ["carving", "chiselsandbits"],
  ["ae2", "storage_ae2"],
]);

export function forgeProfile(profile: string): string {
  return forgeFixtures.get(profile) ?? profile;
}

export function serverProfile(platform: Platform, profiles: { forge?: string; neoforge?: string }): string | undefined {
  if (platform === "forge1201") return profiles.forge;
  // The baseline already includes Create and CBC. Other targets request these fixtures explicitly.
  if (platform === "neoforge1211") return profiles.neoforge;
  return profiles.neoforge ?? profiles.forge;
}

// The build catalog lists ports only. Keep both baseline loaders eligible for their own fixtures.
const integrations: Record<string, { ports: Platform[] }> = JSON.parse(
  readFileSync(new URL("../../../gradle/integrations.json", import.meta.url), "utf8"),
);

const fabric: Platform[] = ["fabric1201", "fabric1211", "fabric12111", "fabric2641"];
const ports: Platform[] = [...fabric, "neoforge2612"];

// Checked against the loader and Minecraft version in each mod's release catalog.
// Modrinth projects: Create LNytGWDc / Xbc0uyRg, Sable T9PomCSv, EMI fRiHVvU7.
// Cookery v17FatAc and Tavern r9RZvhiJ are separate releases.
// A missing fixture alone is never evidence that an integration is unavailable.
const unavailable: {
  mod: string;
  profiles: string[];
  targets: Platform[];
}[] = [
  { mod: "kaleidoscope_cookery", profiles: ["cookery", "cookery-native", "cookery-sable"],
    targets: ["fabric12111", "fabric2641", "neoforge2612"] },
  { mod: "kaleidoscope_tavern", profiles: ["cookery-tavern"],
    targets: ports },
  { mod: "create", profiles: ["create", "rts-create", "rail-map", "cbc", "cbc-sable"],
    targets: ["fabric1211", "fabric12111", "fabric2641", "neoforge2612"] },
  { mod: "sable", profiles: ["sable", "cookery-sable", "cbc-sable"],
    targets: ["forge1201", "fabric1201", "fabric12111", "fabric2641", "neoforge2612"] },
  { mod: "emi", profiles: ["emi"], targets: ["fabric12111", "fabric2641", "neoforge2612"] },
  { mod: "colossalchests", profiles: ["storage_colossal"], targets: ["fabric1201", "fabric2641"] },
  { mod: "fxntstorage", profiles: ["storage_createStorage"], targets: ["fabric1211", "fabric12111", "fabric2641", "neoforge2612"] },
  { mod: "mekanism", profiles: ["storage_qio"], targets: ["fabric1211", "fabric12111", "fabric2641", "neoforge2612"] },
  { mod: "storagedrawers", profiles: ["storage_drawers"], targets: ["fabric2641"] },
  { mod: "functionalstorage", profiles: ["storage_functional"], targets: ["fabric12111", "fabric2641"] },
  { mod: "sophisticatedstorage", profiles: ["storage_sophisticated"], targets: ["fabric12111", "fabric2641"] },
  { mod: "sophisticatedbackpacks", profiles: ["storage_backpacks"], targets: ["fabric12111", "fabric2641"] },
  { mod: "ae2", profiles: ["ae2"], targets: ["fabric1211", "fabric12111", "fabric2641"] },
  { mod: "refinedstorage", profiles: ["rs2"], targets: ["fabric1201", "fabric12111", "fabric2641"] },
  { mod: "tacz", profiles: ["tacz", "tacz_models"], targets: ports },
  { mod: "superbwarfare", profiles: ["warfare", "warfare-rts"], targets: ports },
  { mod: "epicfight", profiles: ["epicfight", "epicfight-guest", "epicfight-acceptance"], targets: ports },
  { mod: "astikorcartsredux", profiles: ["carts"], targets: ports },
  { mod: "modulargolems", profiles: ["golems"], targets: fabric },
  { mod: "chiselsandbits", profiles: ["carving"], targets: ["fabric2641"] },
  { mod: "iris", profiles: ["iris"], targets: ["forge1201"] },
  { mod: "diorama", profiles: ["diorama"], targets: ["fabric2641"] },
  { mod: "jecharacters", profiles: ["jech", "jech5"], targets: ["fabric2641"] },
  { mod: "ftbteams", profiles: ["ftbteams"], targets: ["fabric2641"] },
  { mod: "curios", profiles: ["curios"], targets: fabric },
  { mod: "accessories", profiles: ["accessories"], targets: ["fabric12111", "fabric2641", "neoforge2612"] },
];

export function unavailableIntegration(platform: Platform, profile: string, manifest: string): string | undefined {
  const gap = unavailable.find(entry => entry.targets.includes(platform) && entry.profiles.includes(profile));
  if (!gap || integrations[gap.mod]?.ports.includes(platform)) return undefined;

  // As soon as a target declares the fixture or dependency, exercise it even if the catalog is stale.
  if (manifest.includes(`[profile.${profile}.`) || manifest.includes(`[profile.${profile}]`)
      || manifest.includes(`[mods.${gap.mod}]`)) return undefined;
  return `${profile} needs ${gap.mod}, which has no compatible release for ${platform}.`;
}

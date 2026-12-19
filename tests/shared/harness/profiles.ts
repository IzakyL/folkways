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
    targets: ["fabric1201", "fabric1211", "fabric12111", "fabric2641", "neoforge2612"] },
  { mod: "create", profiles: ["create", "rts-create", "storage_createStorage", "cbc", "cbc-sable"],
    targets: ["fabric1211", "fabric12111", "fabric2641", "neoforge2612"] },
  { mod: "sable", profiles: ["sable", "cookery-sable", "cbc-sable"],
    targets: ["forge1201", "fabric1201", "fabric12111", "fabric2641", "neoforge2612"] },
  { mod: "emi", profiles: ["emi"], targets: ["fabric12111", "fabric2641", "neoforge2612"] },
];

export function unavailableIntegration(platform: Platform, profile: string, manifest: string): string | undefined {
  const gap = unavailable.find(entry => entry.targets.includes(platform) && entry.profiles.includes(profile));
  if (!gap || integrations[gap.mod]?.ports.includes(platform)) return undefined;

  // As soon as a target declares the fixture or dependency, exercise it even if the catalog is stale.
  if (manifest.includes(`[profile.${profile}.`) || manifest.includes(`[profile.${profile}]`)
      || manifest.includes(`[mods.${gap.mod}]`)) return undefined;
  return `${profile} needs ${gap.mod}, which has no compatible release for ${platform}.`;
}

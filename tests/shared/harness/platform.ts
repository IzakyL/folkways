import { readFileSync } from "node:fs";
import { forgeProfile, unavailableIntegration } from "./profiles.ts";

// Keep game formats independent of the loader. Values come from the game's version.json.
const games = {
  "1.20.1": { java: 17, dataVersion: 3465, packFormat: 15 },
  "1.21.1": { java: 21, dataVersion: 3955, packFormat: 48 },
  "1.21.11": { java: 21, dataVersion: 4671, packFormat: 94 },
  "26.1.2": { java: 25, dataVersion: 4790, packFormat: 101 },
  "26.4.1": { java: 25, dataVersion: 5141, packFormat: 129 },
} as const;

const targets = {
  neoforge1211: { loader: "neoforge", version: "1.21.1", config: "blockwright.toml" },
  forge1201: { loader: "forge", version: "1.20.1", config: "blockwright-forge.toml" },
  fabric1201: { loader: "fabric", version: "1.20.1", config: "blockwright-fabric1201.toml" },
  fabric1211: { loader: "fabric", version: "1.21.1", config: "blockwright-fabric1211.toml" },
  fabric12111: { loader: "fabric", version: "1.21.11", config: "blockwright-fabric12111.toml" },
  neoforge2612: { loader: "neoforge", version: "26.1.2", config: "blockwright-neoforge2612.toml" },
  fabric2641: { loader: "fabric", version: "26.4.1", config: "blockwright-fabric2641.toml" },
} as const;

export type Platform = keyof typeof targets;
export const PLATFORMS = Object.keys(targets) as Platform[];

// Playwright passes the setup project's environment to its dependents before loading spec modules.
// Collection runs once for all projects, so test names and ordering must be platform independent.
export function platform(): Platform {
  const name = process.env.FW_PLATFORM ?? "neoforge1211";
  const selected = PLATFORMS.find(target => target === name);
  if (!selected) throw new Error(`Unknown FW_PLATFORM: ${name}`);
  return selected;
}

export function target() {
  return targets[platform()];
}

export function gameVersion() {
  return games[target().version];
}

export function isForge(): boolean {
  return target().loader === "forge";
}

export function is1201(): boolean {
  return target().version === "1.20.1";
}

export function usesValueInput(): boolean {
  return target().version !== "1.21.1" && !is1201();
}

export function platformConfig(config = "blockwright.toml"): string {
  const [file, profile = "", extra] = config.split("#");
  if (extra !== undefined) throw new Error(`Invalid Blockwright config: ${config}`);
  if (file !== "blockwright.toml") return config;
  const mapped = isForge() ? forgeProfile(profile) : profile;
  return mapped ? `${target().config}#${mapped}` : target().config;
}

// Check the resolved manifest so custom configurations and the default game always reach Blockwright.
export function unavailableProfile(config: string): string | undefined {
  const [file, profile, extra] = config.split("#");
  if (file !== target().config || !profile || extra !== undefined) return undefined;
  return unavailableIntegration(platform(), profile, readFileSync(file, "utf8"));
}

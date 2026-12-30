import { readFileSync } from "node:fs";
import { forgeProfile, unavailableIntegration } from "./profiles.ts";
import catalog from "../../../gradle/platforms.json" with { type: "json" };

export const { targets } = catalog;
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
  const selected = targets[platform()];
  const { loader } = selected;
  if (loader !== "fabric" && loader !== "forge" && loader !== "neoforge") {
    throw new Error(`Unknown loader: ${loader}`);
  }
  return { ...selected, loader } as const;
}

export function gameVersion() {
  return catalog.games[target().version as keyof typeof catalog.games];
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

import { forgeProfile } from "./profiles.ts";

export const PLATFORMS = ["neoforge1211", "forge1201"] as const;
export type Platform = typeof PLATFORMS[number];

// Playwright passes the setup project's environment to its dependents before loading spec modules.
// Collection runs once for both projects, so test names and ordering must be platform independent.
export function platform(): Platform {
  const name = process.env.FW_PLATFORM ?? "neoforge1211";
  if (name === "neoforge1211" || name === "forge1201") return name;
  throw new Error(`Unknown FW_PLATFORM: ${name}`);
}

export function isForge(): boolean {
  return platform() === "forge1201";
}

export function platformConfig(config = "blockwright.toml"): string {
  const [file, profile = ""] = config.split("#");
  if (!isForge() || file !== "blockwright.toml") return config;
  const mapped = forgeProfile(profile);
  return mapped ? `blockwright-forge.toml#${mapped}` : "blockwright-forge.toml";
}

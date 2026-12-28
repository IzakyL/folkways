import { randomUUID } from "node:crypto";
import path from "node:path";
import { BlockwrightDriver, type BlockwrightInstance, type InstanceLaunchOptions } from "@izakyl/blockwright-client";
import { minecraft, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { test } from "@playwright/test";
import { serverProfile } from "./profiles";
import { REPO_ROOT } from "./out-paths";
import { isForge, platform, target, unavailableProfile } from "./platform";

// The published NeoForge driver predates both multi-loader launches and asynchronous driver shutdown.
interface ServerDriver {
  launchNeoForge: BlockwrightDriver["launchNeoForge"];
  launch?(role: "server", options: InstanceLaunchOptions & { loader: "forge" | "fabric" }): Promise<BlockwrightInstance>;
  closeAsync?(): Promise<void>;
  close(): void;
}

function startDriver(profile: string | undefined): ServerDriver {
  // Only Refabricated needs Java 21 on Fabric 1.20.1. The driver inherits PATH at spawn.
  if (platform() !== "fabric1201" || profile !== "storage_createStorage") {
    return new BlockwrightDriver({ cwd: REPO_ROOT });
  }
  const home = process.env.JAVA21_HOME;
  if (!home) throw new Error("Set JAVA21_HOME to run Create: Storage Refabricated.");
  const previous = process.env.PATH;
  try {
    process.env.PATH = path.join(home, "bin") + path.delimiter + (previous ?? "");
    return new BlockwrightDriver({ cwd: REPO_ROOT });
  } finally {
    if (previous === undefined) delete process.env.PATH;
    else process.env.PATH = previous;
  }
}

/** Dedicated tests use the bare server configuration unless their integration needs extra mods. */
export async function withServer(
  name: string,
  profiles: { forge?: string; neoforge?: string },
  run: (server: MinecraftServer) => Promise<void>,
): Promise<void> {
  const project = test.info().project.name;
  if (project !== platform()) {
    throw new Error(`Expected ${project} worker, got ${platform()}. Run with Playwright project dependencies enabled.`);
  }
  const profile = serverProfile(platform(), profiles);
  const { loader, config: file } = target();
  const config = file + (profile ? "#" + profile : "");
  const reason = unavailableProfile(config);
  if (reason) test.skip(true, reason);
  const options = { config, instance: `${platform()}-${name}-${randomUUID()}` };
  const driver = startDriver(profile);
  try {
    let game: BlockwrightInstance;
    if (loader !== "neoforge") {
      if (!driver.launch) throw new Error(`${loader} needs a Blockwright SDK with driver.launch`);
      game = await driver.launch("server", { ...options, loader, agentMod: isForge() ? process.env.FORGE_AGENT : undefined });
    } else {
      game = await driver.launchNeoForge("server", options);
    }
    try {
      await game.waitForReady({ timeoutMs: 180_000 });
      await run(minecraft.server(game));
    } finally {
      await game.close();
    }
  } finally {
    if (driver.closeAsync) await driver.closeAsync();
    else driver.close();
  }
}

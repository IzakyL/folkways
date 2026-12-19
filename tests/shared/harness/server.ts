import { randomUUID } from "node:crypto";
import { BlockwrightDriver, type BlockwrightInstance, type InstanceLaunchOptions } from "@izakyl/blockwright-client";
import { minecraft, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { test } from "@playwright/test";
import { REPO_ROOT } from "./out-paths";
import { isForge, platform } from "./platform";

// The published NeoForge driver predates both multi-loader launches and asynchronous driver shutdown.
interface ServerDriver {
  launchNeoForge: BlockwrightDriver["launchNeoForge"];
  launch?(role: "server", options: InstanceLaunchOptions & { loader: "forge" }): Promise<BlockwrightInstance>;
  closeAsync?(): Promise<void>;
  close(): void;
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
  const profile = isForge() ? profiles.forge : profiles.neoforge;
  const config = (isForge() ? "blockwright-forge.toml" : "blockwright.toml") + (profile ? "#" + profile : "");
  const options = { config, instance: `${platform()}-${name}-${randomUUID()}` };
  const driver: ServerDriver = new BlockwrightDriver({ cwd: REPO_ROOT });
  try {
    let game: BlockwrightInstance;
    if (isForge()) {
      if (!driver.launch) throw new Error("Forge needs a Blockwright SDK with driver.launch");
      game = await driver.launch("server", { ...options, loader: "forge", agentMod: process.env.FORGE_AGENT });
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

import { crashAwareRetry, type BlockwrightDriver, type BlockwrightInstance, type InstanceLaunchOptions } from "@izakyl/blockwright-client";
import { ldlib2Adapter } from "../../ldlib2";
import { launchGame, ui, type Game, type MinecraftClient, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { attachFailureEvidence } from "@izakyl/blockwright-test";
import type { UiHost } from "@izakyl/blockwright-ui";
import { test, type TestInfo } from "@playwright/test";
import { REPO_ROOT } from "./out-paths";
import { isForge, platform, platformConfig, PLATFORMS, target } from "./platform";
import { unsupportedForgeProfile } from "./profiles";
import { isSeeded } from "./mod-settings";

export interface SnapshotPos {
  x: number;
  y: number;
  z: number;
}

export interface SnapshotTargets {
  containers?: Array<SnapshotPos | undefined>;
  entityTypes?: string[];
}

export interface PairOptions {
  config?: string;
  server: InstanceLaunchOptions;
  client: InstanceLaunchOptions;
  readyTimeoutMs?: { server?: number; client?: number };
  snapshot?: SnapshotTargets | (() => SnapshotTargets);
}

export interface E2EPair {
  server: MinecraftServer;
  client: MinecraftClient;
  game: Game;
  /** Vanilla screens plus LDLib2 panels; failure evidence reads the open screen through it. */
  ui: UiHost<MinecraftClient, ui.Probe>;
  failing(error: unknown): void;
  teardown(testInfo?: TestInfo): Promise<void>;
}

const LAUNCH_RETRY = crashAwareRetry(2);

function instanceOptions(options: InstanceLaunchOptions): InstanceLaunchOptions {
  const instance = isSeeded(options.instance) ? { reuseInstanceDir: true, ...options } : options;
  return options.config ? { ...instance, config: platformConfig(options.config) } : instance;
}

// The published NeoForge SDK predates driver.launch. Use that SDK's client path on NeoForge.
interface ClientDriver {
  launchNeoForge: BlockwrightDriver["launchNeoForge"];
  launch?(role: "client", options: InstanceLaunchOptions & { loader: "forge" | "fabric" }): Promise<BlockwrightInstance>;
}

export function launchClient(driver: ClientDriver, options: InstanceLaunchOptions): Promise<BlockwrightInstance> {
  const { loader } = target();
  const config = platformConfig(options.config);
  if (loader === "neoforge") return driver.launchNeoForge("client", { ...options, config });
  if (!driver.launch) throw new Error(`${loader} needs a Blockwright SDK with driver.launch`);
  return driver.launch("client", { ...options, loader, config });
}

export async function launchPair(options: PairOptions): Promise<E2EPair> {
  if (process.env.TEST_WORKER_INDEX !== undefined) {
    const project = test.info().project.name;
    if (PLATFORMS.some(name => name === project) && project !== platform()) {
      throw new Error(`Expected ${project} worker, got ${platform()}. Run with Playwright project dependencies enabled.`);
    }
  }
  if (isForge()) {
    const [file, profile = ""] = (options.config ?? "blockwright.toml").split("#");
    const reason = file === "blockwright.toml" && unsupportedForgeProfile(profile);
    if (reason) test.skip(true, reason);
  }
  const { loader } = target();
  const game = await launchGame({
    cwd: REPO_ROOT,
    ...(loader === "neoforge" ? {} : { loader }),
    config: platformConfig(options.config),
    server: instanceOptions(options.server),
    client: instanceOptions(options.client),
    readyTimeoutMs: options.readyTimeoutMs,
    retry: LAUNCH_RETRY,
  });
  const host = ui.host([ldlib2Adapter]);

  let done = false;
  let failure: unknown;
  return {
    server: game.server,
    client: game.client,
    game,
    ui: host,
    failing(error: unknown) {
      failure = error;
    },
    async teardown(testInfo?: TestInfo) {
      if (done) {
        return;
      }
      done = true;
      try {
        if (testInfo) {
          let targets: SnapshotTargets | undefined;
          try {
            targets = typeof options.snapshot === "function" ? options.snapshot() : options.snapshot;
          } catch (error) {
            await testInfo.attach("failure-snapshot-targets-error.txt", {
              body: String(error), contentType: "text/plain",
            });
          }
          await attachFailureEvidence(testInfo, game, {
            ...(failure === undefined ? {} : { error: failure }),
            ui: host,
            containers: targets?.containers ?? [],
            entityTypes: targets?.entityTypes ?? [],
          });
        }
      } finally {
        await game.close();
      }
    },
  };
}

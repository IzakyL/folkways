// Resolve both SDKs from one build while the Forge driver is only available in a sibling checkout.
import { createRequire } from "node:module";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";

const root = process.env.BLOCKWRIGHT_ROOT;
const sdk = createRequire(root ? resolve(root, "package.json") : import.meta.url);
const load = name => import(pathToFileURL(sdk.resolve("@izakyl/blockwright-" + name)));
export const { BlockwrightDriver, launchPair } = await load("client");
export const { defineTask, input, javaTask, minecraft, player, screen, tick, world } = await load("minecraft");
if (!BlockwrightDriver.prototype.launch) {
  throw new Error("Set BLOCKWRIGHT_ROOT to a Blockwright development build with Forge support.");
}

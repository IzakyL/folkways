// Keep a development SDK local to this worktree even when node_modules points to the main checkout.
// A second Playwright installation would break test discovery, so resolve peers from Folkways.
import { cpSync, existsSync, mkdirSync, mkdtempSync, readFileSync, renameSync, rmSync } from "node:fs";
import { join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = process.env.BLOCKWRIGHT_ROOT;
if (!root) throw new Error("Set BLOCKWRIGHT_ROOT to a built Blockwright checkout.");
const modules = fileURLToPath(new URL("../node_modules/", import.meta.url));
const target = join(modules, "@izakyl");
const marker = ".folkways-development-sdk";
if (existsSync(target) && !existsSync(join(target, marker))) {
  throw new Error(`Refusing to replace unmanaged packages in ${target}`);
}
mkdirSync(modules, { recursive: true });
const stage = mkdtempSync(join(modules, ".sdk-"));
try {
  const { devDependencies } = JSON.parse(readFileSync(new URL("../../package.json", import.meta.url), "utf8"));
  for (const dependency of Object.keys(devDependencies)) {
    if (!dependency.startsWith("@izakyl/blockwright-")) continue;
    const name = dependency.split("/")[1];
    const source = resolve(root, "packages", name);
    for (const entry of ["package.json", "dist", "java"]) {
      if (existsSync(join(source, entry))) cpSync(join(source, entry), join(stage, name, entry), { recursive: true });
    }
  }
  // The SDK keeps its Java in layers; this lists the platforms they cover.
  const layers = join(stage, "blockwright-minecraft", "java", "layers.json");
  if (!existsSync(layers) || !JSON.parse(readFileSync(layers, "utf8")).platforms["forge-1.20.1"]) {
    throw new Error("This SDK does not include Forge 1.20.1.");
  }
  mkdirSync(join(stage, marker));
  if (existsSync(target)) rmSync(target, { recursive: true });
  renameSync(stage, target);
} finally {
  rmSync(stage, { recursive: true, force: true });
}

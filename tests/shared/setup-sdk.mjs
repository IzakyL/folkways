// Keep a development SDK local to this worktree even when node_modules points to the main checkout.
// A second Playwright installation would break test discovery, so resolve peers from Folkways.
import { cpSync, existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, renameSync, rmSync } from "node:fs";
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
    const javaRoots = readdirSync(source, { withFileTypes: true })
      .filter(entry => entry.isDirectory() && (entry.name === "java" || entry.name.startsWith("java-")))
      .map(entry => entry.name);
    for (const entry of ["package.json", "dist", ...javaRoots]) {
      cpSync(join(source, entry), join(stage, name, entry), { recursive: true });
    }
  }
  if (!existsSync(join(stage, "blockwright-minecraft", "java-forge-1.20.1"))) {
    throw new Error("This SDK does not include Forge 1.20.1.");
  }
  mkdirSync(join(stage, marker));
  if (existsSync(target)) rmSync(target, { recursive: true });
  renameSync(stage, target);
} finally {
  rmSync(stage, { recursive: true, force: true });
}

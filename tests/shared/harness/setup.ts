import { execSync } from "node:child_process";
import path from "node:path";
import type { Platform } from "./platform";
import { REPO_ROOT } from "./out-paths";

/** Typechecks a suite (its directory under tests/, holding a tsconfig.json) before anything launches. */
export function checkSpecTypes(suite: string) {
  const project = `tests/${suite}`;
  try {
    execSync(`npx --no-install tsc -p ${project}`, { cwd: REPO_ROOT, stdio: "pipe" });
  } catch (error: any) {
    const output = String(error?.stdout ?? "") + String(error?.stderr ?? "");
    throw new Error(
      `\n[spec typecheck] ${project} fails typecheck; refusing to run (so a type error does not burn a Minecraft launch).\n` +
        output.split("\n").slice(0, 20).join("\n") +
        `\n  -> fix and rerun; to check on its own:  npx tsc -p ${project}\n`,
    );
  }
}

export function buildMod(target: Platform = "neoforge1211") {
  const wrapper = process.platform === "win32" ? "gradlew.bat" : "gradlew";
  const offline = process.env.FOLKWAYS_GRADLE_OFFLINE === "1" ? "--offline " : "";
  const wrapperDir = target.startsWith("fabric") ? "mods/loader/fabric" : target === "neoforge2612" ? "mods/neoforge2612" : "";
  const gradle = `.${path.sep}${path.join(wrapperDir, wrapper)}`;
  const task = target === "neoforge1211" ? "build -x test" : `-p mods/${target} collectJars`;
  const home = wrapperDir ? process.env.JAVA25_HOME : process.env.JAVA21_HOME;
  execSync(`${gradle} ${offline}--max-workers=1 ${task}`, {
    cwd: REPO_ROOT, stdio: "inherit", env: home ? { ...process.env, JAVA_HOME: home } : process.env,
  });
}

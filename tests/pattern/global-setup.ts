import { rmSync } from "node:fs";
import { outAbs, ensureOut } from "../shared/harness/out-paths";
import { buildMod, checkSpecTypes } from "../shared/harness/setup";
import { writeTakesIndex } from "../shared/capture/takes-index";

export default function globalSetup() {
  if (process.env.FOLKWAYS_PATTERN_KEEP_TAKES !== "1") {
    rmSync(outAbs("pattern", "takes"), { recursive: true, force: true });
  }
  ensureOut("pattern");
  checkSpecTypes("pattern");
  buildMod();
  return () => writeTakesIndex("pattern");
}

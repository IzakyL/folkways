import assert from "node:assert/strict";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { test } from "node:test";
import ts from "typescript";

test("TypeScript helpers used by multiple suites live outside the suites", () => {
  const root = path.resolve("tests");
  const suites = readdirSync(root).filter(name => existsSync(path.join(root, name, "tsconfig.json")));
  const violations: string[] = [];
  for (const folder of [...suites, "shared", "ldlib2", "platforms"]) {
    const dir = path.join(root, folder);
    for (const file of readdirSync(dir, { encoding: "utf8", recursive: true })) {
      if (!file.endsWith(".ts")) continue;
      const source = path.join(dir, file);
      const { importedFiles } = ts.preProcessFile(readFileSync(source, "utf8"));
      for (const { fileName } of importedFiles) {
        if (!fileName.startsWith(".")) continue;
        const target = path.resolve(path.dirname(source), fileName);
        const [owner] = path.relative(root, target).split(path.sep);
        if (owner !== folder && suites.includes(owner)) {
          violations.push(`${path.relative(root, source)} imports ${fileName}`);
        }
      }
    }
  }
  assert.deepEqual(violations, []);
});

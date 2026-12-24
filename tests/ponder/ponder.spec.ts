import { expect, test } from "@playwright/test";
import { input } from "@izakyl/blockwright-minecraft";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { VisualRun } from "../shared/capture/visual-kit";
import {
  OPEN_PONDER, PONDER_DINING, PONDER_FOLDERS, READ_PONDER, SET_GUI_SCALE, ponderCatalog, setVisualLanguage,
} from "../shared/capture/ponder";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { outPath, tracePath } from "../shared/harness/out-paths";
import { frames } from "../shared/harness/bw-helpers";
import { newRunId } from "../shared/harness/run-id";

test.describe.configure({ mode: "parallel" });

// PONDER_SCENES=housing,tavern records only those lessons, in whichever captures have them.
const only = process.env.PONDER_SCENES?.split(",").map(name => name.trim()).filter(Boolean);

// Discover at runtime: optional integrations can add lessons to any folder.
for (const capture of [
  { profile: "base", locale: "en_us", scale: 2 },
  { profile: "cookery-tavern", locale: "en_us", scale: 2 },
  { profile: "base", locale: "zh_cn", scale: 2 },
  { profile: "base", locale: "en_us", scale: 3 },
]) test(`ponder ${capture.profile} ${capture.locale} scale ${capture.scale}`, async ({}, testInfo) => {
  test.setTimeout(90 * 60_000);
  const { profile, locale, scale } = capture;
  const scope = `ponder-${profile}-${locale}-scale-${scale}`;
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({ config: profile === "base" ? "blockwright.toml" : `blockwright.toml#${profile}`,
      server: { trace: tracePath("ponder", `${scope}-server`), instance: seededOffThreadServer(`${scope}-server-${runId}`) },
      client: { trace: tracePath("ponder", `${scope}-client`), instance: `${scope}-client-${runId}` } });
    const { server, client } = pair;
    await waitForGroundedPlayer(server);
    await setVisualLanguage(client, locale);
    await client.run(SET_GUI_SCALE, { scale });
    const folders = await client.run(PONDER_FOLDERS);
    const dining = profile !== "base";
    expect(folders.flatMap(folder => folder.scenes).includes("folkways_vanilla:dining")).toBe(dining);
    expect(await client.run(PONDER_DINING)).toEqual({ lesson: dining, indexed: dining, playback: dining });
    const scenes = folders.flatMap(folder => folder.scenes.filter(id =>
      profile === "base" || folder.id === "folkways_vanilla:cookery" || id === "folkways_vanilla:dining"));
    expect(scenes.length).toBeGreaterThan(0);
    if (profile !== "base") {
      expect(scenes).toEqual(expect.arrayContaining(["folkways_vanilla:tavern", "folkways_vanilla:cookery_pots", "folkways_vanilla:dining"]));
    }
    const selected = scenes.filter(id => scale === 3 ? id === "folkways_vanilla:farming"
      : locale === "zh_cn" ? ["folkways_core:book_search", "folkways_vanilla:housing", "folkways_vanilla:dining", "folkways_vanilla:household"].includes(id) : true)
      .filter(id => !only || only.includes(id.split(":")[1]));
    test.skip(only !== undefined && selected.length === 0, `none of ${process.env.PONDER_SCENES} in this capture`);
    expect(selected.length).toBeGreaterThan(0);
    if (locale === "zh_cn" && !only) {
      expect(selected).toEqual(expect.arrayContaining(["folkways_vanilla:housing", "folkways_vanilla:household"]));
    }
    // Preflight the named entry points before spending time on clips. Ponder screens share context;
    // opening another lesson must reset the old screen instead of retaining its active scene.
    for (const id of selected) {
      await client.run(OPEN_PONDER, { id });
      await frames(client, 5);
      expect((await client.run(READ_PONDER, { seek: -1 })).id).toBe(id);
    }
    const english = ponderCatalog("en_us");
    const translated = ponderCatalog(locale);
    const lessons: Array<{ run: VisualRun; id: string; name: string; total: number; shots: string[] }> = [];
    for (const id of selected) {
      const [namespace, name] = id.split(":");
      const run = new VisualRun(`${scope}-${name}`, outPath("ponder", "takes"));
      run.note("declared_folders", folders);
      await client.run(OPEN_PONDER, { id });
      await frames(client, 30);
      const scene = await client.run(READ_PONDER, { seek: -1 });
      expect(scene.id).toBe(id);
      expect(scene.keyframes.length).toBeGreaterThan(0);
      await input.move(client, { x: 0, y: 0 });
      const keyframes = [];
      for (const [index, time] of scene.keyframes.entries()) {
        await client.run(READ_PONDER, { seek: Math.min(time + 35, scene.total - 1) });
        await frames(client, 5);
        const shown = await client.run(READ_PONDER, { seek: -1 });
        expect(shown.id).toBe(id);
        expect(shown.text.join("\n")).not.toMatch(/Format error|folkways(?:_\w+)?\.ponder\./);
        const textKeys = Object.keys(translated).filter(key => key.startsWith(`${namespace}.ponder.${name}.text_`)
          && typeof english[key] === "string" && shown.text.includes(translated[key].replaceAll("%%", "%")));
        expect(shown.text.length, `${id} keyframe ${index + 1} must show its text`).toBeGreaterThan(0);
        expect(textKeys.length, `${id} keyframe ${index + 1} needs matching English text`).toBeGreaterThan(0);
        const filename = `${String(index + 1).padStart(2, "0")}-keyframe`;
        const frame = { keyframe: index + 1, time, capturedTime: shown.time, text: shown.text,
          english: textKeys.map(key => english[key].replaceAll("%%", "%")), textKeys };
        keyframes.push(frame);
        await run.shot(client, filename, { subject: frame.english.join("\n"),
          worldState: frame, hard: true });
        run.note("frames", keyframes);
      }
      lessons.push({ run, id, name, total: scene.total, shots: keyframes.map(frame =>
        `${String(frame.keyframe).padStart(2, "0")}-keyframe`) });
    }
    // Check every caption before starting the real-time recordings.
    for (const { run, id, name, total, shots } of lessons) {
      await run.clip(client, server, name, {
        subject: `Ponder ${id}: the complete lesson (${locale}, GUI scale ${scale})`,
        worldState: { id, locale, scale, total }, seconds: Math.max(75, total / 20 + 3), fps: 20,
        during: async () => {
          await client.run(OPEN_PONDER, { id });
          await frames(client, 5);
          expect((await client.run(READ_PONDER, { seek: -1 })).id).toBe(id);
        },
      });
      run.expectTaken([name, ...shots]);
    }
  } catch (error) {
    pair?.failing(error); throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

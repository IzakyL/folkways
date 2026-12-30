import { expect, test } from "@playwright/test";
import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";
import { frames } from "../../shared/harness/bw-helpers";
import { launchPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";

// The optional hook returns false when binding fails. Checking the result alone
// outside a shadow pass would therefore let an incompatible Iris API go unnoticed.
const SHADOW_PASS = defineTask<void, { bound: boolean; actual: boolean; expected: boolean }>({
  name: "folkways.iris.shadow-pass", side: "client",
  source: javaTask({ imports: [
    "io.github.izakyl.folkways.core.front.client.ShadowPass",
    "net.irisshaders.iris.api.v0.IrisApi",
  ], body: `
var binding = ShadowPass.class.getDeclaredField("RENDERING_SHADOWS");
binding.setAccessible(true);
return Map.of("bound", binding.get(null) != null, "actual", ShadowPass.active(),
  "expected", IrisApi.getInstance().isRenderingShadowPass());
` }),
});

test("world overlays bind to the installed Iris shadow pass API", async ({}, testInfo) => {
  const run = newRunId();
  const pair = await launchPair({
    config: "blockwright.toml#iris",
    server: { instance: `iris-server-${run}` },
    client: { instance: `iris-client-${run}` },
  });
  try {
    await frames(pair.client, 5);
    const result = await pair.client.run(SHADOW_PASS);
    expect(result.bound).toBe(true);
    expect(result.actual).toBe(result.expected);
  } catch (error) {
    pair.failing(error);
    throw error;
  } finally {
    await pair.teardown(testInfo);
  }
});

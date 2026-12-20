import type { MinecraftClient } from "@izakyl/blockwright-minecraft";
import { clickElement } from "../../ldlib2";
import { frames } from "../harness/bw-helpers";

export function editorPress(client: MinecraftClient, prefix = "") {
  return async (key: string, menu?: "file" | "edit" | "view") => {
    if (menu) {
      await clickElement(client, { id: "folkways.editor.menu." + menu });
      await frames(client, 4);
    }
    await clickElement(client, { id: prefix + key }, { scrollIntoView: true });
    await frames(client, 4);
  };
}

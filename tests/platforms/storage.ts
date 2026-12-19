import { is1201, target } from "../shared/harness/platform.ts";

/** Mark two otherwise identical lots of goods with distinct custom data. */
export function tagLot(stack: string, lot: number): string {
  return is1201()
    ? `${stack}.getOrCreateTag().putInt("lot", ${lot})`
    : `net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
    ${stack}, tag -> tag.putInt("lot", ${lot}))`;
}

export const sameStack = is1201() ? "ItemStack.isSameItemSameTags" : "ItemStack.isSameItemSameComponents";

// Tom's Storage 1.7 uses the same prefix on both 1.20.1 loaders.
export const tomsPrefix = is1201() ? "ts." : "";

export const createStorageBlocks = target().loader === "fabric"
  ? ["fxntstorage_refabricated:andesite_storage_box", "fxntstorage_refabricated:simple_storage_box"]
  : ["fxntstorage:andesite_storage_box"];

export const functionalDrawer = target().loader === "fabric"
  ? "functionalstorage:oak_drawer_2"
  : "functionalstorage:oak_2";

export const ae2Chest = target().version.startsWith("26.") ? "ae2:me_chest" : "ae2:chest";

// AE2 15 takes a recovery flag in addition to the encoded pattern stack and level.
export const decodePattern = is1201()
  ? "ColonyPattern.DECODER.decodePattern(original.getDefinition().toStack(), level, false)"
  : "ColonyPattern.DECODER.decodePattern(original.getDefinition().toStack(), level)";

export const qio = is1201() ? {
  frequency: 'new Frequency.FrequencyIdentity("warehouse", true)',
  owner: "tile.setOwnerUUID(owner)",
} : {
  frequency: 'new Frequency.FrequencyIdentity("warehouse", mekanism.api.security.SecurityMode.PUBLIC, owner)',
  owner: "tile.getSecurity().setOwnerUUID(owner)",
};

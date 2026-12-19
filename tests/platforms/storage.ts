import { is1201, isForge } from "../shared/harness/platform.ts";

/** Mark two otherwise identical lots of goods with distinct custom data. */
export function tagLot(stack: string, lot: number): string {
  return is1201()
    ? `${stack}.getOrCreateTag().putInt("lot", ${lot})`
    : `net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
    ${stack}, tag -> tag.putInt("lot", ${lot}))`;
}

export const sameStack = is1201() ? "ItemStack.isSameItemSameTags" : "ItemStack.isSameItemSameComponents";

// AE2 15 takes a recovery flag in addition to the encoded pattern stack and level.
export const decodePattern = isForge()
  ? "ColonyPattern.DECODER.decodePattern(original.getDefinition().toStack(), level, false)"
  : "ColonyPattern.DECODER.decodePattern(original.getDefinition().toStack(), level)";

export const qio = isForge() ? {
  frequency: 'new Frequency.FrequencyIdentity("warehouse", true)',
  owner: "tile.setOwnerUUID(owner)",
} : {
  frequency: 'new Frequency.FrequencyIdentity("warehouse", mekanism.api.security.SecurityMode.PUBLIC, owner)',
  owner: "tile.getSecurity().setOwnerUUID(owner)",
};

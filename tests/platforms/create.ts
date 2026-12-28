import { is1201, platform } from "../shared/harness/platform.ts";

/** Whether this platform has a Create release, whose seats are the only seat blocks a post can stand at. */
export function hasSeatBlocks() {
  return ["neoforge1211", "forge1201", "fabric1201"].includes(platform());
}

export function trainSchedule(data: string) {
  return is1201()
    ? `create:schedule{Schedule:{${data}}}`
    : `create:schedule[create:train_schedule={${data}}]`;
}

export function heldSchedulePath() {
  return is1201() ? "SelectedItem.tag.Schedule" : 'SelectedItem.components."create:train_schedule"';
}

// Create serializes conductor seats with Minecraft's BlockPos codec.
export function conductorSeatPos(seats: unknown) {
  if (!Array.isArray(seats)) return undefined;
  for (const seat of seats) {
    const pos = seat?.Pos;
    const coordinates = Array.isArray(pos) ? pos : [pos?.X, pos?.Y, pos?.Z];
    if (coordinates.length === 3 && coordinates.every(Number.isInteger)) {
      const [x, y, z] = coordinates;
      return { x, y, z };
    }
  }
  return undefined;
}

const intArrayOf = (uuid: string) => {
  const hex = uuid.replace(/-/g, "");
  return `[I;${[0, 8, 16, 24].map((i) => (parseInt(hex.slice(i, i + 8), 16) | 0)).join(",")}]`;
};

// TrackTargetingBehaviour reads a relative BlockPos via NbtUtils, which used a compound in 1.20.1.
export function trackSignal(dx: number, dz: number, positive: boolean) {
  const target = is1201() ? `{X:${dx},Y:0,Z:${dz}}` : `[I;${dx},0,${dz}]`;
  const id = intArrayOf(crypto.randomUUID());
  return `create:track_signal{TargetTrack:${target},TargetDirection:${positive ? 1 : 0}b,Ortho:0b,Id:${id}}`;
}

type Vec = { x: number; y: number; z: number };

export const SCHEMATIC_ITEM = "create:schematic";

export function deployedSchematic(name: string, owner: string, anchor: Vec, bounds: Vec) {
  if (is1201()) {
    // Create writes the anchor with NbtUtils and the bounds as a list of three IntTags.
    return (
      `${SCHEMATIC_ITEM}{File:${JSON.stringify(name)},Owner:${JSON.stringify(owner)},Deployed:1b,` +
      `Anchor:{X:${anchor.x},Y:${anchor.y},Z:${anchor.z}},Bounds:[${bounds.x},${bounds.y},${bounds.z}],` +
      'Rotation:"NONE",Mirror:"NONE"}'
    );
  }
  return (
    `${SCHEMATIC_ITEM}[create:schematic_file="${name}",create:schematic_owner="${owner}",` +
    `create:schematic_deployed=true,create:schematic_anchor=[I;${anchor.x},${anchor.y},${anchor.z}],` +
    `create:schematic_bounds=[I;${bounds.x},${bounds.y},${bounds.z}],` +
    `create:schematic_rotation="none",create:schematic_mirror="none"]`
  );
}

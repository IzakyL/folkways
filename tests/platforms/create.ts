import { is1201 } from "../shared/harness/platform.ts";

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

export type Box = { minX: number; maxX: number; minZ: number; maxZ: number };

export type Survey = {
  minX: number; minZ: number; width: number; depth: number;
  ground: number[]; water: number[]; cover: number[]; sea: number;
};

export type Relief = {
  minX: number; minZ: number; step: number; width: number; depth: number; sea: number;
  height: number[]; kind: number[];
};

export class Lie {
  readonly r: Relief;
  constructor(r: Relief) { this.r = r; }
  private at(i: number, j: number) {
    const ci = Math.max(0, Math.min(this.r.width - 1, i)), cj = Math.max(0, Math.min(this.r.depth - 1, j));
    return ci * this.r.depth + cj;
  }
  inside(x: number, z: number) {
    const i = (x - this.r.minX) / this.r.step, j = (z - this.r.minZ) / this.r.step;
    return i >= 0 && j >= 0 && i <= this.r.width - 1 && j <= this.r.depth - 1;
  }
  /** The ground, interpolated between the grid's samples. */
  height(x: number, z: number) {
    const fi = (x - this.r.minX) / this.r.step, fj = (z - this.r.minZ) / this.r.step;
    const i = Math.floor(fi), j = Math.floor(fj), u = fi - i, v = fj - j;
    const h = (a: number, b: number) => this.r.height[this.at(a, b)];
    return (h(i, j) * (1 - u) + h(i + 1, j) * u) * (1 - v) + (h(i, j + 1) * (1 - u) + h(i + 1, j + 1) * u) * v;
  }
  kind(x: number, z: number) {
    return this.r.kind[this.at(Math.round((x - this.r.minX) / this.r.step), Math.round((z - this.r.minZ) / this.r.step))];
  }
  wet(x: number, z: number) { return this.kind(x, z) === 1; }
  /** Every grid sample inside a box. */
  samples(b: Box) {
    const out: Array<{ h: number; kind: number }> = [];
    const along = (lo: number, hi: number) => {
      const n = Math.floor((hi - lo) / this.r.step), from = (lo + hi) / 2 - (n * this.r.step) / 2;
      return Array.from({ length: n + 1 }, (_, i) => Math.round(from + i * this.r.step));
    };
    for (const x of along(b.minX, b.maxX)) for (const z of along(b.minZ, b.maxZ)) {
      if (!this.inside(x, z)) continue;
      out.push({ h: this.r.height[this.at(Math.round((x - this.r.minX) / this.r.step), Math.round((z - this.r.minZ) / this.r.step))], kind: this.kind(x, z) });
    }
    return out;
  }
}

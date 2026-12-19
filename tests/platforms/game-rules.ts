import { usesValueInput } from "../shared/harness/platform.ts";

// Minecraft 1.21.11 moved game rules into a registry and renamed the boolean rules.
const names = usesValueInput() ? {
  mobs: "minecraft:spawn_mobs",
  time: "minecraft:advance_time",
  weather: "minecraft:advance_weather",
  ticks: "minecraft:random_tick_speed",
} : {
  mobs: "doMobSpawning",
  time: "doDaylightCycle",
  weather: "doWeatherCycle",
  ticks: "randomTickSpeed",
};

export const rules = {
  noMobSpawning: `gamerule ${names.mobs} false`,
  fixedTime: `gamerule ${names.time} false`,
  fixedWeather: `gamerule ${names.weather} false`,
  randomTickSpeed: (speed: number) => `gamerule ${names.ticks} ${speed}`,
};

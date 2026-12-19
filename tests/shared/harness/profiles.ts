// Logical E2E fixture names resolve to the local dependency set for each loader.
// Forge's bare config also serves minimal server tests, so the full E2E fixture is opt-in.
const forgeFixtures = new Map([
  ["", "e2e"],
  ["rts", "e2e"],
  ["cookery-native", "cookery"],
  ["carving", "chiselsandbits"],
  ["ae2", "storage_ae2"],
]);

export function forgeProfile(profile: string): string {
  return forgeFixtures.get(profile) ?? profile;
}

// Unknown profiles must still fail at launch. Only explicit integration gaps can skip a case.
export function unsupportedForgeProfile(profile: string): string | undefined {
  switch (profile) {
    case "sable":
    case "cookery-sable":
    case "cbc-sable":
      return "This scenario needs Sable, which is only installed on NeoForge 1.21.1.";
    case "diorama":
      return "The Diorama map integration requires NeoForge 1.21.1.";
    case "jech5":
      return "Forge 1.20.1 has JEC 4, so it cannot exercise the JEC 5 integration.";
    default:
      return undefined;
  }
}

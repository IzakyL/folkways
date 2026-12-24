/** End reasons that should immediately fail a movement or patrol observation. */
export const movementFailures = new Set([
  "FAILED", "PARTIAL_FAILURE", "NO_SURVIVORS", "NO_SAFE_ANCHOR",
  "ROUTE_NO_PATH", "ROUTE_MEMBER_BLOCKED", "ROUTE_TIMED_OUT", "TIMED_OUT",
]);

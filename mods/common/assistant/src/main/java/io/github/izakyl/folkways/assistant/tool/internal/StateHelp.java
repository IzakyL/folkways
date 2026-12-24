package io.github.izakyl.folkways.assistant.tool.internal;

import io.github.izakyl.folkways.core.state.internal.GroundStatePaths;

final class StateHelp {

    static final String RENAME = """
            id = ls("residents")[0]
            set("residents/" + id + "/name", "Ada")""";

    private StateHelp() {
    }

    static String describe() {
        return """
                ls(path) lists sorted child segments. ls("") lists the root. glob(pattern) lists sorted paths,
                with * matching one segment. get(path) reads the starting snapshot plus staged changes.
                set(path, value) stages a write. delete(path) stages removal. A batch previews the final changes.
                Escape literal / in keys as %%2F and %% as %%25. Use segments returned by ls directly in paths.

                Read colony, colony/problems, residents/<id>, residents/<id>/trace,
                surveys/<id>, and routines/<id>.
                Write residents/<id>/name.
                Residents take settings level by level: colony, then each resident group from the outside in, then the
                resident. Write them under colony, resident_groups/<id> or residents/<id>. Each path holds only what
                that level sets. None, or delete(path), follows the level above; at colony it restores the default.
                  equipment: "none" for no profile, or an id from ls("equipment_profiles").
                  hours: "flexible", or "<start>-<end>" in day ticks (0 is 6:00), in steps of 500.
                  engage: True to fight threats, False to flee.
                  work/<vocation>: {allowed, keenness}. Writes merge, and None in a field follows the level above.
                  facilities: {mode: "all"} or {mode: "only", facilities: [ids], facility_groups: [ids]}.
                Facilities take operators the same way, under colony, facility_groups/<id> or facilities/<id>:
                {mode: "all"} or {mode: "only", residents: [ids], resident_groups: [ids]}.
                A listed group includes its subgroups. mode "only" follows its list exactly: with nothing
                listed it allows nothing. mode "all" ignores its list but may carry one to keep. A lower level
                replaces the whole list above it. Both sides must allow work.
                Read <level>/effective for the values that hold at the starting snapshot and the level each is from.
                Read residents/<id>/group for direct membership (id and path, or None).
                List groups with ls("facility_groups") and ls("resident_groups"). Read or write
                facility_groups/<id> and resident_groups/<id> as {name, icon, parent, members}. Writes merge fields,
                and members lists every direct member; adding one moves it out of its previous group.
                Set <new name> instead of <id> to create a group. Deleting one moves its members and subgroups up
                and takes it off every list, which may leave a list allowing nothing.
                Write facilities/<id>/label as {name?, icon?}, or delete it to restore the default name and icon.
                List buildings with ls("buildings"); read buildings/<id> and write buildings/<id>/name.
                Read, write {as: kind}, or delete blocks/<realm>/<x>,<y>,<z> at the registration anchor.
                The realm is a dimension id, or frame:<uuid> for a moving structure in its own cells.
                With Create, read, write or delete blocks/<realm>/<x>,<y>,<z>/links on a typewriter: a list of
                [x, y, z] terminal cells in its own structure. Empty-frequency receivers become terminals.
                Block kinds: %s.
                Write or delete scripts/<name> as Starlark source. Load a library with load("//scripts/<name>", ...).

                List facilities with ls("facilities"). Use facilities/<id or name> to read a facility or delete
                a held zone or path. Read or write parameters/<key> under a facility, including settings scopes.
                Read readings, recent, and runs/<id> under a facility.
                For player-defined facilities, read or write definition, triggers/<name>,
                triggers/<name>/{enabled,retries,backoff}, and routines/<name> under the facility.
                Definitions and routines also support deletion. Express behavior with {source, with}.
                Optional library routines use {use, with}. A reading {source} defines read(readings, params).
                Gate open_when and card enabled_when accept comparisons or source defining when(readings).
                Routine sources can define path(readings, args), readings(readings, args), ready(readings, args),
                and check(args). A workshop selects a script by routine name. Use recipes(input) with recipes_of(type_id),
                or declare a fixed batch list. step(state, input, args) receives args.recipe and args.demand for
                workshop runs. Actions are write, write_sequence, await, run, deliver, collect, done, fail and
                fail_permanent. Set on_fail="handler" to call handler(state, failure, input, args) on node failure.

                set("facilities/<new name>", {kind, dimension, from, to, parameters?}) stages a zone.
                Use points instead of from/to for a path. Initial parameters are applied when the drawing is filed.
                set("builds/<new name>", {pattern or source, dimension, at, to?, rotation?, mirror?, settings?})
                stages a survival build with ghost blocks in the confirmation. Use points instead of at/to for a line.
                Exactly one of pattern and source is required. Read builds/<id> and delete it to cancel the order.
                set("surveys/<new name>", {dimension, points}) stages a survey corridor.
                set("facilities/<id>/runs/<new name>", {routine, args?}) stages a manual routine.
                Runs start after other state writes. Delete facilities/<id>/runs/<run id> to cancel an active script run.
                Creation paths use labels for the current script. After confirmation, ls lists the assigned IDs.
                Coordinates use {x, y, z}. Destructive changes always require confirmation.

                Read client/marks for the Colony Book tool, dimension, tick and corners or points
                captured when the question was sent. It returns None when there are no marks.
                A box over a moving structure adds structures: {structure, min, max} in its local cells.
                """.formatted(String.join(", ", GroundStatePaths.blockKinds())) + "\n" + RENAME;
    }
}

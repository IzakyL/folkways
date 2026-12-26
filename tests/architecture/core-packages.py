#!/usr/bin/env python3
"""Check core domain dependencies, API boundaries and plugin access."""

import argparse
import json
import re
import subprocess
from pathlib import Path

from source_tree import PLATFORMS, java_sources


PREFIX = "io.github.izakyl.folkways.core."
SOURCE = "mods/core/src/main/java/io/github/izakyl/folkways/core"
# Discard comments and literals so examples and diagnostic text do not create edges.
NON_CODE = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*[\s\S]*?\*/')
REFERENCE = re.compile(r"\bio\.github\.izakyl\.folkways\.core(?:\.[A-Za-z_$][\w$]*)+")
# Core's infrastructure (entry point, configs, persistence, UI, effects) sits beside the domain, open to every module.
INFRASTRUCTURE = {"base", "front", "effect", "library", "upgrade"}
COLONY_API = {"colony.charter.Charters"}
# Construction entry points shared with the Vanilla gameplay layer.
BUILD_API = {
    "build.Blueprint",
    "build.BlueprintBlock",
    "build.BlueprintHandoffPanel",
    "build.BlueprintUploads",
    "build.BlueprintVolume",
    "build.BuildContent",
    "build.BuildOrders",
    "build.ConstructionNeeds",
    "build.DistrictPreparation",
    "build.MaintenanceOrders",
    "build.SiteTravel",
    "build.UploadBlueprintPacket",
    "build.district.DistrictPlan",
    "build.district.Districts",
    "build.district.FieldFence",
}
# Native adapter entry points used by Vanilla gameplay.
NATIVE_ADAPTER_API = {
    "shell.ae2.Ae2Devices",
    "shell.ae2.Ae2Integration",
    "shell.ae2.NetworkPort",
    "shell.carts.CartClearance",
    "shell.crafting.NetworkDeviceSettings",
    "shell.crafting.ColonyRecipes",
    "shell.create.CreateMod",
    "shell.create.FolkwaysCreateConfig",
    "shell.create.VaultSlots",
    "shell.create.build.CreateHandoffTool",
    "shell.create.build.CreateSchematicDraft",
    "shell.create.build.CreateSchematicPlacement",
    "shell.create.build.CreateTrack",
    "shell.create.dispatch.CreateLayout",
    "shell.create.dispatch.CreatePackageNetwork",
    "shell.create.dispatch.MailGate",
    "shell.create.dispatch.PackageNetwork",
    "shell.create.dispatch.PackageNetworks",
    "shell.create.elevator.CabinMovement",
    "shell.create.elevator.CabinPathRegion",
    "shell.create.elevator.CreateElevatorNetwork",
    "shell.create.elevator.ElevatorApproach",
    "shell.create.elevator.ElevatorBinding",
    "shell.create.elevator.ElevatorDeck",
    "shell.create.elevator.ElevatorNetwork",
    "shell.create.elevator.ElevatorOutlines",
    "shell.create.elevator.ElevatorRef",
    "shell.create.firefighting.HoseSessions",
    "shell.create.firefighting.Hydrants",
    "shell.create.firefighting.NativeExtinguisher",
    "shell.create.firefighting.NativeHose",
    "shell.create.firefighting.NativeHoseSession",
    "shell.create.firefighting.NativeSprayBridge",
    "shell.create.firefighting.ResidentHydrantBinding",
    "shell.create.firefighting.ResidentSprayPacket",
    "shell.create.firefighting.ResidentSprayVisuals",
    "shell.create.firefighting.SprayFootings",
    "shell.create.rail.RailOperations",
    "shell.create.rail.domain.Berth",
    "shell.create.rail.domain.Boarding",
    "shell.create.rail.domain.CreateRailGraph",
    "shell.create.rail.domain.CreateTransitNetwork",
    "shell.create.rail.domain.Departures",
    "shell.create.rail.domain.RailRefusal",
    "shell.create.rail.domain.SeatRef",
    "shell.create.rail.domain.TimetableFault",
    "shell.create.rail.domain.Trackways",
    "shell.create.rail.domain.TrainCrew",
    "shell.create.rail.domain.TransitNetwork",
    "shell.create.rail.domain.TransitNetworks",
    "shell.create.rail.domain.TransitSnapshot",
    "shell.create.transport.PassengerLanding",

    "shell.rs2.NetworkPort",
    "shell.rs2.Rs2Devices",
    "shell.rs2.Rs2Integration",
    "shell.tacz.TaczAmmoInventory",
    "shell.tacz.TaczDischargeGuard",
    "shell.tacz.TaczGuns",
    "shell.toms.TomsIntegration",
    "shell.toms.TomsTerminalScreens",
    "shell.warfare.DirectVehicleMotion",
    "shell.warfare.VehicleBoarding",
    "shell.warfare.VehicleCatapults",
    "shell.warfare.VehicleController",
    "shell.warfare.VehicleGuns",
    "shell.warfare.VehicleSeats",
    "shell.warfare.VehicleTraffic",
    "shell.warfare.WarfareAirfields",
    "shell.warfare.WarfareAmmo",
    "shell.warfare.WarfareBallistics",
    "shell.warfare.WarfareBreech",
    "shell.warfare.WarfareDrive",
    "shell.warfare.WarfareMount",
    "shell.warfare.WarfareTrigger",
    "shell.warfare.WarfareVehicles",
    "shell.warfare.WarfareWeapon",
    "shell.warfare.WarfareWeapons",
}


def domain(path):
    parts = Path(path).relative_to(SOURCE).parts
    return len(parts) > 1 and parts[0] not in INFRASTRUCTURE


def sources(ref, platform, source=SOURCE):
    for logical, path in sorted(java_sources(ref, platform).items()):
        if logical.is_relative_to(source):
            text = subprocess.check_output(["git", "show", f"{ref}:{path}"], text=True) if ref else path.read_text()
            yield str(logical), text


def components(graph):
    index = {}
    low = {}
    stack = []
    active = set()
    found = []

    def visit(node):
        index[node] = low[node] = len(index)
        stack.append(node)
        active.add(node)
        for target in sorted(graph[node]):
            if target not in index:
                visit(target)
                low[node] = min(low[node], low[target])
            elif target in active:
                low[node] = min(low[node], index[target])
        if low[node] == index[node]:
            group = []
            while True:
                member = stack.pop()
                active.remove(member)
                group.append(member)
                if member == node:
                    break
            if len(group) > 1:
                found.append(sorted(group))

    for node in sorted(graph):
        if node not in index:
            visit(node)
    return sorted(found)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ref", help="Inspect a git revision instead of the working tree")
    parser.add_argument("--platform", choices=PLATFORMS, default="neoforge1211")
    parser.add_argument("--json", action="store_true", help="Include dependency edges and source locations")
    parser.add_argument("--check", action="store_true", help="Fail on domain cycles or forbidden dependencies")
    args = parser.parse_args()
    units = []
    types = {}
    violations = []
    for path, source in sources(args.ref, args.platform):
        code = NON_CODE.sub(lambda match: "\n" * match.group().count("\n"), source)
        for match in re.finditer(r"\bio\.github\.izakyl\.folkways\.vanilla\.", code):
            line = code.count("\n", 0, match.start()) + 1
            violations.append(f"Core dependency on Vanilla: {path}:{line}")
        if not domain(path):
            continue
        package = re.search(r"\bpackage\s+([\w.]+)\s*;", code).group(1)
        types[f"{package}.{Path(path).stem}"] = package
        units.append((path, package, code))
    graph = {package: set() for package in types.values()}
    evidence = {}
    for path, package, code in units:
        # Imports include static members and nested types; longest owning top-level type wins.
        for match in REFERENCE.finditer(code):
            name = match.group()
            while name.startswith(PREFIX) and name not in types:
                name = name.rsplit(".", 1)[0]
            target = types.get(name) or (match.group() if match.group() in graph else None)
            if target and target != package:
                graph[package].add(target)
                edge = f"{package.removeprefix(PREFIX)} -> {target.removeprefix(PREFIX)}"
                evidence.setdefault(edge, []).append(f"{path}:{code.count(chr(10), 0, match.start()) + 1}")
    cycles = [[name.removeprefix(PREFIX) for name in group] for group in components(graph)]
    for package, targets in graph.items():
        parts = package.removeprefix(PREFIX).split(".")
        for target in targets:
            if tuple(parts[:2]) in {("work", "internal"), ("plan", "internal")}:
                if target.removeprefix(PREFIX).split(".")[0] == "runtime":
                    edge = f"{package.removeprefix(PREFIX)} -> {target.removeprefix(PREFIX)}"
                    violations.append(f"Runtime dependency {edge}: {', '.join(evidence[edge])}")
            if "api" in parts:
                if any(part in {"internal", "support", "runtime", "shell"}
                       for part in target.removeprefix(PREFIX).split(".")):
                    edge = f"{package.removeprefix(PREFIX)} -> {target.removeprefix(PREFIX)}"
                    violations.append(f"API dependency {edge}: {', '.join(evidence[edge])}")
    for module in ["vanilla"]:
        for path, source in sources(args.ref, args.platform, f"mods/{module}/src/main/java"):
            code = NON_CODE.sub(lambda match: "\n" * match.group().count("\n"), source)
            for match in REFERENCE.finditer(code):
                name = match.group()
                while name.startswith(PREFIX) and name not in types:
                    name = name.rsplit(".", 1)[0]
                target = types.get(name) or (match.group() if match.group() in graph else None)
                if target:
                    parts = target.removeprefix(PREFIX).split(".")
                    if ("api" not in parts and parts[:2] != ["work", "support"]
                            and name.removeprefix(PREFIX) not in COLONY_API | BUILD_API
                            and not (module == "vanilla" and name.removeprefix(PREFIX) in NATIVE_ADAPTER_API)):
                        line = code.count(chr(10), 0, match.start()) + 1
                        violations.append(f"Plugin dependency {path}:{line} -> {target.removeprefix(PREFIX)}")
    domain_cycles = [group for group in cycles if len({name.split(".")[0] for name in group}) > 1]
    if args.json:
        print(json.dumps({"cycles": cycles, "domain_cycles": domain_cycles,
                          "violations": violations, "edges": evidence}, indent=2))
    else:
        print(f"{len(units)} types, {len(graph)} packages, {sum(map(len, graph.values()))} edges")
        print(f"{len(cycles)} strongly connected components with more than one package:")
        for group in cycles:
            print("  " + ", ".join(group))
        print(f"{len(domain_cycles)} cross-domain cycles, {len(violations)} boundary violations")
        for group in domain_cycles:
            print("  " + ", ".join(group))
        for violation in violations:
            print("  " + violation)
    if args.check and (domain_cycles or violations):
        raise SystemExit(1)


if __name__ == "__main__":
    main()

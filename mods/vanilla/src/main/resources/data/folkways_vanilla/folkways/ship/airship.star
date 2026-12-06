# The plain airship: modules set down on a Sable ship are joined to it by corridors and shafts.
# Each module must have every one of its socket kinds listed in required joined to a socket already aboard; a
# kind with nothing to join yet is only reported. A module listed with mods is offered only when they are loaded.
requires = ["create", "sable", "simulated"]
modules = {
    "ship_cockpit": [],
    "ship_power": [],
    "ship_engine": ["aeronautics"],
    "ship_lift": ["aeronautics"],
    "ship_gear": ["offroad"],
    "ship_cabin": [],
    "ship_droppod": [],
}
connectors = {"walk": "ship_corridor", "shaft": "ship_shaft"}
required = ["walk", "shaft"]

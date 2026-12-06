# The plain airship: modules set down on a Sable ship are joined to it by corridors, shafts and redstone lines.
# Each module must have every one of its socket kinds listed in required joined to a socket already aboard; a
# kind with nothing to join yet is only reported.
requires = ["create", "sable", "simulated"]
modules = ["ship_cockpit", "ship_engine", "ship_cabin", "ship_droppod"]
connectors = {"walk": "ship_corridor", "shaft": "ship_shaft", "redstone": "ship_redstone"}
required = ["walk", "shaft", "redstone", "control"]

# A railway is painted as a band and laid along its centre line by the railway pattern, with Create's track. It
# crosses roads and streets on the level, and bridges or tunnels as the railway pattern finds the ground.
layer = "right_of_way"
network = False
pattern = "railway"
requires = ["create"]
crossings = {"street": "self", "folkways_vanilla:road": "self"}

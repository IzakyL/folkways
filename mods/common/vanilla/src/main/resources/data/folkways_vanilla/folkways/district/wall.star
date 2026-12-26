# A wall is painted as a band; each stroke is drawn along its centre line by the city wall pattern, as thick as the
# band is wide. Where it crosses a road or a street, it raises its own gatehouse over the crossing.
layer = "right_of_way"
network = False
pattern = "city_wall"
breadth = "thickness"
crossings = {"street": "self", "folkways_vanilla:road": "self", "folkways_vanilla:railway": "self"}

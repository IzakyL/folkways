load("@folkways//building", "register_all", "label_box")

def on_built(b):
    if label_box(b, "absent") != None:
        fail("unexpected box")
    if register_all(b) != 2:
        fail("expected two registrations")

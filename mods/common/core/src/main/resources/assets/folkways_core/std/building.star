def register_all(b):
    count = 0
    for cell in b.cells:
        kind = b.delegation(cell)
        if kind != None:
            set(b.block_path(cell), {"as": kind})
            count += 1
    return count

def label_box(b, label):
    return b.box(label = label)

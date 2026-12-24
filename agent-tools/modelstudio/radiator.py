"""Model of the radiator: aluminium fins on two copper heat pipes, with a socket for a conduit on each side.

The game tints the whole model with its temperature, so its colors are light.

python agent-tools/modelstudio/radiator.py
"""

import materials as m
from studio import Model, Texture

FIN_COUNT = 10
FIN_SPACING = 1.6
FIN_WIDTH = 0.5
PLATE = m.metal((150, 156, 162), grime=0.18, settle=0.0)
FIN = m.metal((214, 220, 226), grime=0.08, rough=0.02, edges=False, settle=0.25)
COPPER = m.metal((214, 126, 78), grime=0.14, edges=False, settle=0.0)
SOCKET = m.metal((206, 118, 72), grime=0.18, settle=0.0)


def radiator(texture):
    model = Model(texture)
    model.box("plate", (0.4, 0, 0.4), (15.6, 0.7, 15.6), PLATE)

    for index in range(FIN_COUNT):
        x = 8 + (index - (FIN_COUNT - 1) / 2) * FIN_SPACING
        model.box(f"fin_{index}", (x - FIN_WIDTH / 2, 0.7, 0.8), (x + FIN_WIDTH / 2, 3, 15.2), FIN, share=f"fin_{index % 2}")

    for name, z in (("front", 3.4), ("back", 11.8)):
        model.box(f"heat_pipe_{name}", (0.2, 1.3, z), (15.8, 2.1, z + 0.8), COPPER)

        for side, x in (("right", 0), ("left", 15.4)):
            model.box(f"cap_{name}_{side}", (x, 0.9, z - 0.4), (x + 0.6, 2.5, z + 1.2), PLATE, share="cap")

    model.box("socket_north", (6.6, 0, 0), (9.4, 1.9, 0.8), SOCKET, omit=("down",), share="socket")
    model.box("socket_south", (6.6, 0, 15.2), (9.4, 1.9, 16), SOCKET, omit=("down",), share="socket")
    model.box("socket_west", (0, 0, 6.6), (0.8, 1.9, 9.4), SOCKET, omit=("down",), share="socket_side")
    model.box("socket_east", (15.2, 0, 6.6), (16, 1.9, 9.4), SOCKET, omit=("down",), share="socket_side")
    return model


def main():
    texture = Texture("block/radiator", size=128, density=2)
    model = radiator(texture)
    texture.reserve(model)
    print(model.save("radiator"))
    print(texture.save())


if __name__ == "__main__":
    main()

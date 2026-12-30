"""Shows small and oddly placed block models like vanilla shows blocks: seen from the same angle, centered, and filling the slot.

python agent-tools/modelstudio/item_display.py          writes the display of the items below into their item models
python agent-tools/modelstudio/item_display.py --list   lists how every item with a block model fills its slot

Only the item model changes, the block model keeps its own display.
Large machines are only centered and fitted into the slot. They keep their angle and all other views.
"""

import json
import sys

import numpy as np

from render import ASSETS, rotation_matrix
from studio import write_item

MODELS = ASSETS / "eln2/models"
ITEMS = MODELS / "item"
FILLED = 13.4
LARGE_FILLED = 14.8
PITCH = 30

ITEM_NAMES = (
    "circuit_breaker", "heat_valve", "shaft_brake", "signal_capacitor", "signal_relay",
    "basic_dc_motor", "basic_wind_turbine", "coke_oven","current_probe", "diode", "drain", "fluid_pipe", "friction_clutch", "fuse_panel", "gas_release",
    "ground", "ground_micro_grid", "industrial_dc_motor", "level_sensor", "micro_grid_anchor", "micro_grid_dc_to_dc_converter_800w", "micro_grid_interface",
    "micro_grid_lead_acid_battery_12v", "nixie_display", "potential_probe", "power_cell_charger", "power_grid_interface",
    "electrical_heat_engine", "lamp_pole", "primitive_burner", "primitive_dc_to_dc_converter", "primitive_standard_iron_hub_joint",
    "primitive_standard_iron_straight_joint", "pyrometer", "radio_receiver", "radio_transmitter", "redstone_emitter",
    "redstone_receiver", "relay", "signal_clamper", "signal_grid_anchor", "signal_grid_interface", "signal_opamp", "signal_pid",
    "signal_reference", "siren", "small_garden_light", "small_wall_lamp", "small_wall_lamp_micro_grid", "stirling_engine",
    "switch", "tachometer", "tall_garden_light", "thermal_conduit_block", "tree_tap", "vulcanizing_autoclave", "well_casing",
    "wooden_hub_joint", "wooden_straight_joint", "steel_hub_joint", "steel_straight_joint",
)

LARGE_ITEM_NAMES = (
    "absorption_column", "acheson_furnace", "air_separator", "arc_furnace", "armored_car", "assembler",
    "birkeland_eyde_furnace", "buggy", "catalytic_reactor", "chainsaw", "coating_chamber", "crystal_puller",
    "diamond_press", "diesel_engine", "fertilizer_plant", "flare_stack", "gas_turbine", "gas_wellhead",
    "grid_converter", "grid_pass_pole", "grid_switch", "gun_flashlight", "harvester", "heavy_assembly_station",
    "high_power_converter", "hot_press", "hydrogen_chloride_oven",
    "aluminium_pressure_tank", "bronze_pressure_tank", "large_steel_pressure_tank", "steel_pressure_tank",
    "large_steel_tank", "laser_sight", "lead_acid_battery_12v", "molten_salt_pot", "motorbike", "pressure_boiler",
    "primitive_birkeland_eyde_furnace", "pumpjack", "rangefinder", "rotary_kiln", "scope", "sprinkler", "steam_cracker", "steam_turbine", "thermal_radiator",
    "transporter", "vacuum_arc_furnace",
)

# The remaining views of a vanilla block, as (rotation, scale compared to the inventory, height of the center).
VIEWS = {
    "ground": ((0, 0, 0), 0.4, 3.0),
    "fixed": ((0, 0, 0), 0.8, 0.0),
    "thirdperson_righthand": ((75, 45, 0), 0.6, 2.5),
    "thirdperson_lefthand": ((75, 45, 0), 0.6, 2.5),
}

# In first person the tops line up, since flat items would be below the screen otherwise.
FIRST_PERSON = {"firstperson_righthand": (0, 45, 0), "firstperson_lefthand": (0, 225, 0)}
FIRST_PERSON_SCALE = 0.54
FIRST_PERSON_TOP = 3.6


def load(location):
    path = MODELS / (location.split(":")[-1] + ".json")
    return json.loads(path.read_text(encoding="utf-8")) if path.exists() else None


def model_chain(name):
    chain, model = [], load("item/" + name)

    while model is not None:
        chain.append(model)
        parent = model.get("parent", "")
        model = load(parent) if parent.startswith("eln2:") else None

    return chain


def element_corners(element):
    ends = [np.array(element["from"], dtype=float), np.array(element["to"], dtype=float)]
    corners = np.array([[ends[i][0], ends[j][1], ends[k][2]] for i in (0, 1) for j in (0, 1) for k in (0, 1)])

    if "rotation" in element:
        turn = element["rotation"]
        origin = np.array(turn["origin"], dtype=float)
        corners = (corners - origin) @ rotation_matrix(turn["axis"], turn["angle"]).T + origin

    return corners


def model_points(chain):
    for model in chain:
        if "elements" in model:
            points = np.concatenate([element_corners(element) for element in model["elements"]])
            return points * model.get("transform", {}).get("scale", 1.0)

        if str(model.get("model", "")).endswith(".obj"):
            lines = (ASSETS / "eln2" / model["model"].split(":")[-1]).read_text().splitlines()
            return np.array([[float(value) for value in line.split()[1:4]] for line in lines if line.startswith("v ")]) * 16

    return None


def matrix(angles):
    return rotation_matrix("x", angles[0]) @ rotation_matrix("y", angles[1]) @ rotation_matrix("z", angles[2])


def extent(points, angles, scale=1.0):
    shown = (points - 8.0) @ matrix(angles).T * scale
    return shown.min(axis=0), shown.max(axis=0)


def block_display(chain):
    """The display of the block model itself, which decides from which side an item is seen."""
    return next((model["display"]["gui"] for model in chain[1:] if "gui" in model.get("display", {})), {"rotation": [PITCH, 225, 0]})


def nearest_yaw(angles):
    viewer = matrix(angles).T @ np.array([0.0, 0.0, 1.0])
    yaw = np.degrees(np.arctan2(-viewer[0], viewer[2]))
    return int((np.floor(yaw / 90.0) * 90 + 45) % 360)


def entry(rotation, scale, move):
    result = {"rotation": [float(value) for value in rotation]}

    if np.abs(move).max() > 0.005:
        result["translation"] = [round(float(value), 2) + 0.0 for value in move]

    result["scale"] = [round(float(scale), 3)] * 3
    return result


def fitted(points, angles, filled):
    low, high = extent(points, angles)
    scale = min(filled / (high - low)[:2].max(), 4.0)
    return scale, entry(angles, scale, -(low + high) / 2 * scale)


def fitted_display(chain):
    return {"gui": fitted(model_points(chain), block_display(chain)["rotation"], LARGE_FILLED)[1]}


def consistent_display(chain):
    points = model_points(chain)
    angles = (PITCH, nearest_yaw(block_display(chain).get("rotation", [PITCH, 225, 0])), 0)
    scale, inventory = fitted(points, angles, FILLED)
    display = {"gui": inventory}

    for name, (rotation, factor, height) in VIEWS.items():
        low, high = extent(points, rotation, scale * factor)
        display[name] = entry(rotation, scale * factor, np.array([0.0, height, 0.0]) - (low + high) / 2)

    for name, rotation in FIRST_PERSON.items():
        low, high = extent(points, rotation, scale * FIRST_PERSON_SCALE)
        middle = (low + high) / 2
        display[name] = entry(rotation, scale * FIRST_PERSON_SCALE, np.array([-middle[0], FIRST_PERSON_TOP - high[1], -middle[2]]))

    return display


def write():
    displays = {name: consistent_display for name in ITEM_NAMES} | {name: fitted_display for name in LARGE_ITEM_NAMES}

    for name, build in displays.items():
        path = ITEMS / (name + ".json")
        model = json.loads(path.read_text(encoding="utf-8"))
        model["display"] = build(model_chain(name))
        write_item(path, model)

    print(f"Wrote the display of {len(displays)} items")


def list_items():
    rows = []

    for path in ITEMS.glob("*.json"):
        chain = model_chain(path.stem)
        points = model_points(chain)

        if points is None:
            continue

        gui = next((model["display"]["gui"] for model in chain if "gui" in model.get("display", {})), {})
        low, high = extent(points, gui.get("rotation", (0, 0, 0)), np.array(gui.get("scale", (1, 1, 1)))[0])
        move = np.array(gui.get("translation", (0, 0, 0)))
        rows.append((max((high - low)[:2]), path.stem, gui.get("rotation"), ((low + high) / 2 + move)[:2].round(1)))

    for size, name, rotation, center in sorted(rows, key=lambda row: row[0]):
        print(f"{name:44} {size:5.1f} of 16, center {center[0]:5} {center[1]:5}, rotation {rotation}")


if __name__ == "__main__":
    if "--list" in sys.argv:
        list_items()
    else:
        write()

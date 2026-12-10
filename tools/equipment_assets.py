"""Generate the original 32 px equipment textures and cuboid block models."""
import json
import math
import random
from pathlib import Path
from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[1] / "src/main/resources/assets/hbmri"
# Height, outline, front-panel layout. Coordinates are in Minecraft model units.
shapes = {
    "mainframe": (16, "cabinet", "crt"), "ai_terminal": (13, "console", "crt"),
    "ai_core": (16, "cabinet", "valves"), "motion_sensor": (8, "sensor", "dial"),
    "voltmeter": (11, "console", "dial"), "ammeter": (10, "console", "dial"),
    "manometer": (12, "sensor", "dial"), "frequency_meter": (9, "console", "crt"),
    "thermometer": (12, "sensor", "crt"), "geiger": (9, "console", "dial"),
    "oscilloscope": (13, "console", "crt"), "tape_drive": (16, "cabinet", "reels"),
    "relay": (12, "cabinet", "valves"), "signal_generator": (10, "console", "dial"),
    "comparator": (8, "console", "valves"), "switch_panel": (7, "console", "valves"),
    "memory_bank": (16, "cabinet", "vents"), "card_reader": (8, "console", "slot"),
    "printer": (9, "console", "slot"), "radio": (12, "console", "dial"),
    "server_rack": (16, "cabinet", "vents"), "siren": (12, "sensor", "vents"),
    "emergency_light": (8, "sensor", "valves"), "indicator": (7, "sensor", "valves"),
    "sample_analyzer": (13, "console", "crt"), "lab_scale": (7, "console", "dial"),
    "microscope": (15, "microscope", "metal"), "lab_bench": (14, "bench", "metal"),
    "fume_hood": (16, "hood", "metal"), "sample_rack": (9, "rack", "metal"),
    "archive_shelf": (16, "shelf", "metal"), "vent_grille": (16, "wall", "vents"),
    "radiator": (14, "radiator", "metal"), "pipe_small": (10, "pipe", "metal"),
    "pipe_large": (14, "pipe", "metal"), "cable_tray": (5, "tray", "metal"),
    "fluorescent_light": (5, "lamp", "valves"), "pressure_vessel": (16, "vessel", "dial"),
    "vacuum_pump": (10, "pump", "vents"), "cryogenic_capsule": (16, "vessel", "crt"),
    "antenna": (16, "antenna", "metal"), "chemical_cabinet": (16, "cabinet", "slot"),
    "observation_monitor": (13, "console", "crt"), "radiation_sign": (15, "wall", "radiation"),
    "data_cable": (5, "tray", "metal"), "patch_panel": (12, "sensor", "slot"),
    "network_controller": (16, "cabinet", "crt"), "network_relay": (9, "console", "valves"),
    "airtight_gate": (16, "gate", "slot"), "blast_gate": (16, "gate", "vents"),
    "access_reader": (8, "sensor", "slot"), "security_lamp": (7, "sensor", "valves"),
    "chemical_sign": (15, "wall", "chemical"), "biohazard_sign": (15, "wall", "biohazard"),
}
red = {"siren", "emergency_light", "security_lamp"}
blue = {"cryogenic_capsule", "vacuum_pump", "pressure_vessel"}

def write_json(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")

def texture(name, panel, front):
    randomizer = random.Random(name + str(front))
    base = (105, 50, 42) if name in red else (70, 87, 100) if name in blue else (87, 90, 72)
    im = Image.new("RGB", (32, 32))
    for y in range(32):
        for x in range(32):
            grain = randomizer.randrange(-9, 10) + (5 if y % 4 == 0 else 0)
            im.putpixel((x, y), tuple(c + grain for c in base))
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, 31, 31), outline=(30, 34, 30))
    d.line((1, 1, 30, 1), fill=(154, 153, 125))
    for x, y in [(2, 2), (28, 2), (2, 28), (28, 28)]:
        d.rectangle((x, y, x + 1, y + 1), fill=(27, 31, 28))
    if front and panel == "crt":
        d.rounded_rectangle((4, 5, 25, 23), 3, fill=(20, 32, 24), outline=(9, 14, 11))
        for y in range(8, 21, 2):
            d.line((7, y, 22, y), fill=(25, 65, 36))
        d.line([(7, 17), (11, 17), (13, 11), (16, 19), (19, 14), (22, 14)], fill=(108, 200, 104))
        d.ellipse((26, 22, 28, 24), fill=(194, 157, 59))
    elif front and panel in {"dial", "reels"}:
        centers = [16] if panel == "dial" else [9, 22]
        r = 9 if panel == "dial" else 6
        for x in centers:
            d.ellipse((x-r, 14-r, x+r, 14+r), fill=(181, 168, 117), outline=(30, 31, 26))
            d.line((x, 17, x+3, 10), fill=(103, 44, 35), width=2)
            d.point((x, 8), fill=(42, 42, 31))
            d.ellipse((x-1, 16, x+1, 18), fill=(33, 35, 29))
        d.rectangle((8, 25, 23, 26), fill=(34, 37, 31))
    elif front and panel in {"vents", "slot"}:
        for y in (8, 12, 16, 20, 24) if panel == "vents" else (12, 20):
            d.rectangle((5, y, 26, y+1), fill=(24, 27, 25))
            d.line((5, y+2, 26, y+2), fill=(124, 129, 111))
    elif front and panel == "valves":
        for x in (9, 16, 23):
            d.rectangle((x-2, 10, x+2, 22), fill=(32, 30, 24))
            d.line((x, 11, x, 20), fill=(226, 145, 66), width=2)
    elif front and panel in {"radiation", "chemical", "biohazard"}:
        yellow = (232, 183, 53)
        dark = (33, 29, 21)
        d.polygon([(16, 3), (30, 27), (2, 27)], fill=yellow, outline=dark)
        if panel == "radiation":
            for angle in (30, 150, 270):
                d.pieslice((10, 12, 22, 24), angle, angle+60, fill=dark)
            d.ellipse((14, 16, 18, 20), fill=yellow)
        elif panel == "chemical":
            d.polygon([(14, 11), (18, 11), (18, 17), (22, 23), (10, 23), (14, 17)], fill=dark)
        else:
            for x, y in ((12, 17), (19, 17), (16, 22)):
                d.ellipse((x-3, y-3, x+3, y+3), outline=dark, width=2)
    suffix = "_front" if front else ""
    path = root / f"textures/blocks/{name}{suffix}.png"
    if front and panel in {"crt", "reels"}:
        strip = Image.new("RGB", (32, 128))
        for frame in range(4):
            current = im.copy()
            canvas = ImageDraw.Draw(current)
            if panel == "crt":
                canvas.ellipse((26, 22, 28, 24), fill=(194, 157, 59) if frame < 2 else (59, 54, 35))
            else:
                for center in (9, 22):
                    canvas.ellipse((center-5, 9, center+5, 19), fill=(159, 151, 114))
                    canvas.ellipse((center-1, 13, center+1, 15), fill=(43, 41, 32))
                    for spoke in range(3):
                        angle = math.tau * (spoke / 3 + frame / 12)
                        x = center + round(3 * math.cos(angle))
                        y = 14 + round(3 * math.sin(angle))
                        canvas.rectangle((x, y, x+1, y+1), fill=(55, 53, 42))
            strip.paste(current, (0, 32 * frame))
        strip.save(path)
        write_json(path.with_suffix(".png.mcmeta"), {"animation": {"frametime": 14 if panel == "crt" else 3}})
    else:
        im.save(path)

def boxes(height, shape):
    if shape == "gate":
        return [(0, 0, 5, 16, 16, 11)]
    if shape == "console":
        return [(1, 0, 1, 15, 2, 15), (2, 2, 4, 14, height, 14), (2, 2, 1, 14, 5, 4)]
    if shape == "cabinet":
        return [(1, 0, 2, 15, 2, 15), (2, 2, 2, 14, height, 14), (3, 3, 1, 13, height-1, 2)]
    if shape == "sensor":
        return [(3, 0, 3, 13, 2, 13), (5, 2, 6, 11, 4, 12), (3, 4, 3, 13, height, 10)]
    if shape == "microscope":
        return [(2, 0, 2, 14, 2, 14), (10, 2, 9, 13, 15, 12), (6, 12, 5, 12, 15, 11), (6, 8, 5, 9, 13, 8), (3, 5, 3, 11, 6, 10)]
    if shape == "bench":
        return [(0, 12, 0, 16, 14, 16)] + [(x, 0, z, x+2, 12, z+2) for x in (1, 13) for z in (1, 13)]
    if shape == "hood":
        return [(1, 0, 2, 15, 3, 16), (1, 3, 14, 15, 16, 16), (1, 14, 2, 15, 16, 14), (1, 3, 2, 3, 14, 14), (13, 3, 2, 15, 14, 14)]
    if shape in {"rack", "shelf"}:
        levels = (0, 6) if shape == "rack" else (0, 7, 14)
        return [(1, y, 3, 15, y+2, 14) for y in levels] + [(x, 0, 4, x+1, height, 13) for x in (1, 14)]
    if shape == "wall":
        return [(1, 1, 13, 15, height, 15)]
    if shape == "radiator":
        return [(1, 3, 7, 15, 5, 12), (1, 11, 7, 15, 13, 12)] + [(x, 2, 6, x+1, 14, 13) for x in range(2, 15, 2)]
    if shape == "pipe":
        r = (height-4)//2
        return [(0, 8-r, 8-r, 16, 8+r, 8+r), (1, 7-r, 7-r, 3, 9+r, 9+r), (13, 7-r, 7-r, 15, 9+r, 9+r)]
    if shape == "tray":
        return [(0, 1, 3, 16, 2, 13), (0, 2, 3, 16, 5, 4), (0, 2, 12, 16, 5, 13)]
    if shape == "lamp":
        return [(1, 12, 2, 15, 15, 14), (2, 11, 4, 14, 12, 6), (2, 11, 10, 14, 12, 12)]
    if shape == "vessel":
        return [(3, 1, 3, 13, 15, 13), (4, 0, 4, 12, 1, 12), (5, 15, 5, 11, 16, 11), (5, 8, 2, 11, 13, 3)]
    if shape == "pump":
        return [(1, 0, 2, 15, 2, 14), (2, 2, 3, 10, 10, 13), (10, 4, 5, 15, 8, 11)]
    if shape == "antenna":
        return [(4, 0, 4, 12, 2, 12), (7, 2, 7, 9, 16, 9), (2, 11, 7, 14, 12, 9), (4, 14, 7, 12, 15, 9)]
    raise ValueError(shape)

for name, (height, shape, panel) in shapes.items():
    texture(name, panel, False)
    texture(name, panel, True)
    elements = []
    for bounds in boxes(height, shape):
        elements.append({"from": bounds[:3], "to": bounds[3:], "faces": {
            direction: {"texture": "#front" if direction == "north" else "#case"}
            for direction in ("north", "south", "east", "west", "up", "down")
        }})
    write_json(root / f"models/block/{name}.json", {"parent": "block/block",
               "textures": {"particle": f"hbmri:blocks/{name}", "case": f"hbmri:blocks/{name}",
                            "front": f"hbmri:blocks/{name}_front"}, "elements": elements})
    write_json(root / f"models/item/{name}.json", {"parent": f"hbmri:block/{name}"})
    write_json(root / f"blockstates/{name}.json", {"variants": {"normal": {"model": f"hbmri:{name}"}}})

for name in ("airtight_gate", "blast_gate"):
    model = json.loads((root / f"models/block/{name}.json").read_text())
    frame = model["elements"][0]["faces"]
    model["elements"] = [{"from": [x, 0, 5], "to": [x+2, 16, 11], "faces": frame} for x in (0, 14)]
    write_json(root / f"models/block/{name}_open.json", model)
    write_json(root / f"blockstates/{name}.json", {"variants": {
        f"manual={str(manual).lower()},open={str(opened).lower()}": {
            "model": f"hbmri:{name}" + ("_open" if opened else "")
        } for manual in (False, True) for opened in (False, True)
    }})

item_textures = root / "textures/items"
item_textures.mkdir(exist_ok=True)
for level, accent in enumerate(((112, 115, 113), (224, 185, 68), (207, 123, 54), (164, 64, 53), (119, 88, 158)), 1):
    image = Image.new("RGBA", (32, 32))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((3, 7, 28, 24), 2, fill=(187, 181, 149), outline=(37, 39, 35), width=2)
    draw.rectangle((5, 10, 26, 13), fill=accent)
    draw.rectangle((6, 16, 12, 21), fill=(133, 129, 106))
    for line in range(level):
        draw.line((16, 16 + line * 2, 23, 16 + line * 2), fill=(53, 56, 49))
    image.save(item_textures / f"access_card_{level}.png")
    write_json(root / f"models/item/access_card_{level}.json", {
        "parent": "item/generated", "textures": {"layer0": f"hbmri:items/access_card_{level}"}})

marker = Image.new("RGBA", (32, 32))
draw = ImageDraw.Draw(marker)
draw.rounded_rectangle((7, 4, 24, 28), 3, fill=(96, 93, 73), outline=(43, 42, 34), width=2)
draw.rectangle((10, 7, 21, 15), fill=(24, 41, 31))
draw.line((12, 12, 16, 9, 19, 12), fill=(127, 203, 111), width=2)
draw.rectangle((12, 19, 19, 24), fill=(188, 148, 57))
marker.save(item_textures / "survey_marker.png")
write_json(root / "models/item/survey_marker.json", {
    "parent": "item/generated", "textures": {"layer0": "hbmri:items/survey_marker"}})

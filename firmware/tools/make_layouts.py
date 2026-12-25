"""Produit les tables de claviers de la carte et les schémas de l'application à partir des dispositions de Windows.

Les DLL sont seulement lues en mémoire : le clavier actif du PC ne change pas.

    python tools/make_layouts.py           écrit layout_tables.inc (carte) et keyboards.json (application)
    python tools/make_layouts.py --check   vérifie que les deux fichiers sont à jour
"""
import ctypes
import json
import os
import sys
from pathlib import Path

LAYOUTS = [
    (1, "KBDFR", "AZERTY France"),
    (2, "KBDBE", "AZERTY Belgique"),
    (3, "KBDUS", "QWERTY États-Unis"),
    (4, "KBDUSX", "QWERTY États-Unis international"),
    (5, "KBDUK", "QWERTY Royaume-Uni"),
]
FIRMWARE = Path(__file__).resolve().parent.parent
TABLES = FIRMWARE / "lib/layouts/src/layout_tables.inc"
DRAWINGS = FIRMWARE.parent / "android/core/src/main/resources/keyboards.json"

DRAWING_ORDER = (1, 3, 2, 4, 5)
AMERICAN = (3, 4)  # une touche de moins à gauche du Z, « \ » en fin de deuxième rangée

SHIFT, ALTGR = 0x02, 0x40  # bits du rapport clavier USB
# État Windows (Maj = 1, Ctrl = 2, Alt = 4) vers modificateurs USB, du plus simple au plus long.
STATES = [(0, 0), (1, SHIFT), (6, ALTGR), (7, SHIFT | ALTGR)]

# Code de touche Windows (scan code) vers code USB HID, pavé principal seulement.
HID = {0x0C: 0x2D, 0x0D: 0x2E, 0x1A: 0x2F, 0x1B: 0x30, 0x27: 0x33, 0x28: 0x34,
       0x29: 0x35, 0x2B: 0x31, 0x33: 0x36, 0x34: 0x37, 0x35: 0x38, 0x39: 0x2C, 0x56: 0x64}
HID.update({0x02 + i: 0x1E + i for i in range(10)})
for start, letters in ((0x10, "qwertyuiop"), (0x1E, "asdfghjkl"), (0x2C, "zxcvbnm")):
    HID.update({start + i: 0x04 + ord(c) - ord("a") for i, c in enumerate(letters)})

NONE, DEAD, LIGATURE = 0xF000, 0xF001, 0xF002


def pointer(address):
    return ctypes.c_uint64.from_address(address).value


def word(address):
    return ctypes.c_uint16.from_address(address).value


def byte(address):
    return ctypes.c_uint8.from_address(address).value


def read_layout(name):
    """Renvoie {caractère: ((modificateurs, touche), seconde frappe ou None)}
    et {(modificateurs, touche): caractère}, touches mortes comprises."""
    dll = ctypes.WinDLL(os.path.join(os.environ["SystemRoot"], "System32", name + ".DLL"))
    dll.KbdLayerDescriptor.restype = ctypes.c_uint64
    tables = dll.KbdLayerDescriptor()
    modifiers, characters, dead_keys = (pointer(tables + 8 * i) for i in range(3))
    scan_codes, scan_count = pointer(tables + 48), byte(tables + 56)

    usages = {}
    for scan in range(scan_count):
        if scan in HID:
            usages.setdefault(word(scan_codes + 2 * scan) & 0xFF, HID[scan])

    max_state = word(modifiers + 8)
    columns = {state: byte(modifiers + 10 + state) for state, _ in STATES if state <= max_state}

    direct, dead, caps = {}, {}, {}
    table = characters
    while pointer(table):
        row, count, size = pointer(table), byte(table + 8), byte(table + 9)
        while byte(row):
            usage = usages.get(byte(row))
            for state, usb in STATES:
                column = columns.get(state, 0x0F)
                if usage is None or column >= count:
                    continue
                value = word(row + 2 + 2 * column)
                target = direct
                if value == DEAD:  # l'accent est sur la ligne suivante
                    value, target = word(row + size + 2 + 2 * column), dead
                if value in (NONE, LIGATURE) or value < 0x20 or value == 0x7F:
                    continue
                caps.setdefault((usb, usage), chr(value))
                cost = STATES.index((state, usb))
                if value not in target or cost < target[value][0]:
                    target[value] = (cost, (usb, usage))
            row += size
        table += 16

    result = {c: (key, None) for c, (_, key) in direct.items()}
    entry = dead_keys
    while entry and ctypes.c_uint32.from_address(entry).value:
        base, accent, composed, flags = (word(entry + 2 * i) for i in range(4))
        if not flags & 1 and accent in dead and base in direct and composed not in result:
            result[composed] = (dead[accent][1], direct[base][1])
        entry += 8
    return result, caps


def render_tables():
    lines = ["// Fichier produit par tools/make_layouts.py : ne pas modifier à la main.", ""]
    for number, name, title in LAYOUTS:
        lines += [f"// {title}", f"static const LayoutEntry LAYOUT_{number}[] = {{"]
        for character, (first, second) in sorted(read_layout(name)[0].items()):
            second = second or (0, 0)
            lines.append("    {0x%04X, {0x%02X, 0x%02X}, {0x%02X, 0x%02X}}," % (character, *first, *second))
        lines += ["};", ""]
    return "\n".join(lines)


def key_rows(american):
    """Touches de chaque rangée, de gauche à droite, en codes USB HID."""
    letters = [[0x04 + ord(c) - ord("a") for c in row] for row in ("qwertyuiop", "asdfghjkl", "zxcvbnm")]
    backslash = [0x31]
    return [
        [0x35, *range(0x1E, 0x28), 0x2D, 0x2E],
        [*letters[0], 0x2F, 0x30, *(backslash if american else [])],
        [*letters[1], 0x33, 0x34, *([] if american else backslash)],
        [*([] if american else [0x64]), *letters[2], 0x36, 0x37, 0x38],
    ]


def render_drawings():
    titles = {number: (name, title) for number, name, title in LAYOUTS}
    lines = []
    for number in DRAWING_ORDER:
        name, title = titles[number]
        caps = read_layout(name)[1]
        rows = []
        for row in key_rows(number in AMERICAN):
            keys = [{"usage": usage, "plain": caps.get((0, usage), ""), "shift": caps.get((SHIFT, usage), ""),
                     "altGr": caps.get((ALTGR, usage), "")} for usage in row]
            rows.append("    [\n" + ",\n".join("      " + json.dumps(k, ensure_ascii=False) for k in keys) + "\n    ]")
        lines.append('  {"id": %d, "name": %s, "rows": [\n%s\n  ]}'
                     % (number, json.dumps(title, ensure_ascii=False), ",\n".join(rows)))
    return "[\n" + ",\n".join(lines) + "\n]\n"


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    files = {TABLES: render_tables(), DRAWINGS: render_drawings()}
    if "--check" in sys.argv:
        stale = [f.name for f, text in files.items() if not f.exists() or f.read_text(encoding="utf-8") != text]
        print(f"Différent de Windows : {', '.join(stale)}. Relancer sans --check." if stale else "Fichiers à jour.")
        return 1 if stale else 0
    for file, text in files.items():
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text, encoding="utf-8", newline="\n")
        print(f"{file.name} écrit.")
    return 0


if __name__ == "__main__":
    sys.exit(main())

"""Fabrique app/src/main/assets/penguin.glb, le manchot de l'écran principal.

    uv run --no-project --with numpy tools/make_penguin.py

Repère du fichier : X à droite de l'image, Y vers le haut, Z vers nous. Les formes sont décrites
avec Z vers le haut et Y vers le fond, puis converties. PenguinRig.kt place les pièces mobiles.
"""
import json, pathlib, struct, zlib
import numpy as np

OUT = pathlib.Path(__file__).parent.parent / "app/src/main/assets/penguin.glb"
BODY = [((0, 0, .80), (.84, .78, .80)), ((0, -.02, 1.66), (.86, .80, .74))]
CENTER = np.array([0, 0, 1.18])
EYE = (.31, 1.66)
HEAD_PIVOT = np.array([0, 0, 1.12])
BODY_PIVOT = np.array([0, 0, .10])


def linear(code):
    c = np.array([int(code[i:i + 2], 16) / 255 for i in (0, 2, 4)])
    return np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


# --- Corps : deux ellipsoïdes fondus ---
def distance(p):
    result = None
    for c, r in BODY:
        q, r = p - np.array(c), np.array(r)
        k = np.linalg.norm(q / r, axis=-1)
        d = k * (k - 1) / (np.linalg.norm(q / (r * r), axis=-1) + 1e-9)
        if result is None:
            result = d
        else:
            h = np.clip(.5 + .5 * (result - d) / .22, 0, 1)
            result = result * (1 - h) + d * h - .22 * h * (1 - h)
    return result


def surface(directions, origin):
    low = np.zeros(directions.shape[:-1])
    high = low + 4
    for _ in range(36):
        middle = (low + high) / 2
        inside = distance(origin + directions * middle[..., None]) < 0
        low, high = np.where(inside, middle, low), np.where(inside, high, middle)
    return origin + directions * low[..., None]


def front(x, z):
    p = surface(np.array([[0, -1., 0]]), np.array([x, 0, z]))[0]
    e = np.eye(3) * 1e-3
    n = np.array([distance(p + e[i]) - distance(p - e[i]) for i in range(3)])
    return p, n / np.linalg.norm(n)


def sphere_directions(rows, columns):
    phi, theta = np.meshgrid(np.linspace(0, np.pi, rows), np.linspace(0, 2 * np.pi, columns), indexing="ij")
    # Couture dans le dos.
    return np.stack([np.sin(phi) * np.sin(theta), np.sin(phi) * np.cos(theta), np.cos(phi)], -1)


def body_points(rows, columns):
    p = surface(sphere_directions(rows, columns), CENTER)
    p[..., 2] = np.maximum(p[..., 2], .10)
    return p


def enlarge(points, rows, columns):
    """Grille affinée par interpolation : la forme est lisse, seules les couleurs demandent de la finesse."""
    for axis, count in ((0, rows), (1, columns)):
        size = points.shape[axis]
        at = np.linspace(0, size - 1, count)
        low = np.minimum(at.astype(int), size - 2)
        part = (at - low).reshape((-1, 1, 1) if axis == 0 else (1, -1, 1))
        points = points.take(low, axis) * (1 - part) + points.take(low + 1, axis) * part
    return points


def body_color(p):
    x, y, z = p[..., 0], p[..., 1], p[..., 2]
    facing = smooth(.05, -.12, y)
    ellipse = lambda cx, cz, w, h: np.sqrt(((x - cx) / w) ** 2 + ((z - cz) / h) ** 2)
    white = smooth(1.015, .985, ellipse(0, .70, .52, .62))
    for side in (-1, 1):
        white = np.maximum(white, smooth(1.015, .985, ellipse(side * .30, 1.63, .37, .42)))
    white = np.maximum(white, smooth(1.015, .985, ellipse(0, 1.63 - .42 * .45, .37 * 1.35, .42 * .68))) * facing

    def mix(color, code, amount):
        return color * (1 - amount[..., None]) + linear(code) * amount[..., None]

    color = np.broadcast_to(linear("98a5b5"), p.shape)
    color = mix(color, "262c38", smooth(1.19, 1.23, z))
    color = mix(color, "ffffff", white)
    for side in (-1, 1):
        color = mix(color, "ffb0a8", smooth(1.1, .2, ellipse(side * .48, 1.45, .12, .075)) * facing * .8)
    # Ombre douce près du sol et sous la tête.
    shade = (.72 + .28 * smooth(.08, .55, z)) * (1 - .10 * np.exp(-((z - 1.17) / .07) ** 2) * (1 - white * .5))
    return color * shade[..., None]


# --- Formes ---
def grid(points, uv=False):
    """Surface à partir d'une grille refermée sur elle-même en colonnes."""
    rows, columns = points.shape[:2]
    index = np.arange(rows * columns).reshape(rows, columns)
    a, b, c, d = (s.ravel() for s in (index[:-1, :-1], index[1:, :-1], index[1:, 1:], index[:-1, 1:]))
    triangles = np.concatenate([np.stack([a, b, c], 1), np.stack([a, c, d], 1)])
    p = points.reshape(-1, 3)
    normal = np.zeros_like(p)
    face = np.cross(p[triangles[:, 1]] - p[triangles[:, 0]], p[triangles[:, 2]] - p[triangles[:, 0]])
    for i in range(3):
        np.add.at(normal, triangles[:, i], face)
    n = normal.reshape(points.shape)
    n[:, 0] = n[:, -1] = n[:, 0] + n[:, -1]
    for row in (0, -1):
        if np.ptp(points[row], axis=0).max() < 1e-6:
            n[row] = n[row].sum(0)
    n /= np.linalg.norm(n, axis=-1, keepdims=True) + 1e-12
    if ((p - p.mean(0)) * n.reshape(-1, 3)).sum() < 0:
        triangles, n = triangles[:, ::-1], -n
    u, v = np.meshgrid(np.linspace(0, 1, columns), np.linspace(0, 1, rows))
    return dict(p=p, n=n.reshape(-1, 3), t=triangles, uv=np.stack([u, v], -1).reshape(-1, 2) if uv else None)


def ball(center, size, shape=None, axes=None, rows=20, columns=33):
    p = sphere_directions(rows, columns)
    if shape:
        p = np.stack(shape(p[..., 0], p[..., 1], p[..., 2]), -1)
    p = p * np.array(size)
    if axes is not None:
        p = p @ np.array(axes)
    return grid(p + np.array(center))


def box(center, size, radius, tilt=0.):
    d = sphere_directions(12, 21)
    half = np.array(size) / 2 - radius
    soft = np.sign(d) * np.clip(np.abs(d) * 6, 0, 1) * half
    p = soft + d * radius
    c, s = np.cos(tilt), np.sin(tilt)
    return grid(p @ np.array([[1, 0, 0], [0, c, s], [0, -s, c]]) + np.array(center))


def tube(path, radius):
    path = np.array(path, float)
    along = np.gradient(path, axis=0)
    along /= np.linalg.norm(along, axis=1, keepdims=True)
    side = np.cross(along, [0, 1., 0.05])
    side /= np.linalg.norm(side, axis=1, keepdims=True)
    other = np.cross(along, side)
    angle = np.linspace(0, 2 * np.pi, 15)
    rings = [path[0] + 0 * angle[:, None] - along[0] * radius * .6]
    for i in range(len(path)):
        rings.append(path[i] + radius * (np.cos(angle)[:, None] * side[i] + np.sin(angle)[:, None] * other[i]))
    rings.append(path[-1] + 0 * angle[:, None] + along[-1] * radius * .6)
    return grid(np.stack(rings))


def bezier(a, b, c, d, count=20):
    t = np.linspace(0, 1, count)[:, None]
    a, b, c, d = map(np.array, (a, b, c, d))
    return (1 - t) ** 3 * a + 3 * (1 - t) ** 2 * t * b + 3 * (1 - t) * t * t * c + t ** 3 * d


# --- Matières : couleur, rugosité, transparence ---
MATERIALS = {
    "skin": ("ffffff", .60), "wing": ("98a5b5", .60), "dark": ("262c38", .60), "orange": ("ff9420", .42), "beak": ("e9730d", .45),
    "eye": ("0b0d12", .10), "glint": ("ffffff", .30), "line": ("12151c", .45), "white": ("f5f6fa", .30), "red": ("ff5a6e", .50),
    "microphone": ("20242e", .60), "ice": ("dff1ff", .18), "key": ("39414f", .45), "shadow": ("000000", 1.),
}


def turned(axis_y):
    """Axes d'une pièce posée sur le corps, tournée vers l'extérieur."""
    y = -np.array(axis_y)
    x = np.cross(y, [0, 0, 1.])
    x /= np.linalg.norm(x)
    return np.stack([x, y, np.cross(x, y)])


def parts():
    """Pièce -> (parent, point d'attache, [(matière, forme)]). Le point d'attache est l'origine de la pièce."""
    result = {}
    ex, ez = EYE
    r = .15
    for name, side in (("left", -1), ("right", 1)):
        eye = np.array([side * ex, -.76, ez])
        p, n = front(side * ex, ez)
        axes = turned(n)
        top = p + n * r * .69
        result[f"{name}_eye"] = ("head", eye, [
            ("eye", ball(p + n * r * .22, (r, r * .5, r * 1.15), axes=axes, rows=28, columns=49)),
            ("glint", ball(top + np.array([-r * .32, .012, r * .45]), (r * .30, r * .12, r * .32), axes=axes)),
            ("glint", ball(top + np.array([r * .32, .02, -r * .42]), (r * .14, r * .08, r * .14), axes=axes)),
        ])
        for kind, curve in (("smile", lambda u: .55 * r * (1 - 2 * u * u)), ("sleep", lambda u: -.55 * r * (1 - u * u) + .1 * r)):
            path = [np.add(*(lambda q: (q[0], q[1] * .012))(front(side * ex + u * r * .95, ez + curve(u)))) for u in np.linspace(-1, 1, 25)]
            result[f"{name}_{kind}"] = ("head", eye, [("line", tube(path, .026))])
        path = [np.add(*(lambda q: (q[0], q[1] * .015))(front(side * (ex + u * .11), ez + .245 - u * .055 - .02 * u * u))) for u in np.linspace(-1, 1, 15)]
        result[f"{name}_brow"] = ("head", np.array([side * ex, -.71, ez + .245]), [("line", tube(path, .022))])

        wing = lambda x, y, z: (x, y * (1 - .25 * np.maximum(0, -z)), z)
        result[f"{name}_wing"] = ("body", BODY_PIVOT, [("wing", ball((0, 0, -.276 * .8), (.085, .24, .276), wing))])

        f = .28
        foot = [ball((side * .36, -.42, .075), (f * .62, f * .80, .085))]
        for toe in (-1, 0, 1):
            foot.append(ball((side * .36 + toe * f * .40 + side * .05, -.42 - f * (.80 if toe == 0 else .68), .07), (f * .24, f * .36, .075)))
        result[f"{name}_foot"] = ("penguin", np.array([side * .36, -.30, .02]), [("orange", m) for m in foot])

    p, _ = front(0, 1.47)
    beak = lambda x, y, z: (x * (1 - .55 * np.maximum(0, -y)), y, z * (1 - .35 * np.maximum(0, -y)) - .35 * np.maximum(0, -y) ** 2)
    result["beak_low"] = ("head", HEAD_PIVOT, [("beak", ball(p + [0, .05, -.040], (.078, .086, .040), beak))])

    middle, radius = 1.66, .91
    top = surface(np.array([[0, 0, 1.]]), np.array([0, 0, middle]))[0][2]
    height = top - middle + .05
    arch = [(radius * np.cos(t), 0, middle + .02 + height * np.sin(t)) for t in np.linspace(0, np.pi, 49)]
    a, b = np.array([radius + .06, -.15, middle - .12]), np.array([.36, -.93, middle - .36])
    still = [("orange", ball(p + [0, .03, .02], (.10, .12, .065), beak)), ("white", tube(arch, .055)),
             ("white", tube(bezier(a, a + [.02, -.40, -.16], b + [.30, .02, -.02], b), .022)), ("microphone", ball(b, (.085, .06, .06)))]
    for side in (-1, 1):
        still += [("red", ball((side * (radius - .01), 0, middle), (.11, .27, .29))), ("white", ball((side * (radius + .075), 0, middle), (.075, .20, .22)))]
    result["head_parts"] = ("head", HEAD_PIVOT, still)
    result["tail"] = ("body", BODY_PIVOT, [("wing", ball((0, .67, .30), (.20, .26, .10)))])

    root = np.array([0, -.26, HEAD_PIVOT[2] + 1.225])
    feathers = []
    for x, angle, length in ((-.05, -.45, .15), (0, 0, .20), (.06, .45, .14)):
        c, s = np.cos(angle), np.sin(angle)
        feathers.append(("dark", ball(root + [x + s * length * .6, 0, length * .55 - .03], (.032, .032, length), axes=[[c, 0, -s], [0, 1, 0], [s, 0, c]])))
    result["tuft"] = ("head", root, feathers)

    board = np.array([0, -1.16, 0])
    keys = [("ice", box(board + [0, 0, .27], (1.25, .56, .54), .08)), ("white", box(board + [0, 0, .585], (1.10, .44, .07), .03, .10))]
    for row in range(3):
        for column in range(9):
            red = (row, column) in ((1, 0), (0, 8))
            keys.append(("red" if red else "key", box((-.44 + column * .11, -1.29 + row * .125, .622 + row * .0125), (.085, .095, .045), .014, .10)))
    result["keyboard"] = (None, board, keys + [("shadow", disc(board + [0, 0, .006], .95, .50))])
    result["shadow"] = (None, np.zeros(3), [("shadow", disc((0, -.10, 0), 1.15, .80))])
    return result


def disc(center, width, depth):
    x, y = np.meshgrid([-1, 1], [-1, 1])
    p = np.stack([x * width, y * depth, 0 * x], -1).reshape(-1, 3) + np.array(center)
    uv = np.stack([(x + 1) / 2, (y + 1) / 2], -1).reshape(-1, 2)
    return dict(p=p, n=np.tile([0, 0, 1.], (4, 1)), t=np.array([[0, 1, 3], [0, 3, 2]]), uv=uv)


# --- Fichier GLB ---
def png(pixels):
    rows, columns, channels = pixels.shape
    raw = b"".join(b"\1" + np.diff(np.concatenate([np.zeros((1, channels), np.uint8), line]).astype(np.int16), axis=0).astype(np.uint8).tobytes() for line in pixels)
    chunk = lambda kind, data: struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    header = struct.pack(">IIBBBBB", columns, rows, 8, {3: 2, 4: 6}[channels], 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")


class Glb:
    def __init__(self):
        self.data = b""
        self.json = dict(asset=dict(version="2.0"), scene=0, scenes=[dict(nodes=[])], nodes=[], meshes=[], materials=[],
                         accessors=[], bufferViews=[], images=[], textures=[], samplers=[dict(magFilter=9729, minFilter=9987)])

    def add(self, key, value):
        self.json[key].append(value)
        return len(self.json[key]) - 1

    def view(self, data, **more):
        self.data += b"\0" * (-len(self.data) % 4)
        start = len(self.data)
        self.data += data
        return self.add("bufferViews", dict(buffer=0, byteOffset=start, byteLength=len(data), **more))

    def accessor(self, array, kind, target=None):
        code = {np.dtype(np.float32): 5126, np.dtype(np.uint16): 5123}[array.dtype]
        value = dict(bufferView=self.view(array.tobytes(), **(dict(target=target) if target else {})), componentType=code, count=len(array), type=kind)
        if kind == "VEC3":
            value.update(min=array.min(0).tolist(), max=array.max(0).tolist())
        if kind == "SCALAR":
            value["count"] = array.size
        return self.add("accessors", value)

    def texture(self, pixels):
        image = self.add("images", dict(bufferView=self.view(png(pixels)), mimeType="image/png"))
        return self.add("textures", dict(source=image, sampler=0))

    def primitive(self, shape, material, origin, weights=None):
        up = lambda v: np.stack([v[:, 0], v[:, 2], -v[:, 1]], 1).astype(np.float32)
        attributes = dict(POSITION=self.accessor(up(shape["p"] - origin), "VEC3", 34962), NORMAL=self.accessor(up(shape["n"]), "VEC3", 34962))
        if shape["uv"] is not None:
            attributes["TEXCOORD_0"] = self.accessor(shape["uv"].astype(np.float32), "VEC2", 34962)
        if weights is not None:
            joints = np.zeros((len(weights), 4), np.uint16)
            joints[:, 1] = 1
            attributes["JOINTS_0"] = self.accessor(joints, "VEC4", 34962)
            attributes["WEIGHTS_0"] = self.accessor(np.stack([1 - weights, weights, 0 * weights, 0 * weights], 1).astype(np.float32), "VEC4", 34962)
        return dict(attributes=attributes, indices=self.accessor(shape["t"].astype(np.uint16).ravel(), "SCALAR", 34963), material=material)

    def save(self, path):
        self.data += b"\0" * (-len(self.data) % 4)
        self.json["buffers"] = [dict(byteLength=len(self.data))]
        text = json.dumps(self.json, separators=(",", ":")).encode()
        text += b" " * (-len(text) % 4)
        path.write_bytes(struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(self.data)) + struct.pack("<I4s", len(text), b"JSON") + text
                         + struct.pack("<I4s", len(self.data), b"BIN\0") + self.data)


def join(shapes):
    start = np.cumsum([0] + [len(s["p"]) for s in shapes])
    return dict(p=np.concatenate([s["p"] for s in shapes]), n=np.concatenate([s["n"] for s in shapes]),
                t=np.concatenate([s["t"] + o for s, o in zip(shapes, start)]), uv=shapes[0]["uv"])


def main():
    glb = Glb()
    color = body_color(enlarge(body_points(257, 513), 1024, 2048))
    encoded = np.where(color <= .0031308, color * 12.92, 1.055 * np.maximum(color, 1e-6) ** (1 / 2.4) - .055)
    skin = glb.texture((np.clip(encoded, 0, 1) * 255 + .5).astype(np.uint8))
    x, y = np.meshgrid(np.linspace(-1, 1, 128), np.linspace(-1, 1, 128))
    soft = np.zeros((128, 128, 4), np.uint8)
    soft[..., 3] = 120 * smooth(1, 0, np.sqrt(x * x + y * y)) + .5
    shadow = glb.texture(soft)

    materials = {}
    for name, (code, roughness) in MATERIALS.items():
        surface_ = dict(baseColorFactor=[*linear(code).tolist(), 1], metallicFactor=0, roughnessFactor=roughness)
        value = dict(name=name, pbrMetallicRoughness=surface_)
        if name == "skin":
            surface_["baseColorTexture"] = dict(index=skin)
        if name == "glint":
            value["emissiveFactor"] = [1, 1, 1]
        if name == "shadow":
            surface_.update(baseColorFactor=[1, 1, 1, 1], baseColorTexture=dict(index=shadow))
            value.update(alphaMode="BLEND", extensions=dict(KHR_materials_unlit={}))
        materials[name] = glb.add("materials", value)
    glb.json["extensionsUsed"] = ["KHR_materials_unlit"]

    nodes, pivots = {}, {"penguin": np.zeros(3), "body": BODY_PIVOT, "head": HEAD_PIVOT}
    up = lambda v: [float(v[0]), float(v[2]), float(-v[1])]

    def node(name, parent, pivot, **more):
        nodes[name] = glb.add("nodes", dict(name=name, translation=up(pivot - (pivots[parent] if parent else 0)), **more))
        if parent:
            glb.json["nodes"][nodes[parent]].setdefault("children", []).append(nodes[name])
        else:
            glb.json["scenes"][0]["nodes"].append(nodes[name])

    node("penguin", None, np.zeros(3))
    node("body", "penguin", BODY_PIVOT)
    node("head", "body", HEAD_PIVOT)
    for name, (parent, pivot, shapes) in parts().items():
        # Les ailes sont décrites autour de l'épaule.
        origin = np.zeros(3) if name.endswith("_wing") else pivot
        groups = {}
        for material, shape in shapes:
            groups.setdefault(material, []).append(shape)
        mesh = glb.add("meshes", dict(name=name, primitives=[glb.primitive(join(g), materials[m], origin) for m, g in groups.items()]))
        node(name, parent, pivot, mesh=mesh)

    points = body_points(96, 129)
    shape = grid(points, uv=True)
    primitive = glb.primitive(shape, materials["skin"], np.zeros(3), smooth(.86, 1.42, shape["p"][:, 2]))
    mesh = glb.add("meshes", dict(name="skin", primitives=[primitive]))
    inverse = np.tile(np.eye(4, dtype=np.float32), (2, 1, 1))
    for i, pivot in enumerate((BODY_PIVOT, HEAD_PIVOT)):
        inverse[i, 3, :3] = -np.array(up(pivot))
    glb.json["skins"] = [dict(joints=[nodes["body"], nodes["head"]], inverseBindMatrices=glb.accessor(inverse.reshape(2, 16), "MAT4"))]
    node("skin", "penguin", np.zeros(3), mesh=mesh, skin=0)
    glb.save(OUT)
    print(OUT.name, OUT.stat().st_size // 1024, "Ko,", sum(a["count"] for a in glb.json["accessors"] if a["type"] == "SCALAR") // 3, "triangles")


if __name__ == "__main__":
    main()

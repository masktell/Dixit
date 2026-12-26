"""Pétrel géant, seconde étape, dans Blender : allège les formes, pose les plumes, calcule les ombres douces et écrit petrel.glb. Voir README.md."""
import bpy, sys, os, math, json, struct, pickle, time, numpy as np
from mathutils.kdtree import KDTree
from mathutils.bvhtree import BVHTree
from mathutils import Vector
HERE = os.path.dirname(os.path.abspath(__file__)); BUILD = HERE + "/build"; OUT = HERE + "/../../app/src/main/assets/petrel.glb"; D = pickle.load(open(BUILD + "/shapes.pkl", "rb")); rng = np.random.default_rng(1); T0 = time.time()
bpy.ops.wm.read_factory_settings(use_empty=True); sc = bpy.context.scene
sm = lambda a, b, x: (lambda t: t*t*(3 - 2*t))(np.clip((x - a)/(b - a), 0, 1)); unit = lambda v: v/(np.linalg.norm(v, axis=-1, keepdims=True) + 1e-12)
lin = lambda c: tuple((lambda v: v/12.92 if v <= .04045 else ((v + .055)/1.055)**2.4)(int(c[i:i+2], 16)/255) for i in (0, 2, 4)); srgb = lambda v: np.where(v <= .0031308, v*12.92, 1.055*np.clip(v, 0, None)**(1/2.4) - .055)
chest, top, R = D["chest"], D["top"], D["R"]; axis = top - chest
# --- Squelette : nom, parent, position, orientation ---
I = np.eye(3); at = lambda s: chest + axis*s; LID = D["lids"]
def around(x): x = unit(x); y = unit(np.cross([0, 0, 1.], x)); return np.stack([x, y, np.cross(x, y)], 1)
eyes = [LID[0, :3], LID[3, :3]]
BONES = [("root", -1, np.zeros(3), I), ("body", 0, np.array([0, .12, .40]), I), ("neck1", 1, at(.18), I), ("neck2", 2, at(.50), I), ("head", 3, at(.84), R), ("tuft", 4, D["pieces"] and top + R @ np.array([0, -.09, .27]), R), ("jaw", 4, D["jaw"], R),
         ("tail", 1, np.array([0, .62, .73]), I), ("wing_l", 1, np.array([-.30, -.36, .92]), I), ("wing_r", 1, np.array([.30, -.36, .92]), I), ("foot_l", 0, np.array([-.19, .10, .04]), I), ("foot_r", 0, np.array([.19, .10, .04]), I), ("eye_l", 4, eyes[0], R), ("eye_r", 4, eyes[1], R)]
BONES += [(f"lid_{n}", 4, LID[i, :3], around(LID[i, 3:])) for i, n in ((0, "top_l"), (1, "low_l"), (3, "top_r"), (4, "low_r"))]
for side_, w_ in zip("lr", D["wings"]):  # grande aile : épaule, coude, poignet ; tourner dans le sens positif la rabat
    x_ = unit(w_["along"]); z_ = w_["nr"]*np.sign(np.cross(w_["nr"], x_) @ w_["trail"]); z_ = unit(z_ - x_*(z_ @ x_)); r_ = np.stack([x_, np.cross(z_, x_), z_], 1)
    for n_, par, k_ in (("arm", 1, 0), ("fore", len(BONES), 10), ("hand", len(BONES) + 1, 19)): BONES.append((f"{n_}_{side_}", par, w_["arm"][k_], r_))
B = {b[0]: i for i, b in enumerate(BONES)}; TAGS = {7: "eye_l", 8: "eye_r", 1: "lid_top_l", 2: "lid_low_l", 4: "lid_top_r", 5: "lid_low_r", 23: "jaw", 24: "jaw", 40: "tuft", 30: "tail", 60: "wing_l", 61: "wing_r", 50: "foot_l", 51: "foot_r"}
def weights(p, tag, head):
    """Poids de chaque point ; cou souple, cuisses entre le corps et les pattes."""
    n = len(p); W = np.zeros((n, len(BONES))); s = (p - chest) @ axis/(axis @ axis); s = np.where(p[:, 2] < .75, 0, s); h = np.maximum(sm(.60, .90, s), head); c2 = np.maximum(sm(.36, .70, s), h); c1 = np.maximum(sm(.02, .42, s), c2)
    W[:, B["head"]] = h; W[:, B["neck2"]] = c2 - h; W[:, B["neck1"]] = c1 - c2; rest = 1 - c1
    for f, x, me in (("foot_l", -.19, 50), ("foot_r", .19, 51)):
        k = sm(.42, .20, p[:, 2])*sm(.24, .13, np.hypot(p[:, 0] - x, p[:, 1] - .11)); k = np.where(tag == me, sm(.42, .20, p[:, 2]), np.where((tag == 50) | (tag == 51), 0, k)); W[:, B[f]] = rest*k; rest = rest*(1 - k)
    k = sm(.55, .85, p[:, 1])*(p[:, 2] > .5); W[:, B["tail"]] = rest*k; W[:, B["body"]] = rest*(1 - k)
    for t, b in TAGS.items():
        if b in ("foot_l", "foot_r"): continue
        q = tag == t; W[q] = 0; W[q, B[b]] = 1
    for t, side_, w_ in ((70, "l", D["wings"][0]), (71, "r", D["wings"][1])):
        q = np.flatnonzero(tag == t)
        if len(q): a = np.linalg.norm(p[q][:, None] - w_["arm"][None], axis=2).argmin(1); h_ = sm(15, 23, a); f_ = sm(6, 14, a)*(1 - h_); W[q] = 0; W[q, B["hand_" + side_]] = h_; W[q, B["fore_" + side_]] = f_; W[q, B["arm_" + side_]] = 1 - h_ - f_
    return W
# --- Pièces : grilles allégées, détail fin gardé en texture ---
def normals(p, t):
    f = np.cross(p[t[:, 1]] - p[t[:, 0]], p[t[:, 2]] - p[t[:, 0]]); return np.stack([np.bincount(t.ravel(), np.repeat(f[:, k], 3), len(p)) for k in range(3)], 1)
def slim(p, c, shape, rows, cols):
    a, b = shape; G = p.reshape(a, b, 3); du = np.gradient(G, axis=0); dv = np.gradient(np.concatenate([G[:, -2:-1], G, G[:, 1:2]], 1), axis=1)[:, 1:-1]; n = np.cross(du, dv); n[:, 0] = n[:, -1] = n[:, 0] + n[:, -1]
    for i, j in ((0, 1), (-1, -2)):
        if np.linalg.norm(G[i] - G[i, :1], axis=1).max() < 1e-6: n[i] = unit(n[j]).mean(0)
    n = unit(n); i, j = np.meshgrid(rows, cols, indexing="ij"); P, Nn, C = G[i, j], n[i, j], c.reshape(a, b, 3)[i, j]; x, y = len(rows), len(cols); ix = np.arange(x*y).reshape(x, y)
    t = np.concatenate([np.stack([ix[:-1, :-1], ix[1:, :-1], ix[1:, 1:]], -1).reshape(-1, 3), np.stack([ix[:-1, :-1], ix[1:, 1:], ix[:-1, 1:]], -1).reshape(-1, 3)]); P, Nn, C = P.reshape(-1, 3), Nn.reshape(-1, 3), C.reshape(-1, 3)
    if ((P - P.mean(0))*Nn).sum() < 0: Nn = -Nn
    ar = np.cross(P[t[:, 1]] - P[t[:, 0]], P[t[:, 2]] - P[t[:, 0]]); t = t[np.linalg.norm(ar, axis=1) > 1e-10]; ar = np.cross(P[t[:, 1]] - P[t[:, 0]], P[t[:, 2]] - P[t[:, 0]]); flip = (ar*Nn[t].mean(1)).sum(1) < 0; t[flip] = t[flip][:, ::-1]
    return P, Nn, C, t, np.stack([j.ravel()/(b - 1), i.ravel()/(a - 1)], 1)
def steps(n, k): return np.unique(np.linspace(0, n - 1, min(n, k)).round().astype(int))
def resize(c, h, w):
    a, b = c.shape[:2]; y, x = np.linspace(0, a - 1, h), np.linspace(0, b - 1, w); i, j = np.minimum(y.astype(int), a - 2), np.minimum(x.astype(int), b - 2); f, g = (y - i)[:, None, None], (x - j)[None, :, None]
    return (c[i][:, j]*(1 - g) + c[i][:, j + 1]*g)*(1 - f) + (c[i + 1][:, j]*(1 - g) + c[i + 1][:, j + 1]*g)*f
def save(name, px, alpha=None):
    h, w = px.shape[:2]; im = bpy.data.images.new(name, w, h, alpha=alpha is not None); im.alpha_mode = "CHANNEL_PACKED"; im.colorspace_settings.name = "sRGB"; a = np.ones((h, w, 4), np.float32); a[..., :3] = srgb(np.clip(px, 0, 1)); a[..., 3] = 1 if alpha is None else alpha; im.pixels.foreach_set(a[::-1].ravel()); im.filepath_raw = f"{BUILD}/{name}.png"; im.file_format = "PNG"; im.save()
GROUPS = {}
def add(group, p, n, c, t, uv, tag, head):
    GROUPS.setdefault(group, []).append((p, n, c, t, uv, np.full(len(p), tag) if np.isscalar(tag) else tag, np.full(len(p), head) if np.isscalar(head) else head))
horn = np.zeros((1024, 1024, 3)); cut = {20: (0, 448), 21: (448, 704), 23: (704, 1024)}; eye = np.zeros((512, 1024, 3)); ns = np.random.default_rng(4)
def cloud(h, w, fy, fx, seed):
    g = np.random.default_rng(seed); s = 0
    for o in range(5): k = g.random((int(fy*2**o) + 2, int(fx*2**o) + 2, 1)); s = s + resize(k, h, w)[..., 0]/2**o
    return (s - s.min())/np.ptp(s)
for p, t, c, ro, hd, tag, shape in D["pieces"]:
    if shape == (0, 0):  # peau d'un seul tenant : allégée par Blender
        me = bpy.data.meshes.new("s"); me.from_pydata(p.tolist(), [], t.tolist()); o = bpy.data.objects.new("s", me); sc.collection.objects.link(o); d = o.modifiers.new("d", "DECIMATE"); d.ratio = .11; e = o.evaluated_get(bpy.context.evaluated_depsgraph_get()).to_mesh()
        P = np.array([v.co[:] for v in e.vertices]); F = np.array([f.vertices[:] for f in e.polygons]); hn = unit(normals(p, t)); hn = hn*np.sign((hn*(p - p.mean(0))).sum()); kd = KDTree(len(p)); [kd.insert(v, i) for i, v in enumerate(p.tolist())]; kd.balance(); near = np.array([kd.find(v)[1] for v in P.tolist()]); bpy.data.objects.remove(o)
        ar = np.cross(P[F[:, 1]] - P[F[:, 0]], P[F[:, 2]] - P[F[:, 0]]); fl = (ar*hn[near][F].mean(1)).sum(1) < 0; F[fl] = F[fl][:, ::-1]; add("skin", P, hn[near], c[near]*.45, F, None, 0, 0.)
        continue
    a, b = shape
    if tag in (7, 8): P = slim(p, c, shape, steps(a, 24), steps(b, 41)); k = tag - 7; eye[:, 512*k:512*(k + 1)] = resize(c.reshape(a, b, 3), 512, 512); P[4][:, 0] = (P[4][:, 0]*.996 + .002 + k)/2; add("eye", P[0], P[1], np.ones_like(P[2]), P[3], P[4], tag, hd)
    elif tag in cut:
        y0, y1 = cut[tag]; P = slim(p, c, shape, steps(a, 46), steps(b, 41)); h = y1 - y0; mottle = .66 + .44*sm(.25, .75, cloud(h, 1024, 30, 9, tag)); horn[y0:y1] = resize(c.reshape(a, b, 3), h, 1024)*mottle[..., None]; P[4][:, 1] = (y0 + 1 + P[4][:, 1]*(h - 2))/1024; add("horn", P[0], P[1], np.ones_like(P[2]), P[3], P[4], tag, hd)
    elif ro == .45: P = slim(p, c, shape, np.unique(np.round(np.array([0, .12, .25, .38, .5, .62, .74, .80, .85, .90, .93, .95, .97, 1])*(a - 1)).astype(int)), steps(b, 33)); add("lid", P[0], P[1], P[2], P[3], None, tag, hd)
    elif tag in (60, 61): P = slim(p, c, shape, steps(a, 20), steps(b, 25)); add("skin", P[0], P[1], P[2]*.6, P[3], None, tag, hd)
    else: P = slim(p, c, shape, steps(a, 26), steps(b, 17)); add("plastic" if ro in (.3, .25) or (ro == .5 and hd) or (ro == .6 and tag == 0) else "leg", P[0], P[1], P[2], P[3], None, tag, hd)
save("corne", horn); save("oeil", eye)
# --- Plumes : cartes cintrées, deux finesses ---
H, W = 640, 256
def plume(kind, seed):
    g = np.random.default_rng(seed); t, u = np.meshgrid((np.arange(H) + .5)/H, (np.arange(W) + .5)/W*2 - 1, indexing="ij"); a = np.abs(u); side = (u > 0).astype(int)
    N, slope, loose = ((64, .24, .10), (150, .13, .04), (30, .34, .30))[kind]; b = t - slope*a; k = np.floor(b*N).astype(int) + 60; fr = b*N - np.floor(b*N)
    root = np.clip(b, 0, 1); end = np.sqrt(np.clip(1 - np.clip((t - .42)/.565, 0, 1)**(2. if kind != 1 else 2.4), 0, 1)); w = np.sqrt(np.clip(1 - np.clip(1 - root/.30, 0, 1)**2, 0, 1))*end*(.95 if kind != 1 else np.where(side == 1, .95, .55))
    e = np.maximum(w*(1 + g.uniform(-.16*loose - .006, .006, (2, 400))[side, k]), 1e-4); x = a/e; lo = np.maximum(loose, sm(.30, .08, t)); gap = lo*sm(.35, 1., x)*.85 + .15*lo
    al = sm(1.03, .74, x)*sm(0, .16, (1 - gap) - np.abs(2*fr - 1) + .16)
    for _ in range(0):
        b0, sd, wd = g.uniform(.2, .8), g.integers(0, 2), g.uniform(.006, .020); al *= 1 - (side == sd)*sm(1, .6, np.abs(b - b0)/(wd*np.clip(x - .25, 0, 1) + 1e-5))*(x > .28)
    q = sm(.030*(1.15 - t), .012*(1.15 - t), a); al = np.maximum(al, q*(t < .97)*(t > .01)); sh = (.93 + .08*np.cos(2*np.pi*(fr - .5)))*(1 + g.uniform(-.06, .06, (2, 400))[side, k])*(1 - .10*np.exp(-(a/.10)**2)); sh = sh*(1 - q) + 1.10*q
    return np.clip(sh/1.5, 0, 1), np.clip(al, 0, 1)
atlas = np.zeros((2*H, 3*W, 4), np.float32); atlas[..., 3] = 1
for i in range(3):
    for j in range(2): atlas[j*H:(j + 1)*H, i*W:(i + 1)*W, 0], atlas[j*H:(j + 1)*H, i*W:(i + 1)*W, 1] = plume(i, 10*i + j + 3)
save("plumes", np.repeat(np.clip(atlas[..., :1]*1.5/1.25, 0, 1), 3, 2), atlas[..., 1])
FE = D["feathers"]; kinds = FE[:, 16].astype(int)
for fine, (nt, nu) in ((kinds != 2, (6, 3)), (kinds == 2, (3, 3))):
    F = FE[fine]; n = len(F); base, tip, nr, c0, c1 = (F[:, 3*i:3*i + 3] for i in range(5)); w, kind, edge, bend, spot, tone, fh, fl = F[:, 15:].T
    tone = 1 + (tone - 1)*.50; spot = spot*.65; edge = edge*.7; z = tip - base; L = np.linalg.norm(z, axis=1); z = unit(z); x = unit(np.cross(nr, z)); y = np.cross(z, x); y *= np.sign((y*nr).sum(1))[:, None]; t, u = np.meshgrid(np.linspace(0, 1, nt), np.linspace(-1, 1, nu), indexing="ij"); t, u = t.ravel(), u.ravel(); wide = w*np.array([1.22, 1.15, 1.25])[kind.astype(int)]
    back = .16*L; al = t[None]*(L + back)[:, None] - back[:, None]; tw = rng.normal(size=n)*.10; arch = rng.uniform(.14, .34, n); P = base[:, None] + z[:, None]*al[..., None] + x[:, None]*(u[None]*wide[:, None])[..., None] + y[:, None]*(-(bend + rng.uniform(0, .05, n))[:, None]*L[:, None]*t[None]**2 - arch[:, None]*wide[:, None]*u[None]**2 + tw[:, None]*wide[:, None]*u[None] + (.004*rng.random(n)*(kind != 1))[:, None])[..., None]
    lerp = lambda a, b, k: a*(1 - k) + b*k; C = lerp(c0[:, None], c1[:, None], sm(.25, .95, t)[None, :, None]); k = (spot[:, None]*np.exp(-(u/.62)**2 - ((t - .70)/.17)**2)[None])[..., None]; C = lerp(C, np.array(lin("2a211b")), np.clip(k*.9, 0, 1)); k = (edge[:, None]*(sm(.80, 1., t)*.75 + .25*np.abs(u)**3)[None])[..., None]; C = lerp(C, np.array(lin("dccdb8")), np.clip(k, 0, 1)); C = C*tone[:, None, None]*(.62 + .38*t)[None, :, None]*1.25
    tone_ = 0; nn = unit(nr[:, None]*1.1 + y[:, None] + x[:, None]*(2*arch[:, None]*u[None])[..., None] + z[:, None]*(2*bend[:, None]*t[None])[..., None]); ix = np.arange(nt*nu).reshape(nt, nu); q = np.concatenate([np.stack([ix[:-1, :-1], ix[:-1, 1:], ix[1:, 1:]], -1).reshape(-1, 3), np.stack([ix[:-1, :-1], ix[1:, 1:], ix[1:, :-1]], -1).reshape(-1, 3)]); T = (q[None] + (np.arange(n)*nt*nu)[:, None, None]).reshape(-1, 3)
    va = rng.integers(0, 2, n); uv = np.stack([(kind[:, None] + .004 + .992*(u[None]*rng.choice([-1, 1], n)[:, None] + 1)/2)/3, (va[:, None] + .002 + .996*t[None])/2], -1).reshape(-1, 2); P = P.reshape(-1, 3); nn = nn.reshape(-1, 3); ar = np.cross(P[T[:, 1]] - P[T[:, 0]], P[T[:, 2]] - P[T[:, 0]]); f_ = (ar*nn[T].mean(1)).sum(1) < 0; T[f_] = T[f_][:, ::-1]
    add("feather", P, nn, C.reshape(-1, 3), T, uv, np.repeat(fl, nt*nu).astype(int), np.repeat(fh, nt*nu)); GROUPS["feather"][-1] += (np.repeat(np.where((fl >= 70)[:, None], base, base*.5 + tip*.5), nt*nu, 0),)
# --- Fusion et ombres douces fixes, calculées par Blender ---
M = {}
for g, L_ in GROUPS.items():
    o_ = np.cumsum([0] + [len(x[0]) for x in L_]); M[g] = dict(p=np.concatenate([x[0] for x in L_]), n=np.concatenate([x[1] for x in L_]), c=np.concatenate([x[2] for x in L_]), t=np.concatenate([x[3] + o for x, o in zip(L_, o_)]), uv=np.concatenate([x[4] for x in L_]) if L_[0][4] is not None else None, tag=np.concatenate([x[5] for x in L_]), head=np.concatenate([x[6] for x in L_]), at=np.concatenate([x[7] if len(x) > 7 else x[0] for x in L_]))
allp, allt, k = [], [], 0
for m in M.values(): allp.append(m["p"]); allt.append(m["t"] + k); k += len(m["p"])
allp = np.concatenate(allp); allt = np.concatenate(allt); wide_ = np.concatenate([m["tag"] for m in M.values()])[allt[:, 0]] >= 70; trees = [BVHTree.FromPolygons(allp.tolist(), allt[q].tolist()) for q in (~wide_, wide_)]; g = np.random.default_rng(2)
RAYS = 40; dirs = unit(g.normal(size=(RAYS, 3))); dirs[:, 2] += .15; dirs = unit(dirs)
for name, m in M.items():
    N_ = unit(m["n"]); ao = np.ones(len(N_)); O = m["p"] + N_*.012
    for i in range(len(N_)):
        tree = trees[int(m["tag"][i] >= 70)]; s = a = 0.; o = Vector(O[i]); dd = dirs*np.sign(dirs @ N_[i])[:, None]; ww = dd @ N_[i]
        for d, w_ in zip(dd[i % 2::2].tolist(), ww[i % 2::2].tolist()):
            h = tree.ray_cast(o, d, .45)[3]; s += w_; a += w_*(1 if h is None else min(1, h/.45)**.7)
        ao[i] = a/s
    m["ao"] = ao; print("OMBRE", name, len(N_), len(m["t"]), ao.mean().round(2), round(time.time() - T0), flush=True)
# Aucune plume ne tranche avec ses voisines : clarté ramenée près de la médiane locale.
m = M["feather"]; n1 = int((kinds != 2).sum()); card = np.concatenate([np.repeat(np.arange(n1), 18), n1 + np.repeat(np.arange(len(kinds) - n1), 9)]); nb = np.bincount(card); mid = np.stack([np.bincount(card, m["p"][:, k])/nb for k in range(3)], 1); lum = np.bincount(card, m["c"].mean(1)*np.clip(m["ao"]*1.25, 0, 1))/nb
kd = KDTree(len(mid)); [kd.insert(v, i) for i, v in enumerate(mid.tolist())]; kd.balance(); med = np.array([np.median(lum[[q[1] for q in kd.find_n(v, 14)]]) for v in mid.tolist()]); gain = np.clip(lum, med*.84, med*1.10)/(lum + 1e-9); m["c"] = m["c"]*gain[card][:, None]; print("TEINTES corrigées", int((abs(gain - 1) > .02).sum()), "sur", len(gain))
# Rémiges, queue et épi se voient des deux côtés ; le reste du plumage seulement par l'endroit.
both = np.concatenate([kinds[kinds != 2], kinds[kinds == 2]])[card] == 1; both |= np.isin(m["tag"], (30, 40, 70, 71)); parts = {}
for name, q in (("feather", ~both), ("quill", both)): new = np.cumsum(q) - 1; parts[name] = {k: v[q] for k, v in m.items() if k != "t"}; parts[name]["t"] = new[m["t"][q[m["t"][:, 0]]]]
M.update(parts)
# --- Écriture du fichier glb (repère : X à droite, Y en haut, Z vers nous) ---
K = np.array([[1, 0, 0], [0, 0, 1], [0, -1, 0.]]); buf = bytearray(); J = dict(asset=dict(version="2.0"), scene=0, scenes=[dict(nodes=[])], nodes=[], meshes=[], materials=[], accessors=[], bufferViews=[], images=[], textures=[], samplers=[dict(magFilter=9729, minFilter=9987)], skins=[])
def view(b, target=None):
    while len(buf) % 4: buf.append(0)
    v = dict(buffer=0, byteOffset=len(buf), byteLength=len(b)); target and v.update(target=target); buf.extend(b); J["bufferViews"].append(v); return len(J["bufferViews"]) - 1
def acc(a, kind, target=None, norm=False, box=False):
    t = {"float32": 5126, "uint32": 5125, "uint16": 5123, "uint8": 5121}[str(a.dtype)]; d = dict(bufferView=view(a.tobytes(), target), componentType=t, count=len(a) if kind != "SCALAR" else a.size, type=kind); norm and d.update(normalized=True); box and d.update(min=a.min(0).tolist(), max=a.max(0).tolist()); J["accessors"].append(d); return len(J["accessors"]) - 1
TEX = {}
def tex(name):
    if name in TEX: return dict(index=TEX[name])
    TEX[name] = len(J["textures"]); J["images"].append(dict(bufferView=view(open(f"{BUILD}/{name}.png", "rb").read()), mimeType="image/png")); J["textures"].append(dict(sampler=0, source=len(J["images"]) - 1)); return dict(index=len(J["textures"]) - 1)
def quat(m):
    from mathutils import Matrix; q = Matrix(m.tolist()).to_quaternion(); return [q.x, q.y, q.z, q.w]
rest = [(K @ p, K @ r @ K.T) for _, _, p, r in BONES]
for i, (name, par, *_ ) in enumerate(BONES):
    p, r = rest[i]
    if par >= 0: P0, R0 = rest[par]; p, r = R0.T @ (p - P0), R0.T @ r
    J["nodes"].append(dict(name=name, translation=[float(v) for v in p], rotation=quat(r))); par >= 0 and J["nodes"][par].setdefault("children", []).append(i)
inv = []
for p, r in rest: m4 = np.eye(4); m4[:3, :3] = r.T; m4[:3, 3] = -r.T @ p; inv.append(m4.T.ravel())
J["skins"].append(dict(joints=list(range(len(BONES))), inverseBindMatrices=acc(np.array(inv, np.float32), "MAT4"), skeleton=0)); J["scenes"][0]["nodes"].append(0)
# Reflets des yeux, portés par la tête, et ombre douce au sol : tous deux sans éclairage.
def flat(name, p, uv, t, parent, **material):
    J["materials"].append(dict(name=name, pbrMetallicRoughness=dict(metallicFactor=0, roughnessFactor=1, **material.pop("color")), extensions=dict(KHR_materials_unlit={}), **material))
    at_ = dict(POSITION=acc(p.astype(np.float32), "VEC3", 34962, box=True), NORMAL=acc(np.tile(np.array([0, 1, 0], np.float32), (len(p), 1)), "VEC3", 34962), TEXCOORD_0=acc(uv.astype(np.float32), "VEC2", 34962))
    J["meshes"].append(dict(name=name, primitives=[dict(attributes=at_, indices=acc(t.astype(np.uint32).ravel(), "SCALAR", 34963), material=len(J["materials"]) - 1)])); J["nodes"].append(dict(name=name, mesh=len(J["meshes"]) - 1))
    (J["scenes"][0]["nodes"] if parent is None else J["nodes"][B[parent]]["children"]).append(len(J["nodes"]) - 1)
J["extensionsUsed"] = ["KHR_materials_unlit"]; P, T, a = [], [], np.linspace(0, 2*np.pi, 25)[:-1]
for e, side_ in (("eye_l", -.10), ("eye_r", .10)):
    for x, y, z, r in ((-.36, .42, .83, .021), (.34, -.30, .89, .009)):
        d = unit(np.array([x + side_, y, z])); u = unit(np.cross([0, 1., 0], d)); v = np.cross(d, u); o = np.array(J["nodes"][B[e]]["translation"]) + d*.1205; k = 25*len(P)
        P.append(np.concatenate([[o + d*r*.25], o + d*r*.12 + r*(np.cos(a)[:, None]*u + np.sin(a)[:, None]*v)])); T += [[k, k + 1 + i, k + 1 + (i + 1) % 24] for i in range(24)]
P = np.concatenate(P); flat("glint", P, np.zeros((len(P), 2)), np.array(T), "head", color=dict(baseColorFactor=[1, 1, 1, 1]))
x, y = np.meshgrid(np.linspace(-1, 1, 128), np.linspace(-1, 1, 128)); save("ombre", np.zeros((128, 128, 3)), .62*np.clip(1 - np.hypot(x, y), 0, 1)**1.6); q = np.array([[-1, -1], [1, -1], [1, 1], [-1, 1.]])
flat("shadow", np.stack([q[:, 0]*.85, 0*q[:, 0] + .002, q[:, 1]*1.15], 1), (q + 1)/2, np.array([[0, 2, 1], [0, 3, 2]]), None, color=dict(baseColorTexture=tex("ombre")), alphaMode="BLEND")
def check(g, m, joint, weight):
    """Arrête la fabrication si un point n'est pas entièrement porté, ou si une patte en suit une autre."""
    assert (weight.sum(1) == 255).all(), f"poids incomplets : {g}"
    for tag, foot in ((50, "foot_l"), (51, "foot_r")):
        low = (m["tag"] == tag) & (m["p"][:, 2] < .17); assert (np.where(joint[low] == B[foot], weight[low], 0).sum(1) == 255).all(), f"patte mal attachée : {g}"
MATS = dict(skin=(.7, None), eye=(.12, "oeil"), horn=(.34, "corne"), lid=(.5, None), plastic=(.28, None), leg=(.5, None), feather=(.68, "plumes"), quill=(.68, "plumes")); total = [0, 0]
for g, m in M.items():
    m["ao"] = np.where((m["tag"] >= 1) & (m["tag"] <= 6), np.maximum(m["ao"], .66), m["ao"])
    rough, image = MATS[g]; mat = dict(name=g, doubleSided=g in ("quill", "lid", "horn"), pbrMetallicRoughness=dict(metallicFactor=0, roughnessFactor=rough))
    if image: mat["pbrMetallicRoughness"]["baseColorTexture"] = tex(image)
    if g in ("feather", "quill"): mat.update(alphaMode="MASK", alphaCutoff=.45)
    J["materials"].append(mat); s = {"feather": .92, "quill": .92, "skin": .35, "eye": .55}.get(g, .8); c = np.clip(m["c"]*np.where(m["tag"] >= 70, 1.75, 2.2 if g == "skin" else 1.)[:, None]*(1 - np.where(m["tag"] >= 70, .6, 1)[:, None]*(s - s*np.clip(m["ao"]*1.25, 0, 1))[:, None]), 0, 1)
    W = weights(m["at"], m["tag"], m["head"]); o = np.argsort(-W, 1)[:, :4]; w = np.take_along_axis(W, o, 1); w /= w.sum(1, keepdims=True); wq = np.round(w*255).astype(int); wq[:, 0] += 255 - wq.sum(1); check(g, m, o, wq); o = np.where(wq > 0, o, 0)
    at_ = dict(POSITION=acc((m["p"] @ K.T).astype(np.float32), "VEC3", 34962, box=True), NORMAL=acc(unit(m["n"] @ K.T).astype(np.float32), "VEC3", 34962), COLOR_0=acc(np.concatenate([np.round(c*65535), np.full((len(c), 1), 65535)], 1).astype(np.uint16), "VEC4", 34962, True), JOINTS_0=acc(o.astype(np.uint8), "VEC4", 34962), WEIGHTS_0=acc(wq.astype(np.uint8), "VEC4", 34962, True))
    if m["uv"] is not None: at_["TEXCOORD_0"] = acc(m["uv"].astype(np.float32), "VEC2", 34962)
    J["meshes"].append(dict(name=g, primitives=[dict(attributes=at_, indices=acc(m["t"].astype(np.uint32).ravel(), "SCALAR", 34963), material=len(J["materials"]) - 1)])); J["nodes"].append(dict(name="mesh_" + g, mesh=len(J["meshes"]) - 1, skin=0)); J["scenes"][0]["nodes"].append(len(J["nodes"]) - 1); total[0] += len(c); total[1] += len(m["t"])
J["buffers"] = [dict(byteLength=len(buf))]; js = json.dumps(J, separators=(",", ":")).encode(); js += b" "*(-len(js) % 4); buf.extend(b"\0"*(-len(buf) % 4)); J["buffers"][0]["byteLength"] = len(buf)
names = "root body neck1 neck2 head tuft jaw tail wing_l wing_r foot_l foot_r eye_l eye_r lid_top_l lid_low_l lid_top_r lid_low_r arm_l fore_l hand_l arm_r fore_r hand_r".split()
size = 28 + len(js) + len(buf); assert [b[0] for b in BONES] == names, "os inattendus"; assert total[0] < 160_000 and size < 12e6, f"modèle trop lourd : {total}, {size}"
open(OUT, "wb").write(struct.pack("<III", 0x46546C67, 2, size) + struct.pack("<II", len(js), 0x4E4F534A) + js + struct.pack("<II", len(buf), 0x004E4942) + buf); print("GLB", total, round(size/1e6, 1), "Mo", flush=True)

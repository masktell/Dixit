"""Pétrel géant, première étape : formes, couleurs et plumes. Bec vers -Y, Z vers le haut. Voir README.md."""
import pathlib, pickle
import numpy as np
from scipy.spatial import cKDTree
from scipy.interpolate import PchipInterpolator
from skimage.measure import marching_cubes
import forms as m
from forms import ball, linear as lin, smooth

OUT = pathlib.Path(__file__).parent / "build"
N = lambda v: np.array(v, float)/np.linalg.norm(v)
V = dict(  # tête, cou, corps, bec (longueur, hauteur), œil, aile ouverte
    h=.31, neck=.56, B=1.0, L=.60, H=.25, eye=.098, W=2.15)
CREAM, BROWN, DARK, MID, PALE = "f1e9dc", "5f4f43", "30271f", "6f5e50", "c6b7a3"

def sweep(path, side, up, rs, ru, n=25):
    a = np.linspace(0, 2*np.pi, n); R = [path[0] + 0*a[:, None]]
    for i in range(len(path)): R.append(path[i] + rs[i]*np.cos(a)[:, None]*side[i] + ru[i]*np.sin(a)[:, None]*up[i])
    R.append(path[-1] + 0*a[:, None]); return m.grid(np.stack(R))
TONE = np.random.default_rng(8)
def leaf(base, tip, w, normal, c0, c1, thick=.016, edge=.6, bend=.06, fine=True, spot=None, res=None, barb=.030, tone=None):
    base, tip = np.array(base, float), np.array(tip, float); L = np.linalg.norm(tip - base); kind = 2 if res == (9, 9) or not fine else (1 if L > .33 else 0)
    c0 = lin(c0) if isinstance(c0, str) else np.array(c0); c1 = lin(c1) if isinstance(c1, str) else c0
    FE.append(np.concatenate([base, tip, np.array(normal, float), c0, c1, [w, kind, edge, bend, spot[1] if spot else 0, (tone or 1.)*TONE.uniform(.74, 1.14), 0, TAG[0]]])); return None, None
FE = []; TAG = [0]

def bill(L, H, base):
    """Contour relevé sur photo : u le long du bec (0 = commissure, 1 = bout), w en hauteur, en longueurs de bec."""
    out = []; n = 161; ang = np.linspace(0, 2*np.pi, n); C = lambda p: PchipInterpolator(*np.array(p, float).T)
    horn, pink, green, deep, seam = lin("efd6a2"), lin("e8b698"), lin("bec692"), lin("93a86f"), lin("9a7048")
    def loft(u, top, bot, half, paint, rough=.27, power=2.3, carve=None):
        mid, hh = (top + bot)/2, (top - bot)/2; c, k = np.cos(ang), np.sin(ang); e = 2/power
        X = half[:, None]*np.sign(c)*np.abs(c)**e; W = mid[:, None] + hh[:, None]*np.sign(k)*np.abs(k)**e; U = np.repeat(u[:, None], n, 1)
        X = X*(1 - .55*np.clip((-.09 - W)/.17, 0, 1)*(U > .8)*(power > 2.2)); cut = carve(U, W, X) if carve else 0*U
        X = X*(1 - .06*cut); W = mid[:, None] + (W - mid[:, None])*(1 - .03*cut); G = np.stack([X*L, -U*L, W*L], -1) + base
        G = np.concatenate([np.repeat(G[:1].mean(1, keepdims=True), n, 1), G, np.repeat(G[-1:].mean(1, keepdims=True), n, 1)])
        col = paint(U, W); fibre = sum(np.sin(W*f + 2*np.sin(U*5 + f) + f) for f in (190, 310, 470))/3; nuance = np.sin(U*9 + 1)*np.sin(W*24 + 2)
        col = col*(1 + .035*fibre + .070*nuance)[..., None]; q = np.clip(.34*cut, 0, 1)[..., None]; col = col*(1 - q) + seam*q
        out.append((m.grid(G), np.concatenate([col[:1], col, col[-1:]]).reshape(-1, 3), rough))
    def body(U): a = smooth(-.02, .48, U)[..., None]; b = smooth(.16, -.02, U)[..., None]; return (pink*(1 - a) + horn*a)*(1 - b) + lin("ecd2b2")*b
    # Mâchoire du haut : grande plaque latérale et crochet d'une seule pièce, couture courbe entre les deux.
    u = np.concatenate([np.linspace(-.30, .60, 60)[:-1], 1 - .40*np.linspace(1, 0, 110)**1.8])
    top = C([(-.3, .11), (0, .122), (.25, .112), (.5, .098), (.60, .106), (.68, .138), (.77, .166), (.85, .156), (.92, .108), (.965, .042), (.99, -.014), (1, -.055)])(u)
    bot = C([(-.3, -.02), (0, -.030), (.18, -.062), (.36, -.066), (.55, -.046), (.70, -.050), (.80, -.082), (.87, -.128), (.92, -.196), (.950, -.246), (.972, -.208), (.99, -.125), (1, -.057)])(u)
    half = C([(-.3, .124), (0, .124), (.25, .113), (.5, .112), (.62, .122), (.75, .138), (.85, .128), (.92, .098), (.97, .056), (.99, .028), (1, .002)])(u)
    line = lambda W: .615 + .235*np.clip((.125 - W)/.20, 0, 1)**1.25
    def paint(U, W):
        a = smooth(-.10, .20, U - line(W) + .025*np.sin(W*60 + 3*np.sin(U*14)))[..., None]; b = smooth(.86, 1.0, U + np.clip(-.10 - W, 0, 1)*.6)[..., None]; c = body(U)*(1 - a) + green*a; return c*(1 - .75*b) + deep*.75*b
    loft(u, top, bot, half, paint, carve=lambda U, W, X: np.exp(-((U - line(W))/.0085)**2)*(W > -.075) )
    # Tube des narines, creux, posé sur la plaque.
    u = np.concatenate([np.linspace(-.30, .55, 60), [.565, .575, .580, .578, .565, .53, .47]]); k = np.concatenate([np.ones(60), [1.0, .97, .90, .80, .74, .70, .60]])
    top = C([(-.3, .205), (0, .212), (.18, .200), (.36, .197), (.50, .208), (.6, .214)])(u); bot = 0*u + .070; mid = (top + bot)/2 + .012*(1 - k); hh = (top - bot)/2*k
    half = C([(-.3, .092), (0, .090), (.25, .076), (.45, .074), (.55, .080), (.6, .080)])(u)*k; inner = np.arange(len(u)) >= 64
    def tube(U, W): c = body(U)*1.0; c[inner] = lin("5b3328"); c[-3:] = lin("24120f"); return c
    loft(u, mid + hh, mid - hh, half, tube, power=2.1)
    P = np.array([0, -.560*L, mid[60]*L]) + base; out.append((ball(P, (.010*L, .018*L, .058*L)), horn*.80, .4))
    # Mâchoire du bas, sillon en long et petit onglet.
    u = np.concatenate([np.linspace(-.30, .70, 60)[:-1], .935 - .235*np.linspace(1, 0, 60)**1.8])
    top = C([(-.3, -.026), (0, -.036), (.18, -.068), (.36, -.072), (.55, -.053), (.70, -.057), (.82, -.080), (.90, -.100), (.935, -.128)])(u)
    bot = C([(-.3, -.178), (0, -.176), (.22, -.160), (.42, -.160), (.58, -.182), (.74, -.218), (.84, -.222), (.90, -.190), (.935, -.132)])(u)
    half = C([(-.3, .106), (0, .110), (.4, .106), (.68, .104), (.78, .108), (.87, .088), (.92, .045), (.935, .002)])(u)
    low = lambda W: .665 + .10*np.clip((-.09 - W)/.13, 0, 1)**.8
    def under(U, W): a = smooth(-.12, .16, U - low(W))[..., None]; return (body(U)*(1 - a) + green*a)*.97
    loft(u, top, bot, half, under, power=2.15, carve=lambda U, W, X: np.exp(-((U - low(W))/.0085)**2) + .9*np.exp(-((W + .115 + .02*U)/.008)**2)*(U < .64)*(U > -.02))
    u = np.linspace(-.30, .84, 40); w = C([(-.3, -.024), (0, -.034), (.18, -.065), (.36, -.069), (.55, -.050), (.70, -.054), (.84, -.084)])(u); loft(u, w + .010, w - .010, .099 + 0*u, lambda U, W: np.broadcast_to(lin("a8705a"), U.shape + (3,)).copy(), .6, 2.)
    # Axe courbe : de plus en plus incliné vers le bas.
    uu = np.linspace(-.35, 1.02, 300); phi = np.radians(np.interp(uu, [-.35, 0, .3, .6, .85, 1.02], [13, 15, 21, 28, 38, 46])); du = uu[1] - uu[0]
    cy = np.cumsum(np.cos(phi))*du; cz = -np.cumsum(np.sin(phi))*du; z0 = np.interp(0, uu, cy), np.interp(0, uu, cz)
    for o in out:
        q = (o[0]["p"] - base)/L; u, w = -q[:, 1], q[:, 2]; a = np.interp(u, uu, phi); y = np.interp(u, uu, cy) - z0[0] + w*np.sin(a)*-1; z = np.interp(u, uu, cz) - z0[1] + w*np.cos(a)
        y = np.interp(u, uu, cy) - z0[0] + w*np.sin(a); o[0]["p"] = np.stack([q[:, 0], -y, z], 1)*L + base
        o[0]["n"] = o[0]["n"]
    return out

def bird():
    v = V; h, B = v["h"], v["B"]; rng = np.random.default_rng(3); out = []
    leg = .30*B; zb = leg + .43*B
    chest, rump = np.array([0, -.28*B, zb]), np.array([0, .48*B, zb - .02*B])
    top = chest + [0, -.16*B - .06, .30*B + v["neck"] + h*.35]; yaw, pitch = np.radians(-16), np.radians(7)
    Rz = np.array([[np.cos(yaw), -np.sin(yaw), 0], [np.sin(yaw), np.cos(yaw), 0], [0, 0, 1]]); Rx = np.array([[1, 0, 0], [0, np.cos(pitch), -np.sin(pitch)], [0, np.sin(pitch), np.cos(pitch)]]); ro = np.radians(4); Ry = np.array([[np.cos(ro), 0, np.sin(ro)], [0, 1, 0], [-np.sin(ro), 0, np.cos(ro)]]); R = Rz @ Rx @ Ry
    HR = np.array([h, h*1.12, h*.97]); place = lambda p: p @ R.T + top
    FE.clear()
    def put(shape, col, rough=.6, head=False):
        if shape is None:
            if head: f = FE[-1]; f[:3] = place(f[:3]); f[3:6] = place(f[3:6]); f[6:9] = R @ f[6:9]; f[-2] = 1
            return
        if head: shape = dict(shape, p=place(shape["p"]))
        out.append((shape["p"], shape["t"], np.broadcast_to(col, shape["p"].shape).copy(), rough, float(head), TAG[0], shape.get("shape", (0, 0))))
    # Corps, cou et tête fondus ensemble.
    def cone(p, a, b, ra, rb, flat=1.):
        q = p - a; d = b - a; t = np.clip(q @ d/(d @ d), 0, 1); w = q - t[..., None]*d; w = w*np.array([1, 1, 1/flat]); return np.linalg.norm(w, axis=-1) - (ra + (rb - ra)*t)
    def blend(a, b, k): x = np.clip(.5 + .5*(a - b)/k, 0, 1); return a*(1 - x) + b*x - k*x*(1 - x)
    az, el = np.radians(34), np.radians(15); eyes = []; brows = []; r_eye = v["eye"]
    for s in (-1, 1):
        n = np.array([s*np.sin(az)*np.cos(el), -np.cos(az)*np.cos(el), np.sin(el)]); e = n/np.linalg.norm(n/HR); n = N(e/HR**2); eyes.append((e, n))
        A = m.turned(n); xi = A[0]*(-s*np.sign(A[0][0])); brows.append((e - xi*r_eye*1.10 + A[2]*r_eye*1.10 - n*.012, e + xi*r_eye*1.02 + A[2]*r_eye*.86 - n*.004))
    brow = lambda q: np.minimum(*[cone(q, a, b, .024, .006) for a, b in brows])
    def dist(p):
        d = cone(p, chest, rump, .42*B, .27*B); d = blend(d, cone(p, rump, rump + [0, .42*B, .04*B], .22*B, .10*B, .6), .16*B)
        d = blend(d, cone(p, chest + [0, -.08*B, .10*B], top - [0, -.04, h*.25], .33*B, min(h*.76, .30*B + .05)), .18*B)
        q = (p - top) @ R; k = np.linalg.norm(q/HR, axis=-1); e = k*(k - 1)/(np.linalg.norm(q/HR**2, axis=-1) + 1e-9); d = blend(d, e, .14)
        d = blend(d, cone(q, np.array([0, -HR[1]*.55, -h*.10]), np.array([0, -HR[1]*1.10, -h*.30]), .165, .070), .07); d = blend(d, brow(q), .09)
        for s in (-1, 1): d = blend(d, cone(p, np.array([s*.17*B, .10*B, zb - .12*B]), np.array([s*.19*B, .125*B, leg*.66]), .17*B, .066*B), .07*B)
        return d
    lo, hi = np.array([-.60, -1.2, .05]), np.array([.75, 1.2, top[2] + h + .1]); st = .0115
    ax = [np.arange(a, b, st) for a, b in zip(lo, hi)]; vol = np.stack([dist(np.stack(np.meshgrid(ax[0], ax[1], [z], indexing="ij"), -1))[..., 0] for z in ax[2]], -1).astype(np.float32)
    p, t, _, _ = marching_cubes(vol, 0, spacing=(st,)*3); p = p + lo; t = t[:, ::-1]
    x, y, z = p.T; mix = lambda c, code, a: c*(1 - a[:, None]) + lin(code)*a[:, None]
    high = smooth(chest[2] - .10*B, top[2] - h*.4, z)*smooth(.50*B, -.10*B, y); front = smooth(.42*B, -.42*B, y + .06*B*np.sin(9*z + 3*x) + .10*(z - zb))
    col = np.broadcast_to(lin(BROWN), p.shape).copy(); col = mix(col, MID, smooth(zb, zb - .3*B, z)); col = mix(col, "e0d3bf", front*.92); col = mix(col, CREAM, high)
    am = np.zeros(len(p)); 
    for i in rng.integers(0, len(p), 200):
        s = rng.uniform(.7, 1.3)*(.55 if high[i] > .7 else 1); r = np.sqrt((((p - p[i])/np.array([.026*s, .026*s, .040*s]))**2).sum(1)); am = np.maximum(am, .25*smooth(1.2, .6, r)*rng.uniform(.3, .8))
    q = (p - top) @ R; inhead = np.linalg.norm(q/HR, axis=1) < 1.12; face = inhead & (q[:, 1] < h*.1)
    col = mix(col, BROWN, am*(1 - .72*high)*np.where(face, .25, 1)); col = mix(col, MID, inhead*smooth(h*.45, h*1.0, q[:, 2])*.35)
    col = mix(col, "b5a48f", .60*smooth(.020, .0, np.abs(brow(q)))*inhead); col = mix(col, "e3c08e", .45*smooth(.30, .20, np.linalg.norm(q - np.array([0, -HR[1]*1.05, -h*.28]), axis=1))*inhead)
    col *= (.75 + .25*smooth(leg, leg + .4*B, z))[:, None]; out.append((p, t, col, .62, 0., 0, (0, 0)))
    # Tout le plumage : très fin sur le visage, plus grand vers le corps ; la teinte est prise un peu à côté pour fondre les zones.
    k_ = np.linalg.norm(q/HR, axis=1); ridge = smooth(.045, .015, brow(q)); head = np.maximum(smooth(1.45, 1.05, k_)*(q[:, 2] > -h*1.3), ridge); facing = head*np.maximum(smooth(h*.25, -h*.15, q[:, 1]), ridge)
    rad_ = (.021 + .010*smooth(top[2] - h, zb, z))*(1 - head) + head*(.0135*(1 - facing) + .0100*facing)
    ey = np.minimum(*[np.linalg.norm(q - e, axis=1) for e, _ in eyes]); root = np.array([0, -HR[1]*.90, -h*.20])
    bec = np.sqrt((q[:, 0]/(.118*v["L"]))**2 + ((q[:, 2] - root[2] + .02 + .28*(q[:, 1] - root[1]))/(.185*v["L"]))**2)
    ok = (z > leg*.80) & (ey > r_eye*1.02) & ~((q[:, 1] < -h*.6) & (bec < 1.0))
    order = rng.permutation(np.flatnonzero(ok))[:200000]; tree = cKDTree(p[order]); keep = []; free = np.ones(len(order), bool)
    for i, j in enumerate(order):
        if free[i]: free[tree.query_ball_point(p[j], rad_[j])] = False; keep.append(j)
    keep = np.array(keep); G_ = np.stack([dist(p[keep] + e) - dist(p[keep] - e) for e in np.eye(3)*2e-3], -1); G_ /= np.linalg.norm(G_, axis=1, keepdims=True)
    whole = cKDTree(p); near = whole.query(p[keep] + rng.normal(size=(len(keep), 3))*(.085*(1 - head[keep]) + .012*head[keep])[:, None])[1]
    for j, g_, l in zip(keep, G_, near):
        P, Q, rad, hd = p[j], q[j], rad_[j], head[j]
        away = (Q - np.array([0, -HR[1]*1.1, -h*.2])) @ R.T; away = N(away - g_*(away @ g_)); down = np.array([0, .35, -1.]) if high[j] > .3 or P[2] < leg*1.25 else np.array([0, 1., -.25])
        flow = N(away*hd + N(down)*(1 - hd)); flow = flow - g_*(flow @ g_); flow = N(flow + (.20 - .06*facing[j])*rng.normal(size=3)); lift = .12*(1 - hd) + .07*hd; flow = N(flow - g_*(flow @ g_) + g_*lift); ln = rad*(4.8 - .3*facing[j])*rng.uniform(.8, 1.2)
        spot = rng.uniform(.35, 1.)*(rng.random() < .85)*((.90 - .25*high[j])*(1 - hd)*front[j] + .55*hd*(1 - .75*facing[j]))
        big = hd < .5; f, c = leaf(P - flow*ln*.40, P + flow*ln*.60, rad*(1.15 - .1*hd), g_, col[l]*(1 if big else 1.) , None, .007*(1 - .5*hd), .22*(1 - hd) + .05, .05, bool(big), (BROWN, spot), (26, 17) if big else (9, 9), .013, rng.uniform(.93, 1.05) if big else rng.uniform(.965, 1.02)); put(f, c, .78)
    TAG[0] = 40
    for a, ln, b in ((-.55, .09, .5), (-.2, .13, .35), (.15, .14, .3), (.5, .10, .4)):
        o = np.array([a*h*.16, -h*.30, h*.90]); f, c = leaf(o, o + np.array([np.sin(a)*ln, .30*ln, np.cos(a)*ln]), .023, (0, -1, .2), CREAM, "d9c7ab", .012, .2, b, True); put(f, c, .7, True)
    TAG[0] = 0; LIDS = []
    for e, n in eyes:
        n = N(n*.55 + np.array([0, -1, .06])*.45); RR = v["eye"]*1.22; A = m.turned(n); c = e - n*RR*.66; th, ph = np.meshgrid(np.linspace(0, 1.7, 150), np.linspace(0, 2*np.pi, 361), indexing="ij")
        rad = RR*(1 + .03*np.exp(-(th/.62)**4)); xi = A[0]*(-np.sign(e[0])*np.sign(A[0][0])); gz = N(N(np.array([0, -6., .10]) - c)*.62 + n*.38); gx = N(np.cross(gz, A[2])); gx *= np.sign(gx @ A[0]); gu = N(A[2] - gz*(A[2] @ gz)); g3 = c + rad[..., None]*(np.sin(th)[..., None]*(np.cos(ph)[..., None]*gx + np.sin(ph)[..., None]*gu) + np.cos(th)[..., None]*gz)
        d = np.clip((th - .44)/(.80 - .44), 0, 1); fib = sum(np.sin(ph*f + 2.2*np.sin(d*3 + f) + f*1.7)*w for f, w in ((31, .30), (53, .30), (89, .25), (140, .15)))
        ic = lin("bfe6f5")*(1 - smooth(.0, .45, d))[..., None] + lin("4d9fd6")*smooth(.0, .45, d)[..., None]; k_o = smooth(.45, 1, d)[..., None]; ic = ic*(1 - k_o) + lin("1c4f8f")*k_o; ic = ic*(1 + .42*fib)[..., None]*(1 - .35*np.exp(-((d - .22)/.07)**2)*np.clip(.5 + fib, 0, 1))[..., None]
        pu = smooth(.425, .455, th + .006*np.sin(ph*17))[..., None]; lim = smooth(.76, .86, th)[..., None]; ec = ((lin("050608")*(1 - pu) + ic*pu)*(1 - lim) + (lin("14100f")*(1 - smooth(.90, 1.02, th))[..., None] + lin("8a7a69")*smooth(.90, 1.02, th)[..., None])*lim)*(1 - .62*smooth(-.05, .75, np.sin(ph)*np.sin(th)))[..., None]
        TAG[0] = 7 + (e[0] > 0); put(m.grid(g3), ec.reshape(-1, 3), .08, True); TAG[0] = 0
        xi = A[0]*(-np.sign(e[0])*np.sign(A[0][0]))
        for axis, beta, big, low in ((A[2]*.92 + xi*.34 + n*.20, .95, 1.065, 0), (-A[2]*.95 - xi*.05 + n*.02, .78, 1.045, 1), (-xi*.95 + n*.10 - A[2]*.10, .78, 1.040, 2)):
            z_ = N(axis); x_ = N(np.cross(z_, n)); y_ = np.cross(z_, x_); tt, pp = np.meshgrid(np.linspace(0, 1, 60), np.linspace(0, 2*np.pi, 161), indexing="ij")
            ang = np.minimum(tt/.93, 1)*beta; rr = RR*(big - .10*smooth(.93, 1., tt) + .010*np.exp(-((tt - .93)/.03)**2)); LIDS.append(np.concatenate([place(c), R @ x_])); TAG[0] = len(LIDS); lid = c + rr[..., None]*(np.sin(ang)[..., None]*(np.cos(pp)[..., None]*x_ + np.sin(pp)[..., None]*y_) + np.cos(ang)[..., None]*z_)
            fold = .5 + .5*np.cos(ang*46); lc = (lin("cdbda8")*(1 - smooth(.80, .93, tt))[..., None] + lin("241a17")*smooth(.80, .93, tt)[..., None])*(.95 + .05*fold)[..., None]; put(m.grid(lid), lc.reshape(-1, 3), .45, True)
        TAG[0] = len(LIDS) - 2
        up_ = N(A[2]*.92 + xi*.34 + n*.20); x_ = N(np.cross(up_, n)); y_ = np.cross(up_, x_)
        for _ in range(420):
            a, b_ = rng.uniform(0, 2*np.pi), 1.00*np.sqrt(rng.uniform(0, .80)); dd = np.sin(b_)*(np.cos(a)*x_ + np.sin(a)*y_) + np.cos(b_)*up_; w = c + dd*RR*1.065; fl = -xi*.9 + A[2]*.45 - n*.25; fl = N(fl - dd*(fl @ dd) + dd*.10)
            put(*leaf(w - fl*.010, w + fl*.026, .010, dd, "e6dccd", None, .01, .1, .05, False, (BROWN, .25*rng.random()), (9, 9)), .7, True)
        TAG[0] = 0; o_ = N(-xi*.95 + n*.10 - A[2]*.10); x_ = N(np.cross(o_, n)); y_ = np.cross(o_, x_)
        for _ in range(260):
            a, b_ = rng.uniform(0, 2*np.pi), .76*np.sqrt(rng.uniform(0, .86)); dd = np.sin(b_)*(np.cos(a)*x_ + np.sin(a)*y_) + np.cos(b_)*o_; w = c + dd*RR*1.040; fl = -xi*.6 - n*.8 - A[2]*.2; fl = N(fl - dd*(fl @ dd) + dd*.10)
            put(*leaf(w - fl*.010, w + fl*.028, .010, dd, "e6dccd", None, .01, .1, .05, False, (BROWN, .25*rng.random()), (9, 9)), .7, True)
    for i_, (s, c, ro) in enumerate(bill(v["L"], v["H"], np.array([0, -HR[1]*.90, -h*.20]))): TAG[0] = 20 + i_; put(s, c, ro, True)
    TAG[0] = 0
    # Casque.
    a = np.linspace(-.06, np.pi + .06, 49); put(m.tube(np.stack([(h + .022)*np.cos(a), 0*a + h*.12, (h + .05)*np.sin(a)], 1), .026), lin("f5f6fa"), .3, True)
    for s in (-1, 1):
        put(ball((s*(h + .0), h*.12, -.02), (h*.15, h*.34, h*.37)), lin("d3202f"), .5, True); put(ball((s*(h + h*.12), h*.12, -.02), (h*.09, h*.25, h*.28)), lin("f5f6fa"), .25, True); put(ball((s*(h + h*.185), h*.12, -.02), (h*.045, h*.12, h*.135)), lin("d3202f"), .3, True)
    A = np.array([-h*1.12, h*.0, -h*.20]); E = np.array([-h*.52, -h*1.22, -h*.92]); put(m.tube(m.bezier(A, A + [-.03, -h*.4, -h*.45], E + [-h*.35, h*.25, -.02], E), .014 + h*.012), lin("f5f6fa"), .3, True); put(ball(E, (h*.13, h*.12, h*.10)), lin("20242e"), .6, True)
    TAG[0] = 30
    for i in range(-3, 4): b = rump + [i*.03*B, .22*B, .03*B - abs(i)*.01]; put(*leaf(b, b + [i*.075*B, (.50 - .02*abs(i))*B, .03*B], .085*B, (i*.12, 0, 1), BROWN, DARK))
    for s in (-1, 1):
        TAG[0] = 50 + (s > 0)
        F = np.array([s*.19*B, .02*B, 0]); g = lin("b9a6a6"); put(m.tube(m.bezier(F + [0, .11*B, leg*.95], F + [0, .15*B, leg*.55], F + [0, .09*B, leg*.35], F + [0, .02*B, .05], 60), .055*B), g, .5); T_ = out[-1]; zz = T_[0][:, 2]/leg; T_[2][:] = (g*(1 - smooth(.45, .85, zz)[:, None]) + lin(MID)*smooth(.45, .85, zz)[:, None])*(1 + .10*np.sin(T_[0][:, 2]*300 + 2*np.sin(T_[0][:, 0]*90)))[:, None]
        put(ball(F + [s*.02, -.13*B, .030], (.17*B, .20*B, .020), lambda x, y, z: (x*(.60 - .50*y), y, z)), g*.80, .5)
        for toe in (-1, 0, 1): put(m.tube(m.bezier(F + [0, .02*B, .05], F + [toe*.05*B, -.10*B, .055], F + [toe*.13*B, -.22*B, .045], F + [s*.02 + toe*.20*B, (-.38 if toe == 0 else -.32)*B, .030]), .031*B), g, .5); put(ball(F + [s*.02 + toe*.20*B, (-.405 if toe == 0 else -.345)*B, .030], (.020*B, .035*B, .018*B)), lin("4a4144"), .35)
    WINGS = []
    for s in (-1, 1):
        TAG[0] = 60 + (s > 0)
        q0 = lambda x, y, z: np.array([s*x*B, y*B, zb + z*B])
        for i in range(6): put(*leaf(q0(.36 - .02*i, .12, .02 + .02*i), q0(.04 + .02*i, 1.72 - .13*i, .26 - .045*i), .105*B, (s*.75, 0, .66), DARK, "2c2521", .02))
        for i in range(8): put(*leaf(q0(.42 - .014*i, -.12 + .10*i, .08), q0(.38 - .035*i, .46 + .11*i, -.16 + .028*i), .12*B, (s*1, .1, .35), BROWN, DARK, .02))
        C, zd = q0(.33, .16, .13), N((-s*.13, 1, .02)); yd = N(np.cross(zd, np.cross((s*.88, 0, .48), zd))); xd = np.cross(yd, zd); A = np.stack([xd, yd, zd]); D = np.array([.30, .125, .64])*B
        sh = ball(C, D*.96, axes=A, rows=60, columns=97); tint = lambda w, u: smooth(-1.05, .05, w + .25*u + rng.uniform(-.28, .28))
        grad = lambda a, c0, c1: lin(c0)*(1 - a) + lin(c1)*a
        wv = ((sh["p"] - C) @ A.T/D)[:, 2]; put(sh, lin(PALE)*(1 - smooth(-1, -.1, wv)[:, None]) + lin(BROWN)*smooth(-1, -.1, wv)[:, None])
        for row in range(12):
            for k in range(-6, 7):
                w = -.985 + row*.150; u = (k + (row % 2)*.5)*.185
                if u*u + w*w > .975: continue
                n = np.array([u, np.sqrt(1 - u*u - w*w), w]); P = (n*D) @ A + C; nn = N((n/D) @ A); T = N(zd - nn*(zd @ nn) + nn*.08); a = tint(w, u); big = smooth(-1, .7, w)
                c0 = grad(a, "cdbda7", MID); f, c = leaf(P - T*.05*B, P + T*(.11 + .13*big)*B, (.050 + .026*big)*B, nn, c0, None, .010, .30 + .25*a, .05, True, (DARK, .30*a + .25*rng.random()), (32, 25), .018); put(f, c, .72)
        TAG[0] = 70 + (s > 0); W = v["W"]*.86; q = lambda a: np.array(a)*np.array([s, 1, 1]); S0 = np.array([s*.24*B, -.10*B, zb + .24*B]); E = S0 + q(N((.75, .20, .62)))*W*.24; P = E + q(N((.86, -.22, .46)))*W*.27; Q = P + q(N((.72, .10, .70)))*W*.18
        arm = m.bezier(S0, E, P, Q, 30); trail = q(N((.10, .50, -.86))); along = N(Q - S0); nr = N(np.cross(along, trail)); nr = nr*np.sign(-nr[1]) # face avant
        WINGS.append(dict(arm=arm, nr=nr, trail=trail, along=along)); k = len(arm); put(sweep(arm, np.tile(trail, (k, 1)), np.tile(nr, (k, 1)), B*np.linspace(.085, .040, k), B*np.linspace(.070, .032, k)), np.repeat(np.concatenate([[lin(PALE)], lin(PALE)*(1 - smooth(0, .5, np.linspace(0, 1, k))[:, None]) + lin(MID)*smooth(0, .5, np.linspace(0, 1, k))[:, None], [lin(MID)]]), 25, 0))
        hand = N(Q - P)
        for i in range(12):  # rémiges primaires, en éventail
            f = i/11; b = arm[int(18 + f*11)]; d = N(trail*(1 - f)**.8*1.0 + hand*(.25 + 1.1*f)); put(*leaf(b - nr*.004*i, b + d*W*(.30 + .17*f), .105*B, nr + trail*.12, BROWN, "2c2521", .013))
        for i in range(11):
            b = arm[int(1 + i*1.75)]; put(*leaf(b, b + N(trail + along*.16)*B*(.62 + .012*i), .100*B, nr + along*.12, BROWN, DARK, .013))
        fine_arm = np.stack([np.interp(np.linspace(0, k - 1, 200), np.arange(k), arm[:, a]) for a in range(3)], 1)
        for r_, (ln, wd, off, lift, cnt, dark) in enumerate(((.44, .080, .00, .030, 18, 1.), (.31, .066, -.01, .046, 22, .8), (.21, .052, -.035, .058, 27, .55), (.155, .044, -.07, .060, 31, .35), (.12, .038, -.105, .045, 35, .2))):
            for i in range(cnt):
                f = (i + .5*(r_ % 2))/cnt; b = fine_arm[int(f*199)]*1. + nr*lift*B*(1 - .45*f) + trail*off*B*(1 - .5*f); a = np.clip(smooth(-.10, .42, f + rng.uniform(-.10, .10)), 0, 1); c0 = lin("d9cbb6")*(1 - a) + (lin(MID)*(1 - .6*dark) + lin(BROWN)*.6*dark)*a
                w_, c = leaf(b, b + N(trail + along*(.18 + .40*f) + nr*.05)*B*ln*(1 - .25*f), wd*B*(1 - .2*f), nr + along*.12, c0, None, .010, .30 + .2*a, .05, True, (DARK, .45*a*dark), (30, 21), .018); put(w_, c, .72)
    OUT.mkdir(exist_ok=True)
    with open(OUT / "shapes.pkl", "wb") as file:
        pickle.dump(dict(wings=WINGS, pieces=out, feathers=np.array(FE), lids=np.array(LIDS), R=R, top=top, chest=chest, rump=rump, jaw=place(np.array([0, -HR[1]*.90, -h*.20]))), file)
    print("FORMES", sum(len(o[1]) for o in out), "triangles,", len(FE), "plumes")


if __name__ == "__main__":
    bird()

"""Formes de base : surfaces en grille, boules, tubes et courbes."""
import numpy as np


def linear(code):
    c = np.array([int(code[i:i + 2], 16) / 255 for i in (0, 2, 4)])
    return np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def sphere_directions(rows, columns):
    phi, theta = np.meshgrid(np.linspace(0, np.pi, rows), np.linspace(0, 2 * np.pi, columns), indexing="ij")
    # Couture dans le dos.
    return np.stack([np.sin(phi) * np.sin(theta), np.sin(phi) * np.cos(theta), np.cos(phi)], -1)


def grid(points):
    """Surface à partir d'une grille refermée sur elle-même en colonnes."""
    rows, columns = points.shape[:2]
    index = np.arange(rows * columns).reshape(rows, columns)
    a, b, c, d = (s.ravel() for s in (index[:-1, :-1], index[1:, :-1], index[1:, 1:], index[:-1, 1:]))
    triangles = np.concatenate([np.stack([a, b, c], 1), np.stack([a, c, d], 1)])
    p = points.reshape(-1, 3)
    face = np.cross(p[triangles[:, 1]] - p[triangles[:, 0]], p[triangles[:, 2]] - p[triangles[:, 0]])
    normal = sum(np.stack([np.bincount(triangles[:, i], face[:, k], len(p)) for k in range(3)], 1) for i in range(3))
    n = normal.reshape(points.shape)
    n[:, 0] = n[:, -1] = n[:, 0] + n[:, -1]
    for row in (0, -1):
        if np.ptp(points[row], axis=0).max() < 1e-6:
            n[row] = n[row].sum(0)
    n /= np.linalg.norm(n, axis=-1, keepdims=True) + 1e-12
    if ((p - p.mean(0)) * n.reshape(-1, 3)).sum() < 0:
        triangles, n = triangles[:, ::-1], -n
    return dict(p=p, n=n.reshape(-1, 3), t=triangles, shape=(rows, columns))


def ball(center, size, shape=None, axes=None, rows=20, columns=33):
    p = sphere_directions(rows, columns)
    if shape:
        p = np.stack(shape(p[..., 0], p[..., 1], p[..., 2]), -1)
    p = p * np.array(size)
    if axes is not None:
        p = p @ np.array(axes)
    return grid(p + np.array(center))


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


def turned(axis_y):
    """Axes d'une pièce posée sur le corps, tournée vers l'extérieur."""
    y = -np.array(axis_y)
    x = np.cross(y, [0, 0, 1.])
    x /= np.linalg.norm(x)
    return np.stack([x, y, np.cross(x, y)])

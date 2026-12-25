"""Dessine la carte XIAO ESP32S3 en 3D : blender -b --factory-startup -P make_card.py -- sortie.png largeur échantillons"""
import bpy, sys, math
from mathutils import Vector

OUT, WIDTH, SAMPLES = sys.argv[-3], int(sys.argv[-2]), int(sys.argv[-1])
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene


def lin(c):
    return [((int(c[i:i + 2], 16) / 255) ** 2.2) for i in (0, 2, 4)] + [1]


def material(name, color, rough=.5, metal=0., glow=0.):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    b = next(n for n in m.node_tree.nodes if n.type == 'BSDF_PRINCIPLED')
    b.inputs['Base Color'].default_value = lin(color)
    b.inputs['Roughness'].default_value = rough
    b.inputs['Metallic'].default_value = metal
    if glow:
        b.inputs['Emission Color'].default_value = lin(color)
        b.inputs['Emission Strength'].default_value = glow
    return m


BLACK = material('circuit', '23272b', .45)
GOLD = material('or', 'f2bd3c', .3, .9)
STEEL = material('acier', 'd9dde2', .28, .85)
SHELL = material('prise', 'c2c8cf', .22, .9)
DARK = material('noir', '0c0d0f', .6)
WHITE = material('blanc', 'f4f5f7', .5)
LIGHT = material('voyant', 'ffa21a', .4, 0, 5)
RED = material('charge', 'd22b2b', .4)
CABLE = material('câble', '2f3338', .55)


def box(x, y, z, w, h, d, mat, bevel=.15, segments=4):
    """x, y : centre vu de dessus, y vers le bas ; z : dessous de la pièce."""
    bpy.ops.mesh.primitive_cube_add(size=1, location=(x, -y, z + d / 2))
    o = bpy.context.object
    o.scale = (w, h, d)
    bpy.ops.object.transform_apply(scale=True)
    o.data.materials.append(mat)
    if bevel:
        m = o.modifiers.new('b', 'BEVEL')
        m.width, m.segments = bevel, segments
    return o


def cylinder(x, y, z, r, d, mat, rot=(0, 0, 0)):
    bpy.ops.mesh.primitive_cylinder_add(radius=r, depth=d, location=(x, -y, z + d / 2), rotation=rot, vertices=64)
    bpy.context.object.data.materials.append(mat)
    bpy.ops.object.shade_smooth()
    return bpy.context.object


def rounded(x, y, z, w, h, d, r, mat):
    curve = bpy.data.curves.new('plaque', 'CURVE')
    curve.dimensions, curve.fill_mode, curve.extrude, curve.bevel_depth = '2D', 'BOTH', d / 2, .05
    s = curve.splines.new('POLY')
    pts = []
    for cx, cy, a in ((1, 1, 0), (-1, 1, 90), (-1, -1, 180), (1, -1, 270)):
        for i in range(13):
            t = math.radians(a + i * 7.5)
            pts.append((cx * (w / 2 - r) + r * math.cos(t), cy * (h / 2 - r) + r * math.sin(t), 0, 1))
    s.points.add(len(pts) - 1)
    for p, c in zip(s.points, pts):
        p.co = c
    s.use_cyclic_u = True
    o = bpy.data.objects.new('plaque', curve)
    o.location = (x, -y, z + d / 2)
    curve.materials.append(mat)
    scene.collection.objects.link(o)
    return o


rounded(9, 10.65, 0, 18, 21.3, 1.0, 2.2, BLACK)
for pin in range(7):
    y = 2.8 + pin * 2.62
    for side in (0, 1):
        rounded(1.15 if not side else 16.85, y, .98, 2.2, 1.6, .1, .75, GOLD)
        cylinder(1.45 if not side else 16.55, y, 1.0, .45, .12, DARK)
box(9, 12.05, 1.0, 12.7, 11.1, 1.7, STEEL, .25)
rounded(9, 1.5, 1.0, 8.2, 7.2, 3.2, 1.55, SHELL)
for x, led in ((3.9, RED), (14.1, LIGHT)):
    box(x, 1.8, 1.0, 1.5, 1.9, .7, WHITE)
    cylinder(x, 1.8, 1.7, .38, .25, DARK)
    box(x, 3.85, 1.0, 1.1, .6, .4, led, .05)
box(4.5, 19.6, 1.0, 2.0, 2.0, .5, WHITE)
cylinder(4.5, 19.6, 1.4, .85, .7, GOLD)
cylinder(4.5, 19.6, 1.5, .35, .75, DARK)
for i in range(16):
    for y in (18.6, 20.6):
        box(7.8 + i * .42, y, 1.0, .24, .6, .12, GOLD, 0)

ground = material('sol', 'ffffff', .8)
bpy.ops.mesh.primitive_plane_add(size=400, location=(9, -10, 0))
bpy.context.object.data.materials.append(ground)
bpy.context.object.is_shadow_catcher = True

scene.world = bpy.data.worlds.new('w')
scene.world.use_nodes = True
bg = next(n for n in scene.world.node_tree.nodes if n.type == 'BACKGROUND')
bg.inputs[0].default_value, bg.inputs[1].default_value = (1, 1, 1, 1), .7
for loc, energy, size in (((-18, 14, 40), 16000, 22), ((40, -30, 30), 6000, 26)):
    lamp = bpy.data.lights.new('l', 'AREA')
    lamp.energy, lamp.size = energy, size
    o = bpy.data.objects.new('l', lamp)
    o.location = loc
    o.rotation_euler = (Vector((9, -10, 0)) - o.location).to_track_quat('-Z', 'Y').to_euler()
    scene.collection.objects.link(o)
cam = bpy.data.cameras.new('c')
cam.type, cam.ortho_scale = 'ORTHO', 27
co = bpy.data.objects.new('c', cam)
co.location = (9, -48, 62)
co.rotation_euler = (Vector((9, -9.6, 0)) - co.location).to_track_quat('-Z', 'Y').to_euler()
scene.collection.objects.link(co)
scene.camera = co
r = scene.render
r.engine, r.film_transparent = 'CYCLES', True
scene.cycles.samples, scene.cycles.use_denoising = SAMPLES, True
scene.view_settings.view_transform = 'Standard'
r.resolution_x = r.resolution_y = WIDTH
r.filepath = OUT
bpy.ops.render.render(write_still=True)

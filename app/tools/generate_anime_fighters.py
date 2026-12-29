#!/usr/bin/env python3
"""
Generates high-detail, anatomically sculpted, vertex-skinned (23-bone), 15-clip
anime-inspired 3D fighting game characters in glTF 2.0 binary (.glb) format with
full PBR texture maps (Albedo + Tangent-Space Normal Map + ORM Occlusion/Roughness/Metallic)
plus showcase pedestal and 3D world-space combat VFX props.

Characters:
  1. Kairo  (models/kairo_flame_warrior.glb)  - Crimson/obsidian street-brawler hoodie + rope sash
  2. Ryujin (models/ryujin_storm_warrior.glb) - Navy/silver tactical longcoat + spiked pauldron
  3. Soren  (models/soren_vanguard.glb)       - Teal/gold sovereign longcoat + fur shoulder cape

Props:
  - props/studio_pedestal.glb
  - props/vfx_slash.glb, props/vfx_ring.glb, props/vfx_shield.glb, props/vfx_aura.glb

Pure Python 3 standard library.
"""

import json
import math
import os
import struct
import zlib

# ==============================================================================
# PNG Encoder & Vectorized PBR Texture Baker (Albedo + Normal + ORM)
# ==============================================================================

def _png_chunk(t: bytes, data: bytes) -> bytes:
    c = t + data
    return struct.pack(">I", len(data)) + c + struct.pack(">I", zlib.crc32(c) & 0xFFFFFFFF)

def encode_png_rgba(w: int, h: int, px: bytearray) -> bytes:
    raw = bytearray()
    st = w * 4
    for y in range(h):
        raw.append(0)
        raw.extend(px[y * st:(y + 1) * st])
    ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    return (
        b"\x89PNG\r\n\x1a\n"
        + _png_chunk(b"IHDR", ihdr)
        + _png_chunk(b"IDAT", zlib.compress(bytes(raw), 6))
        + _png_chunk(b"IEND", b"")
    )

def clamp(v, lo=0.0, hi=1.0):
    return lo if v < lo else (hi if v > hi else v)

def lerp(a, b, t):
    return a + (b - a) * t

def smooth(t):
    t = clamp(t)
    return t * t * (3.0 - 2.0 * t)

def hash2(ix, iy, seed=0):
    n = (ix * 374761393 + iy * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0

def vnoise(x, y, per=16, seed=0):
    ix, iy = int(math.floor(x)), int(math.floor(y))
    u, v = smooth(x - ix), smooth(y - iy)
    x0, x1 = ix % per, (ix + 1) % per
    y0, y1 = iy % per, (iy + 1) % per
    return lerp(
        lerp(hash2(x0, y0, seed), hash2(x1, y0, seed), u),
        lerp(hash2(x0, y1, seed), hash2(x1, y1, seed), u),
        v,
    )

def fbm(u, v, freq=6, octs=3, seed=0):
    tot, amp, norm, f = 0.0, 0.5, 0.0, freq
    for o in range(octs):
        tot += amp * vnoise(u * f, v * f, f, seed + o * 19)
        norm += amp
        amp *= 0.5
        f *= 2
    return tot / norm if norm else 0.5

def bake_pbr_map_set(w: int, h: int, fn, normal_strength: float = 2.6, bake_maps: bool = True):
    """
    Single-pass PBR texture baker.
    fn(u, v) returns (r, g, b, height, rough, metal, ao).
    Produces:
      - albedo PNG (RGBA sRGB)
      - normal PNG (tangent-space XYZ encoded to RGB) if bake_maps
      - orm PNG    (R=Occlusion, G=Roughness, B=Metallic, A=255) if bake_maps
    """
    alb = bytearray(w * h * 4)
    if not bake_maps:
        idx = 0
        for y in range(h):
            v = (y + 0.5) / h
            for x in range(w):
                u = (x + 0.5) / w
                r, g, b, *_ = fn(u, v)
                alb[idx] = int(clamp(r) * 255)
                alb[idx + 1] = int(clamp(g) * 255)
                alb[idx + 2] = int(clamp(b) * 255)
                alb[idx + 3] = 255
                idx += 4
        return encode_png_rgba(w, h, alb), None, None

    hbuf = [0.0] * (w * h)
    orm = bytearray(w * h * 4)
    idx = 0
    p = 0
    for y in range(h):
        v = (y + 0.5) / h
        for x in range(w):
            u = (x + 0.5) / w
            r, g, b, ht, rough, metal, ao = fn(u, v)
            alb[idx] = int(clamp(r) * 255)
            alb[idx + 1] = int(clamp(g) * 255)
            alb[idx + 2] = int(clamp(b) * 255)
            alb[idx + 3] = 255

            hbuf[p] = ht
            orm[idx] = int(clamp(ao) * 255)
            orm[idx + 1] = int(clamp(rough) * 255)
            orm[idx + 2] = int(clamp(metal) * 255)
            orm[idx + 3] = 255
            idx += 4
            p += 1

    # Central-difference heightfield -> tangent-space normal map
    nrm = bytearray(w * h * 4)
    idx = 0
    for y in range(h):
        ym = (y - 1) % h
        yp = (y + 1) % h
        row_m = ym * w
        row_0 = y * w
        row_p = yp * w
        for x in range(w):
            xm = (x - 1) % w
            xp = (x + 1) % w
            dhdx = (hbuf[row_0 + xp] - hbuf[row_0 + xm]) * normal_strength
            dhdy = (hbuf[row_p + x] - hbuf[row_m + x]) * normal_strength
            nx, ny, nz = -dhdx, -dhdy, 1.0
            ln = math.sqrt(nx * nx + ny * ny + nz * nz)
            nx /= ln; ny /= ln; nz /= ln
            nrm[idx] = int(clamp(nx * 0.5 + 0.5) * 255)
            nrm[idx + 1] = int(clamp(ny * 0.5 + 0.5) * 255)
            nrm[idx + 2] = int(clamp(nz * 0.5 + 0.5) * 255)
            nrm[idx + 3] = 255
            idx += 4

    return encode_png_rgba(w, h, alb), encode_png_rgba(w, h, nrm), encode_png_rgba(w, h, orm)

# ==============================================================================
# Quaternions & Skeleton Mathematics (23-Bone Standard Rig)
# ==============================================================================

def euler_to_quat(rx=0.0, ry=0.0, rz=0.0):
    cx, sx = math.cos(rx * 0.5), math.sin(rx * 0.5)
    cy, sy = math.cos(ry * 0.5), math.sin(ry * 0.5)
    cz, sz = math.cos(rz * 0.5), math.sin(rz * 0.5)
    x = sx * cy * cz + cx * sy * sz
    y = cx * sy * cz - sx * cy * sz
    z = cx * cy * sz + sx * sy * cz
    w = cx * cy * cz - sx * sy * sz
    ln = math.sqrt(x * x + y * y + z * z + w * w)
    return [x / ln, y / ln, z / ln, w / ln]

def mat4_translate(x, y, z):
    return [
        1.0, 0.0, 0.0, 0.0,
        0.0, 1.0, 0.0, 0.0,
        0.0, 0.0, 1.0, 0.0,
        x, y, z, 1.0,
    ]

BONES = [
    ("root",       -1, (0.0, 0.00, 0.0)),      # 0
    ("pelvis",      0, (0.0, 0.96, 0.0)),      # 1
    ("spine",       1, (0.0, 0.14, 0.0)),      # 2  (world y=1.10)
    ("chest",       2, (0.0, 0.18, 0.0)),      # 3  (world y=1.28)
    ("neck",        3, (0.0, 0.19, 0.0)),      # 4  (world y=1.47)
    ("head",        4, (0.0, 0.08, 0.0)),      # 5  (world y=1.55)
    ("hair_back",   5, (0.0, 0.08, -0.06)),    # 6  (world 0,1.63,-0.06)
    ("shoulder_L",  3, (-0.11, 0.14, 0.0)),    # 7
    ("upper_arm_L", 7, (-0.09, -0.01, 0.0)),   # 8  (world x=-0.20, y=1.41)
    ("forearm_L",   8, (0.0, -0.26, 0.0)),     # 9  (world y=1.15)
    ("hand_L",      9, (0.0, -0.24, 0.0)),     # 10 (world y=0.91)
    ("shoulder_R",  3, (0.11, 0.14, 0.0)),     # 11
    ("upper_arm_R",11, (0.09, -0.01, 0.0)),    # 12 (world x=+0.20, y=1.41)
    ("forearm_R",  12, (0.0, -0.26, 0.0)),     # 13
    ("hand_R",     13, (0.0, -0.24, 0.0)),     # 14
    ("thigh_L",     1, (-0.105, -0.02, 0.0)),  # 15 (world x=-0.105, y=0.94)
    ("shin_L",     15, (0.0, -0.42, 0.0)),     # 16 (world y=0.52)
    ("foot_L",     16, (0.0, -0.43, 0.0)),     # 17 (world y=0.09, sole at 0.00)
    ("thigh_R",     1, (0.105, -0.02, 0.0)),   # 18
    ("shin_R",     18, (0.0, -0.42, 0.0)),     # 19
    ("foot_R",     19, (0.0, -0.43, 0.0)),     # 20
    ("coat_L",      1, (-0.14, -0.04, -0.03)), # 21
    ("coat_R",      1, (0.14, -0.04, -0.03)),  # 22
]

def compute_world_positions():
    wpos = []
    for _, parent, (lx, ly, lz) in BONES:
        if parent < 0:
            wpos.append((lx, ly, lz))
        else:
            px, py, pz = wpos[parent]
            wpos.append((px + lx, py + ly, pz + lz))
    return wpos

BONE_WORLD = compute_world_positions()
BONE_INDEX = {name: i for i, (name, _, _) in enumerate(BONES)}

# ==============================================================================
# High-Poly Sculpted Mesh Builder (Smooth Normals + Computed Vertex Tangents)
# ==============================================================================

class SkinnedBucket:
    def __init__(self, name: str):
        self.name = name
        self.pos = []
        self.nrm = []
        self.uv = []
        self.joints = []
        self.weights = []
        self.idx = []

    def add_vertex(self, p, n, uv, j4=(0, 0, 0, 0), w4=(1.0, 0.0, 0.0, 0.0)):
        idx = len(self.pos) // 3
        self.pos.extend(p)
        ln = math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
        if ln > 1e-8:
            self.nrm.extend((n[0] / ln, n[1] / ln, n[2] / ln))
        else:
            self.nrm.extend((0.0, 1.0, 0.0))
        self.uv.extend(uv)
        ws = sum(w4)
        if ws > 1e-6:
            w4 = tuple(w / ws for w in w4)
        else:
            w4 = (1.0, 0.0, 0.0, 0.0)
        self.joints.extend(j4)
        self.weights.extend(w4)
        return idx

    def add_tri_idx(self, a, b, c):
        self.idx.extend((a, b, c))

    def add_quad_idx(self, a, b, c, d):
        self.idx.extend((a, b, c, a, c, d))

    def compute_tangents(self):
        """Computes per-vertex VEC4 glTF tangents cleanly for crisp normal-map shading."""
        n_v = len(self.pos) // 3
        tan1 = [0.0] * (n_v * 3)
        tan2 = [0.0] * (n_v * 3)
        pos = self.pos
        uv = self.uv
        nrm = self.nrm
        idx = self.idx

        for t in range(0, len(idx), 3):
            i0, i1, i2 = idx[t], idx[t + 1], idx[t + 2]
            x0, y0, z0 = pos[i0 * 3], pos[i0 * 3 + 1], pos[i0 * 3 + 2]
            x1, y1, z1 = pos[i1 * 3], pos[i1 * 3 + 1], pos[i1 * 3 + 2]
            x2, y2, z2 = pos[i2 * 3], pos[i2 * 3 + 1], pos[i2 * 3 + 2]

            u0, v0 = uv[i0 * 2], uv[i0 * 2 + 1]
            u1, v1 = uv[i1 * 2], uv[i1 * 2 + 1]
            u2, v2 = uv[i2 * 2], uv[i2 * 2 + 1]

            dx1, dy1, dz1 = x1 - x0, y1 - y0, z1 - z0
            dx2, dy2, dz2 = x2 - x0, y2 - y0, z2 - z0
            du1, dv1 = u1 - u0, v1 - v0
            du2, dv2 = u2 - u0, v2 - v0

            denom = du1 * dv2 - du2 * dv1
            r = (1.0 / denom) if abs(denom) > 1e-8 else 0.0

            sx = (dv2 * dx1 - dv1 * dx2) * r
            sy = (dv2 * dy1 - dv1 * dy2) * r
            sz = (dv2 * dz1 - dv1 * dz2) * r

            tx = (du1 * dx2 - du2 * dx1) * r
            ty = (du1 * dy2 - du2 * dy1) * r
            tz = (du1 * dz2 - du2 * dz1) * r

            for ii in (i0, i1, i2):
                k = ii * 3
                tan1[k] += sx; tan1[k + 1] += sy; tan1[k + 2] += sz
                tan2[k] += tx; tan2[k + 1] += ty; tan2[k + 2] += tz

        tangents = [0.0] * (n_v * 4)
        for v in range(n_v):
            k = v * 3
            nx, ny, nz = nrm[k], nrm[k + 1], nrm[k + 2]
            t1x, t1y, t1z = tan1[k], tan1[k + 1], tan1[k + 2]
            # Gram-Schmidt orthogonalize
            dot = nx * t1x + ny * t1y + nz * t1z
            ox, oy, oz = t1x - nx * dot, t1y - ny * dot, t1z - nz * dot
            olen = math.sqrt(ox * ox + oy * oy + oz * oz)
            if olen < 1e-6:
                # Fallback orthonormal vector
                if abs(ny) < 0.9:
                    ox, oy, oz = -nz, 0.0, nx
                else:
                    ox, oy, oz = 1.0, 0.0, 0.0
                olen = math.sqrt(ox * ox + oy * oy + oz * oz)
            ox /= olen; oy /= olen; oz /= olen
            # Handedness
            cx = ny * t1z - nz * t1y
            cy = nz * t1x - nx * t1z
            cz = nx * t1y - ny * t1x
            hand = -1.0 if (cx * tan2[k] + cy * tan2[k + 1] + cz * tan2[k + 2]) < 0.0 else 1.0
            tk = v * 4
            tangents[tk] = ox
            tangents[tk + 1] = oy
            tangents[tk + 2] = oz
            tangents[tk + 3] = hand
        return tangents

    def add_lofted_tube(self, rings, segs=24, cap_top=False, cap_bot=False):
        """
        Smooth multi-ring anatomical loft with computed axial slope normals & optional sculpted muscle lobes.
        """
        v_rings = []
        n_rings = len(rings)
        for ri, rg in enumerate(rings):
            cx, cy, cz = rg["pos"]
            rx, rz = rg["rx"], rg["rz"]
            squash_back = rg.get("back_scale", 1.0)
            squash_front = rg.get("front_scale", 1.0)
            lobe2 = rg.get("lobe2", 0.0)       # pectoral/glute dual curve
            groove_z = rg.get("groove_z", 0.0) # center sternum / spine furrow
            slope_y = 0.0
            if 0 < ri < n_rings - 1:
                dr = (rings[ri + 1]["rx"] - rings[ri - 1]["rx"]) * 0.5
                dy = (rings[ri + 1]["pos"][1] - rings[ri - 1]["pos"][1]) * 0.5
                if abs(dy) > 1e-5:
                    slope_y = -dr / dy * 0.45
            ring_verts = []
            for j in range(segs + 1):
                ang = (j / segs) * 2.0 * math.pi
                ca, sa = math.cos(ang), math.sin(ang)
                rad_z = rz * (squash_front if sa >= 0 else squash_back)
                # Subtle organic muscular modulation
                if lobe2 != 0.0 and sa > 0.1:
                    rad_z += lobe2 * (math.sin(ang * 2.0) ** 2) * sa
                if groove_z != 0.0 and abs(ca) < 0.25:
                    rad_z -= groove_z * (1.0 - abs(ca) / 0.25)
                px = cx + ca * rx
                py = cy + rg.get("y_wave", 0.0) * math.cos(ang * 2.0)
                pz = cz + sa * rad_z
                nx = ca / max(rx, 0.01)
                nz = sa / max(rad_z, 0.01)
                ny = slope_y
                ring_verts.append(
                    self.add_vertex((px, py, pz), (nx, ny, nz), (j / segs, rg["v"]), rg["j4"], rg["w4"])
                )
            v_rings.append(ring_verts)

        for ri in range(n_rings - 1):
            r0 = v_rings[ri]
            r1 = v_rings[ri + 1]
            dy = rings[ri + 1]["pos"][1] - rings[ri]["pos"][1]
            for j in range(segs):
                if dy >= 0:
                    self.add_quad_idx(r0[j], r1[j], r1[j + 1], r0[j + 1])
                else:
                    self.add_quad_idx(r0[j], r0[j + 1], r1[j + 1], r1[j])

        if cap_top and n_rings > 0:
            top = rings[-1]
            c_idx = self.add_vertex(top["pos"], (0, 1, 0), (0.5, top["v"]), top["j4"], top["w4"])
            r_top = v_rings[-1]
            for j in range(segs):
                self.add_tri_idx(c_idx, r_top[j + 1], r_top[j])

        if cap_bot and n_rings > 0:
            bot = rings[0]
            c_idx = self.add_vertex(bot["pos"], (0, -1, 0), (0.5, bot["v"]), bot["j4"], bot["w4"])
            r_bot = v_rings[0]
            for j in range(segs):
                self.add_tri_idx(c_idx, r_bot[j], r_bot[j + 1])

    def add_rounded_shell(
        self,
        cx, cy, cz,
        sx, sy, sz,
        j4,
        w4=(1.0, 0.0, 0.0, 0.0),
        yaw=0.0,
        pitch=0.0,
        roll=0.0,
        taper_top=1.0,
        p_exp=0.55,
        nu=14,
        nv=8,
        uv_box=(0.0, 0.0, 1.0, 1.0),
        curve_z=0.0,
    ):
        """
        Smooth superellipsoid beveled shell replacing hard-edged boxy primitives!
        Supports 3-axis orientation, top taper, longitudinal wrap curvature, and smooth analytical normals.
        """
        hx, hy, hz = sx * 0.5, sy * 0.5, sz * 0.5
        cp, sp = math.cos(pitch), math.sin(pitch)
        cy_y, sy_y = math.cos(yaw), math.sin(yaw)
        cr, sr = math.cos(roll), math.sin(roll)
        u0, v0, u1, v1 = uv_box

        def tr_vec(lx, ly, lz, is_nrm=False):
            # Roll (Z) -> Pitch (X) -> Yaw (Y)
            x0 = lx * cr - ly * sr
            y0 = lx * sr + ly * cr
            y1 = y0 * cp - lz * sp
            z1 = y0 * sp + lz * cp
            x2 = x0 * cy_y - z1 * sy_y
            z2 = x0 * sy_y + z1 * cy_y
            if is_nrm:
                return (x2, y1, z2)
            return (cx + x2, cy + y1, cz + z2)

        def sgn_pow(val, e):
            return (1.0 if val >= 0 else -1.0) * (abs(val) ** e)

        grid = []
        for iv in range(nv + 1):
            tv = iv / nv
            phi = (tv - 0.5) * math.pi  # -pi/2 .. +pi/2
            cphi, sphi = math.cos(phi), math.sin(phi)
            row = []
            # Smooth taper from bottom (tv=0) to top (tv=1)
            tap = lerp(1.0, taper_top, tv)
            for iu in range(nu + 1):
                tu = iu / nu
                theta = (tu - 0.5) * 2.0 * math.pi
                cth, sth = math.cos(theta), math.sin(theta)
                lx = hx * tap * sgn_pow(cphi, p_exp) * sgn_pow(cth, p_exp)
                ly = hy * sgn_pow(sphi, p_exp)
                lz = hz * tap * sgn_pow(cphi, p_exp) * sgn_pow(sth, p_exp)
                if curve_z != 0.0:
                    lz += curve_z * (1.0 - (lx / max(hx, 0.01)) ** 2)
                nx = sgn_pow(cphi, 2.0 - p_exp) * sgn_pow(cth, 2.0 - p_exp) / max(hx * tap, 0.01)
                ny = sgn_pow(sphi, 2.0 - p_exp) / max(hy, 0.01)
                nz = sgn_pow(cphi, 2.0 - p_exp) * sgn_pow(sth, 2.0 - p_exp) / max(hz * tap, 0.01)
                p_w = tr_vec(lx, ly, lz, is_nrm=False)
                n_w = tr_vec(nx, ny, nz, is_nrm=True)
                u_tex = lerp(u0, u1, tu)
                v_tex = lerp(v1, v0, tv)
                row.append(self.add_vertex(p_w, n_w, (u_tex, v_tex), j4, w4))
            grid.append(row)

        for iv in range(nv):
            for iu in range(nu):
                self.add_quad_idx(grid[iv][iu], grid[iv][iu + 1], grid[iv + 1][iu + 1], grid[iv + 1][iu])

    def add_garment_wrap(
        self,
        ring_specs,
        ang_start: float,
        ang_end: float,
        segs: int = 12,
        thickness: float = 0.018,
        uv_box=(0.0, 0.0, 1.0, 1.0),
    ):
        """
        Builds a curved double-sided tailored garment shell (coat flaps, open hoodie panels,
        skirt armor, fur mantle) with real thickness and softly rolled hem edges.
        ring_specs: list of dicts {pos:(x,y,z), rx, rz, ripple, v, j4, w4}
        """
        u0, v0, u1, v1 = uv_box
        outer_grid = []
        inner_grid = []
        for rg in ring_specs:
            cx, cy, cz = rg["pos"]
            rx, rz = rg["rx"], rg["rz"]
            rip = rg.get("ripple", 0.0)
            v_uv = lerp(v0, v1, rg["v"])
            o_row = []
            i_row = []
            for j in range(segs + 1):
                tu = j / segs
                ang = lerp(ang_start, ang_end, tu)
                ca, sa = math.cos(ang), math.sin(ang)
                fold = rip * math.sin(tu * math.pi * 3.0)
                ox = cx + ca * (rx + fold)
                oz = cz + sa * (rz + fold)
                ix = cx + ca * max(0.01, rx + fold - thickness)
                iz = cz + sa * max(0.01, rz + fold - thickness)
                u_uv = lerp(u0, u1, tu)
                o_row.append(self.add_vertex((ox, cy, oz), (ca, 0.08, sa), (u_uv, v_uv), rg["j4"], rg["w4"]))
                i_row.append(self.add_vertex((ix, cy, iz), (-ca, -0.05, -sa), (u_uv, v_uv), rg["j4"], rg["w4"]))
            outer_grid.append(o_row)
            inner_grid.append(i_row)

        nr = len(ring_specs)
        for ri in range(nr - 1):
            dy = ring_specs[ri + 1]["pos"][1] - ring_specs[ri]["pos"][1]
            for j in range(segs):
                if dy >= 0:
                    self.add_quad_idx(outer_grid[ri][j], outer_grid[ri + 1][j], outer_grid[ri + 1][j + 1], outer_grid[ri][j + 1])
                    self.add_quad_idx(inner_grid[ri][j], inner_grid[ri][j + 1], inner_grid[ri + 1][j + 1], inner_grid[ri + 1][j])
                else:
                    self.add_quad_idx(outer_grid[ri][j], outer_grid[ri][j + 1], outer_grid[ri + 1][j + 1], outer_grid[ri + 1][j])
                    self.add_quad_idx(inner_grid[ri][j], inner_grid[ri + 1][j], inner_grid[ri + 1][j + 1], inner_grid[ri][j + 1])

        # Stitch outer & inner borders seamlessly so coat edges have solid 3D thickness
        for j in range(segs):
            self.add_quad_idx(outer_grid[0][j], outer_grid[0][j + 1], inner_grid[0][j + 1], inner_grid[0][j])
            self.add_quad_idx(outer_grid[-1][j], inner_grid[-1][j], inner_grid[-1][j + 1], outer_grid[-1][j + 1])
        for ri in range(nr - 1):
            self.add_quad_idx(outer_grid[ri][0], inner_grid[ri][0], inner_grid[ri + 1][0], outer_grid[ri + 1][0])
            self.add_quad_idx(outer_grid[ri][-1], outer_grid[ri + 1][-1], inner_grid[ri + 1][-1], inner_grid[ri][-1])

    def add_hair_lock(
        self,
        root_pos,
        p1_pos,
        p2_pos,
        tip_pos,
        width_root,
        thickness,
        j_main,
        j_sub=(0, 0, 0, 0),
        w_main=1.0,
    ):
        """
        Smooth 5-ring x 6-sided Bezier curved hair strand with silky faceted ridge & seamless tip.
        """
        def bezier(t):
            mt = 1.0 - t
            return (
                mt**3 * root_pos[0] + 3 * mt**2 * t * p1_pos[0] + 3 * mt * t**2 * p2_pos[0] + t**3 * tip_pos[0],
                mt**3 * root_pos[1] + 3 * mt**2 * t * p1_pos[1] + 3 * mt * t**2 * p2_pos[1] + t**3 * tip_pos[1],
                mt**3 * root_pos[2] + 3 * mt**2 * t * p1_pos[2] + 3 * mt * t**2 * p2_pos[2] + t**3 * tip_pos[2],
            )

        pts_c = [bezier(t) for t in (0.0, 0.25, 0.55, 0.82)]
        dx = tip_pos[0] - root_pos[0]
        dz = tip_pos[2] - root_pos[2]
        hl = math.sqrt(dx * dx + dz * dz)
        if hl > 1e-4:
            rx, rz = -dz / hl, dx / hl
        else:
            rx, rz = 1.0, 0.0
        fx, fz = -rz, rx

        segs = 6
        rings = []
        w_scales = [1.0, 0.92, 0.66, 0.34]
        v_uvs = [0.05, 0.30, 0.60, 0.84]
        w_bones = [w_main, max(0.35, w_main - 0.12), max(0.25, w_main - 0.22), max(0.20, w_main - 0.28)]
        for ri in range(4):
            cx, cy, cz = pts_c[ri]
            w = width_root * w_scales[ri] * 0.5
            th = thickness * w_scales[ri] * 0.5
            wm = w_bones[ri]
            j4 = (j_main, j_sub[0], 0, 0)
            w4 = (wm, 1.0 - wm, 0.0, 0.0)
            ring = []
            for k in range(segs + 1):
                ang = (k / segs) * 2.0 * math.pi
                ca, sa = math.cos(ang), math.sin(ang)
                px = cx + rx * (ca * w) + fx * (sa * th)
                pz = cz + rz * (ca * w) + fz * (sa * th)
                nx = rx * ca + fx * sa
                nz = rz * ca + fz * sa
                ring.append(self.add_vertex((px, cy, pz), (nx, 0.20, nz), (k / segs, v_uvs[ri]), j4, w4))
            rings.append(ring)

        tip_v = self.add_vertex(
            tip_pos,
            (fx, 0.35 if tip_pos[1] > root_pos[1] else -0.35, fz),
            (0.5, 0.98),
            (j_main, j_sub[0], 0, 0),
            (w_bones[-1], 1.0 - w_bones[-1], 0.0, 0.0),
        )

        def emit_outward_tri(ia, ib, ic):
            pa = self.pos[ia * 3:ia * 3 + 3]
            pb = self.pos[ib * 3:ib * 3 + 3]
            pc = self.pos[ic * 3:ic * 3 + 3]
            ab = (pb[0] - pa[0], pb[1] - pa[1], pb[2] - pa[2])
            ac = (pc[0] - pa[0], pc[1] - pa[1], pc[2] - pa[2])
            cr = (ab[1] * ac[2] - ab[2] * ac[1], ab[2] * ac[0] - ab[0] * ac[2], ab[0] * ac[1] - ab[1] * ac[0])
            na = self.nrm[ia * 3:ia * 3 + 3]
            nb = self.nrm[ib * 3:ib * 3 + 3]
            nc = self.nrm[ic * 3:ic * 3 + 3]
            avg = (na[0] + nb[0] + nc[0], na[1] + nb[1] + nc[1], na[2] + nb[2] + nc[2])
            if cr[0] * avg[0] + cr[1] * avg[1] + cr[2] * avg[2] >= 0.0:
                self.add_tri_idx(ia, ib, ic)
            else:
                self.add_tri_idx(ia, ic, ib)

        for ri in range(len(rings) - 1):
            for k in range(segs):
                emit_outward_tri(rings[ri][k], rings[ri][k + 1], rings[ri + 1][k + 1])
                emit_outward_tri(rings[ri][k], rings[ri + 1][k + 1], rings[ri + 1][k])
        last_r = rings[-1]
        for k in range(segs):
            emit_outward_tri(last_r[k], last_r[k + 1], tip_v)

# ==============================================================================
# Procedural High-Detail PBR Character Textures (Albedo + Normal + ORM)
# ==============================================================================

def build_character_textures(cfg: dict) -> dict:
    tex = {}
    skin_rgb = cfg["skin_rgb"]
    eye_rgb = cfg["eye_rgb"]
    eye_dark = cfg["eye_dark"]
    hair_base = cfg["hair_base"]
    hair_tip = cfg["hair_tip"]
    cloth_a = cfg["cloth_a"]
    cloth_b = cfg["cloth_b"]
    trim_rgb = cfg["trim_rgb"]
    armor_rgb = cfg["armor_rgb"]
    glow_rgb = cfg["glow_rgb"]
    has_chest_tattoo = cfg.get("chest_tattoo", False)

    # 1. Expressive Stylized-Realistic Anime Face (384x384 Albedo + Normal + ORM)
    def face_fn(u, v):
        sr, sg, sb = skin_rgb
        pore = fbm(u, v, 14, 2, 11)
        shade = (pore - 0.5) * 0.03
        r, g, b = sr - shade, sg - shade * 1.1, sb - shade * 1.15
        ht = 0.50 + pore * 0.04
        rough = 0.56
        ao = 0.96

        # Hairline soft forehead shadow
        if v < 0.25:
            t = smooth((0.25 - v) / 0.14)
            r = lerp(r, sr * 0.80, t); g = lerp(g, sg * 0.74, t); b = lerp(b, sb * 0.72, t)
            ao = lerp(ao, 0.74, t)

        # Warm subsurface cheek blush & nose-tip flush
        if 0.54 < v < 0.70:
            for cx in (0.37, 0.63):
                bd = math.sqrt(((u - cx) * 7.8) ** 2 + ((v - 0.61) * 14.0) ** 2)
                if bd < 1.0:
                    bl = smooth(1.0 - bd) * 0.24
                    r = lerp(r, 0.96, bl); g = lerp(g, 0.52, bl); b = lerp(b, 0.50, bl)
                    rough = lerp(rough, 0.48, bl)

        # Nose bridge shading & micro-ridge height
        if 0.482 < u < 0.518 and 0.48 < v < 0.67:
            nose_t = 1.0 - abs(u - 0.50) / 0.018
            ht += nose_t * 0.10
            if v > 0.61:
                r *= (1.0 - 0.10 * nose_t); g *= (1.0 - 0.13 * nose_t); b *= (1.0 - 0.14 * nose_t)

        # Sculpted mouth & lower-lip highlight
        mx = (u - 0.50) / 0.046
        if abs(mx) < 1.0:
            curve_y = 0.762 + (mx * mx) * 0.008
            dy_m = v - curve_y
            if abs(dy_m) < 0.0055:
                edge = 1.0 - smooth(abs(mx))
                r = lerp(r, 0.52, edge * 0.85)
                g = lerp(g, 0.24, edge * 0.85)
                b = lerp(b, 0.24, edge * 0.85)
                ht -= 0.08 * edge
            elif 0.006 < dy_m < 0.019:
                lip = (1.0 - abs(dy_m - 0.012) / 0.007) * (1.0 - mx * mx)
                r = lerp(r, sr * 1.04, lip * 0.35)
                g = lerp(g, sg * 0.82, lip * 0.35)
                b = lerp(b, sb * 0.82, lip * 0.35)
                rough = lerp(rough, 0.34, lip)
                ht += 0.05 * lip

        # Twin Detailed Glossy Anime/CG Eyes (u centers 0.398 & 0.602, v center 0.495)
        for side, ex in ((-1.0, 0.398), (1.0, 0.602)):
            brow_y = 0.382 + side * (u - ex) * 0.20
            if abs(u - ex) < 0.072 and abs(v - brow_y) < 0.010:
                hb = (1.0 - abs(v - brow_y) / 0.010)
                return (hair_base[0] * 0.50, hair_base[1] * 0.50, hair_base[2] * 0.50, ht + 0.06 * hb, 0.45, 0.0, 0.78)

            dx = (u - ex) * 16.5
            dy = (v - 0.495) * 15.5
            if abs(dx) < 1.18 and abs(dy) < 0.98:
                upper_arch = -0.56 + (dx * dx) * 0.25
                # Eyelid crease above upper lash
                if abs(dy - (upper_arch - 0.28)) < 0.05 and abs(dx) < 0.95:
                    return (sr * 0.72, sg * 0.64, sb * 0.62, ht - 0.06, 0.55, 0.0, 0.72)
                # Thick sculpted upper lash
                if abs(dy - upper_arch) < 0.135 or (dy < upper_arch and dy > upper_arch - 0.17 and abs(dx) < 1.06):
                    return (0.07, 0.06, 0.08, ht + 0.05, 0.36, 0.0, 0.65)
                # Subtle lower lash line
                if abs(dy - 0.53) < 0.07 and abs(dx) < 0.84:
                    return (eye_dark[0] * 0.48, eye_dark[1] * 0.42, eye_dark[2] * 0.42, ht, 0.45, 0.0, 0.75)

                if upper_arch < dy < 0.55:
                    sh_eye = smooth((0.14 - dy) * 2.1) * 0.18
                    ir_dx = (u - ex) * 27.0
                    ir_dy = (v - 0.502) * 21.5
                    idist = math.sqrt(ir_dx * ir_dx + ir_dy * ir_dy)
                    if idist < 1.0:
                        if idist > 0.88:
                            return (0.05, 0.05, 0.08, ht - 0.05, 0.22, 0.0, 0.68)
                        ang = math.atan2(ir_dy, ir_dx)
                        fiber = 0.88 + 0.14 * math.sin(ang * 24.0)
                        grad = smooth((ir_dy + 0.65) / 1.45)
                        ir_r = lerp(eye_dark[0], eye_rgb[0], grad) * fiber
                        ir_g = lerp(eye_dark[1], eye_rgb[1], grad) * fiber
                        ir_b = lerp(eye_dark[2], eye_rgb[2], grad) * fiber
                        if idist < 0.34:
                            ir_r *= 0.14; ir_g *= 0.14; ir_b *= 0.18
                        # Crisp glassy iris catchlights
                        hl1 = math.sqrt((ir_dx + 0.38) ** 2 + (ir_dy + 0.34) ** 2)
                        hl2 = math.sqrt((ir_dx - 0.34) ** 2 + (ir_dy - 0.36) ** 2)
                        if hl1 < 0.25 or hl2 < 0.13:
                            return (1.0, 1.0, 1.0, ht + 0.02, 0.08, 0.0, 1.0)
                        return (ir_r, ir_g, ir_b, ht - 0.03, 0.12, 0.0, 0.90)
                    return (0.96 - sh_eye, 0.96 - sh_eye, 0.98 - sh_eye * 0.5, ht - 0.04, 0.14, 0.0, 0.88)

        return (r, g, b, ht, rough, 0.0, ao)
    tex["face"] = bake_pbr_map_set(384, 384, face_fn, normal_strength=2.2)

    # 2. Anatomical Skin (+ Kairo's crisp crimson/ink torso tattoo)
    def skin_fn(u, v):
        sr, sg, sb = skin_rgb
        n = fbm(u, v, 10, 2, 23)
        r, g, b = sr + (n - 0.5) * 0.03, sg + (n - 0.5) * 0.03, sb + (n - 0.5) * 0.025
        # Subtle pectoral & abdominal definition
        abs_wave = math.sin(v * math.pi * 8.0) * math.exp(-((abs(u - 0.5) * 4.5) ** 2))
        ht = 0.50 + n * 0.03 + abs_wave * 0.04
        ao = 0.95 - max(0.0, -abs_wave) * 0.10
        if has_chest_tattoo and 0.18 < u < 0.82 and 0.22 < v < 0.80:
            wave = math.sin((u - 0.5) * 19.0 + math.sin(v * 15.0) * 2.4)
            band = abs((v - 0.52) + 0.12 * math.sin(u * 24.0))
            if (band < 0.030 and wave > 0.18) or (abs(u - 0.5) < 0.055 and abs(v - 0.45) < 0.15 and wave > 0.30):
                return (0.14, 0.05, 0.06, ht, 0.52, 0.0, 0.90)
        return (r, g, b, ht, 0.58, 0.0, ao)
    tex["skin"] = bake_pbr_map_set(256, 256, skin_fn, normal_strength=2.0)

    # 3. Anisotropic Silk-Strand Anime Hair (Albedos + Fine Strand Normal + Specular ORM)
    def hair_fn(u, v):
        strand = math.sin(u * math.pi * 56.0 + fbm(u, v * 0.35, 10, 2, 37) * 5.5) * 0.5 + 0.5
        fine = math.sin(u * math.pi * 120.0) * 0.5 + 0.5
        band = math.exp(-((v - 0.34) / 0.10) ** 2)
        tip_mix = smooth((v - 0.66) / 0.32)
        r = lerp(hair_base[0], hair_tip[0], tip_mix) * (0.80 + 0.24 * strand + 0.06 * fine) + band * 0.26
        g = lerp(hair_base[1], hair_tip[1], tip_mix) * (0.80 + 0.24 * strand + 0.06 * fine) + band * 0.24
        b = lerp(hair_base[2], hair_tip[2], tip_mix) * (0.80 + 0.24 * strand + 0.06 * fine) + band * 0.26
        ht = 0.42 + strand * 0.32 + fine * 0.14
        rough = lerp(0.36, 0.24, band) - strand * 0.04
        ao = 0.78 + strand * 0.22
        return (r, g, b, ht, rough, 0.06, ao)
    tex["hair"] = bake_pbr_map_set(256, 256, hair_fn, normal_strength=3.4)

    # 4. Tailored Combat Fabric (Twill weave, embroidered seams, diamond lining & gold trim)
    def cloth_fn(u, v):
        weave = math.sin(u * 130.0) * math.sin(v * 130.0) * 0.5 + 0.5
        n = fbm(u, v, 10, 2, 53)
        ht = 0.46 + weave * 0.10 + n * 0.05
        # Gold border trim at hem & collar seam
        if v > 0.89 or v < 0.055:
            ridge = 1.0 - abs(((v - 0.945) if v > 0.89 else (v - 0.027)) * 24.0)
            ht = 0.62 + clamp(ridge) * 0.16
            return (trim_rgb[0] + weave * 0.04, trim_rgb[1] + weave * 0.04, trim_rgb[2] + weave * 0.04, ht, 0.34, 0.62, 0.94)
        # Geometric heraldic diamond pattern on lower coat lining
        if 0.72 < v <= 0.89:
            du = abs(((u * 12.0) % 1.0) - 0.5)
            dv = abs(((v * 16.0) % 1.0) - 0.5)
            d_edge = abs(du + dv - 0.42)
            if d_edge < 0.075:
                ht += 0.10
                return (cloth_b[0] * 1.18, cloth_b[1] * 1.18, cloth_b[2] * 1.18, ht, 0.48, 0.25, 0.95)
        mix = smooth((n - 0.45) * 2.5)
        r = lerp(cloth_a[0], cloth_b[0], mix * 0.34) + (weave - 0.5) * 0.04
        g = lerp(cloth_a[1], cloth_b[1], mix * 0.34) + (weave - 0.5) * 0.04
        b = lerp(cloth_a[2], cloth_b[2], mix * 0.34) + (weave - 0.5) * 0.04
        # Vertical tailored seam line down u=0.50
        seam = math.exp(-(((u - 0.50) * 60.0) ** 2))
        ht -= seam * 0.12
        ao = 0.86 + weave * 0.10 - seam * 0.18
        return (r, g, b, ht, 0.72, 0.04, ao)
    tex["cloth"] = bake_pbr_map_set(256, 256, cloth_fn, normal_strength=3.0)

    # 5. Trim / Braided Rope Sash / Straps / Fur Accent
    def trim_fn(u, v):
        twist = math.sin((u * 18.0 + v * 18.0) * math.pi) * 0.5 + 0.5
        grain = fbm(u, v, 14, 2, 71)
        r = trim_rgb[0] * (0.86 + 0.22 * twist) + (grain - 0.5) * 0.06
        g = trim_rgb[1] * (0.86 + 0.22 * twist) + (grain - 0.5) * 0.06
        b = trim_rgb[2] * (0.86 + 0.22 * twist) + (grain - 0.5) * 0.05
        ht = 0.35 + twist * 0.42 + grain * 0.10
        rough = lerp(0.56, 0.36, twist)
        ao = 0.74 + twist * 0.24
        return (r, g, b, ht, rough, 0.18, ao)
    tex["trim"] = bake_pbr_map_set(256, 256, trim_fn, normal_strength=3.8)

    # 6. Brushed Forged Metallic Armor Plates (High metalness + anisotropic sheen + beveled panel borders)
    def armor_fn(u, v):
        brush = math.sin(v * 140.0 + fbm(u, v, 8, 2, 89) * 3.0) * 0.5 + 0.5
        n = fbm(u, v, 10, 2, 89)
        border = (u < 0.08 or u > 0.92 or v < 0.08 or v > 0.92)
        if border:
            return (trim_rgb[0], trim_rgb[1], trim_rgb[2], 0.78, 0.24, 0.90, 0.95)
        ridge = smooth(1.0 - abs(v - 0.5) * 3.2) * 0.14
        r = armor_rgb[0] * (0.90 + brush * 0.14) + ridge + (n - 0.5) * 0.06
        g = armor_rgb[1] * (0.90 + brush * 0.14) + ridge + (n - 0.5) * 0.06
        b = armor_rgb[2] * (0.90 + brush * 0.14) + ridge + (n - 0.5) * 0.06
        ht = 0.48 + brush * 0.12 + ridge * 0.8
        rough = 0.24 + (1.0 - brush) * 0.10
        return (r, g, b, ht, rough, 0.86, 0.92)
    tex["armor"] = bake_pbr_map_set(256, 256, armor_fn, normal_strength=3.0)

    # 7. Elemental Energy Rune Accent (Crisp glowing core)
    def glow_fn(u, v):
        du, dv = abs(u - 0.5) * 2.0, abs(v - 0.5) * 2.0
        core = math.exp(-(du * du + dv * dv) * 2.2)
        ring = 0.82 + 0.18 * math.sin(u * math.pi) * math.sin(v * math.pi)
        return (glow_rgb[0] * ring + core * 0.22, glow_rgb[1] * ring + core * 0.22, glow_rgb[2] * ring + core * 0.22, 0.5, 0.22, 0.15, 1.0)
    tex["glow"] = bake_pbr_map_set(64, 64, glow_fn, bake_maps=False)

    return tex

# ==============================================================================
# Build Anatomically Sculpted High-Poly Hero Fighter Mesh
# ==============================================================================

def build_character_meshes(cfg: dict) -> dict:
    b = {k: SkinnedBucket(k) for k in ("face", "skin", "hair", "cloth", "trim", "armor", "glow")}
    J = BONE_INDEX

    # --- 1. High-Poly Sculpted Anime Head & Jawline (`face`) ---
    # u=0.5 faces +Z strictly; 36 radial segs x 12 contour rings
    h_rings = [
        # (y, rx, rz, front_scale, back_scale, v_uv, j4, w4)
        (1.468, 0.056, 0.058, 1.00, 1.00, 0.98, (J["neck"], J["chest"], 0, 0), (0.80, 0.20, 0, 0)),
        (1.515, 0.049, 0.053, 1.00, 1.00, 0.93, (J["head"], J["neck"], 0, 0), (0.72, 0.28, 0, 0)),
        (1.540, 0.048, 0.088, 1.22, 0.70, 0.84, (J["head"], 0, 0, 0), (1, 0, 0, 0)),
        (1.564, 0.070, 0.095, 1.15, 0.80, 0.78, (J["head"], 0, 0, 0), (1, 0, 0, 0)),
        (1.588, 0.084, 0.100, 1.10, 0.88, 0.72, (J["head"], 0, 0, 0), (1, 0, 0, 0)),
        (1.616, 0.096, 0.106, 1.06, 0.95, 0.60, (J["head"], 0, 0, 0), (1, 0, 0, 0)),
        (1.646, 0.101, 0.110, 1.03, 0.99, 0.48, (J["head"], 0, 0, 0), (1, 0, 0, 0)),
        (1.676, 0.101, 0.110, 1.01, 1.01, 0.36, (J["head"], 0, 0, 0), (1, 0, 0, 0)),
        (1.706, 0.097, 0.106, 1.00, 1.02, 0.24, (J["head"], 0, 0, 0), (1, 0, 0, 0)),
        (1.738, 0.084, 0.092, 0.97, 0.98, 0.11, (J["head"], 0, 0, 0), (1, 0, 0, 0)),
        (1.766, 0.044, 0.048, 0.95, 0.96, 0.03, (J["head"], 0, 0, 0), (1, 0, 0, 0)),
    ]
    segs_h = 36
    v_rings = []
    for y, rx, rz, fs, bs, v_uv, j4, w4 in h_rings:
        rv = []
        for j in range(segs_h + 1):
            ang = ((j / segs_h) - 0.5) * 2.0 * math.pi + math.pi * 0.5
            ca, sa = math.cos(ang), math.sin(ang)
            rad_z = rz * (fs if sa >= 0 else bs)
            px = ca * rx
            pz = sa * rad_z
            # Sculpted nose bridge & tip
            if abs(ca) < 0.18 and sa > 0.78 and 1.586 <= y <= 1.650:
                nose_w = 1.0 - abs(ca) / 0.18
                nose_h = math.sin(((y - 1.586) / 0.064) * math.pi)
                pz += 0.015 * nose_w * (0.45 + 0.55 * nose_h)
            # Subtle brow ridge over eye sockets
            if 0.18 <= abs(ca) <= 0.58 and sa > 0.68 and 1.662 <= y <= 1.688:
                pz += 0.006
            # Subtle inset eye socket plane
            if 0.18 <= abs(ca) <= 0.55 and sa > 0.72 and 1.630 <= y <= 1.660:
                pz -= 0.005
            rv.append(b["face"].add_vertex((px, y, pz), (ca, 0.08, sa), (j / segs_h, v_uv), j4, w4))
        v_rings.append(rv)
    for ri in range(len(h_rings) - 1):
        for j in range(segs_h):
            b["face"].add_quad_idx(v_rings[ri][j], v_rings[ri + 1][j], v_rings[ri + 1][j + 1], v_rings[ri][j + 1])
    c_top = b["face"].add_vertex((0.0, 1.774, 0.0), (0, 1, 0), (0.5, 0.01), (J["head"], 0, 0, 0), (1, 0, 0, 0))
    for j in range(segs_h):
        b["face"].add_tri_idx(c_top, v_rings[-1][j + 1], v_rings[-1][j])

    # Sculpted curved ears
    for sx in (-1.0, 1.0):
        b["face"].add_rounded_shell(
            sx * 0.098, 1.622, -0.004,
            0.024, 0.056, 0.030,
            (J["head"], 0, 0, 0),
            yaw=sx * 0.30,
            p_exp=0.72,
            nu=10, nv=6,
            uv_box=(0.04, 0.60, 0.14, 0.75),
        )

    # --- 2. Multi-Layered Sculpted Bezier Hair (`hair`) ---
    # Inner hair volume skull cap
    b["hair"].add_lofted_tube([
        {"pos": (0.0, 1.668, -0.008), "rx": 0.105, "rz": 0.114, "back_scale": 1.07, "v": 0.12, "j4": (J["head"], 0, 0, 0), "w4": (1, 0, 0, 0)},
        {"pos": (0.0, 1.712, -0.008), "rx": 0.104, "rz": 0.112, "back_scale": 1.06, "v": 0.35, "j4": (J["head"], 0, 0, 0), "w4": (1, 0, 0, 0)},
        {"pos": (0.0, 1.752, -0.006), "rx": 0.088, "rz": 0.096, "back_scale": 1.04, "v": 0.62, "j4": (J["head"], 0, 0, 0), "w4": (1, 0, 0, 0)},
        {"pos": (0.0, 1.782, -0.004), "rx": 0.048, "rz": 0.054, "back_scale": 1.02, "v": 0.88, "j4": (J["head"], 0, 0, 0), "w4": (1, 0, 0, 0)},
    ], segs=24, cap_top=True)

    bang_style = cfg["hair_style"]
    # Dense sculpted front bangs (9 overlapping curved locks framing forehead & brows)
    bang_angles = [-0.72, -0.54, -0.36, -0.18, 0.0, 0.18, 0.36, 0.54, 0.72]
    for bi, ba in enumerate(bang_angles):
        bx = math.sin(ba) * 0.096
        bz = math.cos(ba) * 0.102
        drop = 0.086 + (0.022 if bi % 2 == 0 else 0.0) + (0.018 if bang_style == "layered_side" else 0.0)
        sweep = 0.028 if bang_style in ("layered_side", "royal_swept") else (-0.014 if bi < 4 else 0.014)
        b["hair"].add_hair_lock(
            root_pos=(bx * 0.80, 1.762, bz * 0.80),
            p1_pos=(bx + sweep * 0.3, 1.735, bz + 0.022),
            p2_pos=(bx + sweep * 0.75, 1.692, bz + 0.032),
            tip_pos=(bx + sweep, 1.688 - drop, bz + 0.016),
            width_root=0.046,
            thickness=0.022,
            j_main=J["head"],
        )

    # Temple & cheek-framing sideburn locks
    for sx in (-1.0, 1.0):
        b["hair"].add_hair_lock(
            root_pos=(sx * 0.096, 1.715, 0.016),
            p1_pos=(sx * 0.112, 1.665, 0.028),
            p2_pos=(sx * 0.114, 1.590, 0.040),
            tip_pos=(sx * 0.092, 1.505, 0.048),
            width_root=0.042,
            thickness=0.022,
            j_main=J["head"],
        )
        b["hair"].add_hair_lock(
            root_pos=(sx * 0.092, 1.695, -0.018),
            p1_pos=(sx * 0.116, 1.635, -0.016),
            p2_pos=(sx * 0.120, 1.555, -0.008),
            tip_pos=(sx * 0.105, 1.475, 0.005),
            width_root=0.046,
            thickness=0.024,
            j_main=J["hair_back"],
            j_sub=(J["head"],),
            w_main=0.55,
        )

    # Rich double-row crown & back hair locks (driven smoothly by `hair_back` bone)
    spike_count = 14 if bang_style == "spiky_flame" else 12
    for si in range(spike_count):
        ang = math.pi * 0.48 + (si / max(1, spike_count - 1)) * math.pi * 1.04
        sx_n, sz_n = math.sin(ang), math.cos(ang)
        if bang_style == "spiky_flame":
            # Wild upward flame spikes + lower nape locks
            b["hair"].add_hair_lock(
                root_pos=(sx_n * 0.088, 1.742, sz_n * 0.095),
                p1_pos=(sx_n * 0.125, 1.768 + (si % 2) * 0.018, sz_n * 0.135),
                p2_pos=(sx_n * 0.168, 1.805 + (si % 3) * 0.018, sz_n * 0.178),
                tip_pos=(sx_n * 0.210, 1.842 + (si % 3) * 0.022, sz_n * 0.225),
                width_root=0.056,
                thickness=0.028,
                j_main=J["head"],
                j_sub=(J["hair_back"],),
                w_main=0.45,
            )
            b["hair"].add_hair_lock(
                root_pos=(sx_n * 0.088, 1.665, sz_n * 0.096),
                p1_pos=(sx_n * 0.118, 1.622, sz_n * 0.130),
                p2_pos=(sx_n * 0.132, 1.560, sz_n * 0.155),
                tip_pos=(sx_n * 0.138, 1.480 - (si % 2) * 0.03, sz_n * 0.170),
                width_root=0.052,
                thickness=0.025,
                j_main=J["hair_back"],
                j_sub=(J["head"],),
                w_main=0.75,
            )
        else:
            tail_y = 1.36 if bang_style == "royal_swept" else 1.45
            b["hair"].add_hair_lock(
                root_pos=(sx_n * 0.092, 1.735, sz_n * 0.098),
                p1_pos=(sx_n * 0.120, 1.675, sz_n * 0.128),
                p2_pos=(sx_n * 0.126, 1.575, sz_n * 0.148),
                tip_pos=(sx_n * 0.118, tail_y - (si % 3) * 0.035, sz_n * 0.160),
                width_root=0.054,
                thickness=0.026,
                j_main=J["hair_back"],
                j_sub=(J["head"],),
                w_main=0.74,
            )
    # Heroic top ahoge crest
    b["hair"].add_hair_lock(
        root_pos=(0.0, 1.772, 0.0),
        p1_pos=(-0.015, 1.815, -0.010),
        p2_pos=(-0.038, 1.855, -0.034),
        tip_pos=(-0.068, 1.878, -0.068),
        width_root=0.026,
        thickness=0.013,
        j_main=J["head"],
    )

    # --- 3. Sculpted Athletic Torso (Skin for Kairo, Tailored Tunic for Ryujin/Soren) ---
    torso_bucket = b["skin"] if cfg.get("open_chest", False) else b["cloth"]
    torso_bucket.add_lofted_tube([
        {"pos": (0.0, 0.945, 0.0), "rx": 0.156, "rz": 0.112, "v": 0.94, "j4": (J["pelvis"], 0, 0, 0), "w4": (1, 0, 0, 0)},
        {"pos": (0.0, 1.030, 0.0), "rx": 0.146, "rz": 0.104, "v": 0.78, "j4": (J["spine"], J["pelvis"], 0, 0), "w4": (0.55, 0.45, 0, 0)},
        {"pos": (0.0, 1.125, 0.0), "rx": 0.148, "rz": 0.106, "lobe2": 0.007, "groove_z": 0.008, "v": 0.62, "j4": (J["spine"], J["pelvis"], 0, 0), "w4": (0.75, 0.25, 0, 0)},
        {"pos": (0.0, 1.240, 0.0), "rx": 0.172, "rz": 0.120, "front_scale": 1.10, "lobe2": 0.014, "groove_z": 0.012, "v": 0.42, "j4": (J["chest"], J["spine"], 0, 0), "w4": (0.70, 0.30, 0, 0)},
        {"pos": (0.0, 1.355, 0.0), "rx": 0.194, "rz": 0.122, "front_scale": 1.10, "lobe2": 0.016, "groove_z": 0.010, "v": 0.24, "j4": (J["chest"], J["spine"], 0, 0), "w4": (0.85, 0.15, 0, 0)},
        {"pos": (0.0, 1.430, 0.0), "rx": 0.186, "rz": 0.108, "front_scale": 1.04, "v": 0.13, "j4": (J["chest"], J["neck"], 0, 0), "w4": (0.85, 0.15, 0, 0)},
        {"pos": (0.0, 1.475, 0.0), "rx": 0.072, "rz": 0.068, "v": 0.05, "j4": (J["neck"], J["chest"], 0, 0), "w4": (0.70, 0.30, 0, 0)},
    ], segs=24, cap_top=True, cap_bot=True)

    # --- 4. Signature Tailored Anime Outfits (Curved Layered Garments, Zero Boxes!) ---
    if cfg["outfit_style"] == "brawler_hoodie":
        # Sculpted open crimson-and-black hooded martial jacket wrapping cleanly around chest
        for sx in (-1.0, 1.0):
            cj = J["coat_L"] if sx < 0 else J["coat_R"]
            if sx < 0:
                ang_a, ang_b = 0.65 * math.pi, 1.38 * math.pi
            else:
                ang_a, ang_b = -0.38 * math.pi, 0.35 * math.pi
            b["cloth"].add_garment_wrap([
                {"pos": (0.0, 1.43, 0.0), "rx": 0.194, "rz": 0.128, "ripple": 0.0, "v": 0.10, "j4": (J["chest"], J["neck"], 0, 0), "w4": (0.85, 0.15, 0, 0)},
                {"pos": (0.0, 1.28, 0.0), "rx": 0.192, "rz": 0.136, "ripple": 0.008, "v": 0.35, "j4": (J["chest"], J["spine"], 0, 0), "w4": (0.80, 0.20, 0, 0)},
                {"pos": (0.0, 1.12, 0.0), "rx": 0.172, "rz": 0.126, "ripple": 0.010, "v": 0.58, "j4": (J["spine"], J["pelvis"], 0, 0), "w4": (0.75, 0.25, 0, 0)},
                {"pos": (0.0, 0.96, -0.01), "rx": 0.184, "rz": 0.136, "ripple": 0.014, "v": 0.78, "j4": (cj, J["pelvis"], 0, 0), "w4": (0.60, 0.40, 0, 0)},
                {"pos": (0.0, 0.78, -0.02), "rx": 0.215, "rz": 0.160, "ripple": 0.018, "v": 0.98, "j4": (cj, J["pelvis"], 0, 0), "w4": (0.80, 0.20, 0, 0)},
            ], ang_start=ang_a, ang_end=ang_b, segs=12, thickness=0.018)

            # Crimson-gold jacket front lapel trim piping
            lx_base = sx * 0.075
            b["trim"].add_rounded_shell(
                lx_base, 1.20, 0.132,
                0.026, 0.44, 0.022,
                (J["chest"], J["spine"], 0, 0),
                w4=(0.75, 0.25, 0, 0),
                yaw=sx * 0.22,
                p_exp=0.70,
                nu=10, nv=6,
            )

        # Back jacket panel + sculpted draped hood collar
        b["cloth"].add_garment_wrap([
            {"pos": (0.0, 1.43, -0.01), "rx": 0.194, "rz": 0.125, "ripple": 0.0, "v": 0.10, "j4": (J["chest"], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (0.0, 1.25, -0.01), "rx": 0.186, "rz": 0.132, "ripple": 0.006, "v": 0.42, "j4": (J["chest"], J["spine"], 0, 0), "w4": (0.75, 0.25, 0, 0)},
            {"pos": (0.0, 1.02, -0.02), "rx": 0.172, "rz": 0.126, "ripple": 0.010, "v": 0.72, "j4": (J["pelvis"], J["spine"], 0, 0), "w4": (0.65, 0.35, 0, 0)},
        ], ang_start=1.18 * math.pi, ang_end=1.82 * math.pi, segs=12, thickness=0.018)
        b["cloth"].add_lofted_tube([
            {"pos": (0.0, 1.42, -0.022), "rx": 0.158, "rz": 0.146, "v": 0.15, "j4": (J["chest"], J["neck"], 0, 0), "w4": (0.7, 0.3, 0, 0)},
            {"pos": (0.0, 1.50, -0.036), "rx": 0.152, "rz": 0.142, "v": 0.08, "j4": (J["neck"], J["chest"], 0, 0), "w4": (0.6, 0.4, 0, 0)},
            {"pos": (0.0, 1.55, -0.048), "rx": 0.136, "rz": 0.132, "v": 0.03, "j4": (J["neck"], J["chest"], 0, 0), "w4": (0.6, 0.4, 0, 0)},
        ], segs=22)

        # Twisted Shimenawa Braided Rope Sash + Hanging Rope Tails + Glowing Belt Core
        b["trim"].add_lofted_tube([
            {"pos": (0.0, 0.925, 0.0), "rx": 0.186, "rz": 0.138, "v": 0.15, "j4": (J["pelvis"], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (0.0, 0.975, 0.0), "rx": 0.192, "rz": 0.144, "v": 0.50, "j4": (J["pelvis"], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (0.0, 1.025, 0.0), "rx": 0.178, "rz": 0.132, "v": 0.85, "j4": (J["pelvis"], J["spine"], 0, 0), "w4": (0.8, 0.2, 0, 0)},
        ], segs=24)
        for sx, h_x, h_y, h_z, cj in ((-1.0, -0.095, 0.84, 0.132, J["coat_L"]), (1.0, 0.105, 0.87, 0.125, J["coat_R"])):
            b["trim"].add_rounded_shell(
                h_x, h_y, h_z,
                0.068, 0.25, 0.048,
                (cj, J["pelvis"], 0, 0),
                w4=(0.72, 0.28, 0, 0),
                pitch=0.14,
                taper_top=0.80,
                p_exp=0.72,
                nu=12, nv=7,
            )
        b["glow"].add_rounded_shell(0.0, 0.98, 0.148, 0.066, 0.056, 0.032, (J["pelvis"], 0, 0, 0), p_exp=0.65, nu=12, nv=6)

    elif cfg["outfit_style"] == "tactical_longcoat":
        # High standing storm collar
        b["cloth"].add_lofted_tube([
            {"pos": (0.0, 1.41, 0.0), "rx": 0.122, "rz": 0.112, "v": 0.10, "j4": (J["neck"], J["chest"], 0, 0), "w4": (0.6, 0.4, 0, 0)},
            {"pos": (0.0, 1.48, -0.008), "rx": 0.118, "rz": 0.115, "v": 0.06, "j4": (J["neck"], J["chest"], 0, 0), "w4": (0.7, 0.3, 0, 0)},
            {"pos": (0.0, 1.545, -0.015), "rx": 0.114, "rz": 0.118, "v": 0.02, "j4": (J["neck"], J["chest"], 0, 0), "w4": (0.7, 0.3, 0, 0)},
        ], segs=22)

        # Twin flared sculpted tactical longcoat tails wrapping hips cleanly (zero square boxes!)
        for sx in (-1.0, 1.0):
            cj = J["coat_L"] if sx < 0 else J["coat_R"]
            ang_a, ang_b = (0.72 * math.pi, 1.46 * math.pi) if sx < 0 else (-0.46 * math.pi, 0.28 * math.pi)
            b["cloth"].add_garment_wrap([
                {"pos": (0.0, 1.00, -0.01), "rx": 0.172, "rz": 0.132, "ripple": 0.004, "v": 0.56, "j4": (J["pelvis"], 0, 0, 0), "w4": (1, 0, 0, 0)},
                {"pos": (0.0, 0.84, -0.02), "rx": 0.198, "rz": 0.155, "ripple": 0.012, "v": 0.72, "j4": (cj, J["pelvis"], 0, 0), "w4": (0.75, 0.25, 0, 0)},
                {"pos": (0.0, 0.64, -0.03), "rx": 0.228, "rz": 0.185, "ripple": 0.018, "v": 0.86, "j4": (cj, J["pelvis"], 0, 0), "w4": (0.85, 0.15, 0, 0)},
                {"pos": (0.0, 0.44, -0.045), "rx": 0.258, "rz": 0.210, "ripple": 0.022, "v": 0.99, "j4": (cj, J["pelvis"], 0, 0), "w4": (0.90, 0.10, 0, 0)},
            ], ang_start=ang_a, ang_end=ang_b, segs=14, thickness=0.018)

        # Cross-chest sculpted tactical strap & belt
        b["trim"].add_rounded_shell(0.0, 1.24, 0.0, 0.365, 0.056, 0.255, (J["chest"], J["spine"], 0, 0), w4=(0.8, 0.2, 0, 0), pitch=0.34, p_exp=0.65, nu=14, nv=6)
        b["trim"].add_lofted_tube([
            {"pos": (0.0, 0.945, 0.0), "rx": 0.168, "rz": 0.125, "v": 0.2, "j4": (J["pelvis"], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (0.0, 1.005, 0.0), "rx": 0.172, "rz": 0.128, "v": 0.8, "j4": (J["pelvis"], 0, 0, 0), "w4": (1, 0, 0, 0)},
        ], segs=24)
        b["trim"].add_rounded_shell(-0.18, 0.92, 0.055, 0.082, 0.115, 0.095, (J["coat_L"], J["pelvis"], 0, 0), w4=(0.6, 0.4, 0, 0), p_exp=0.58)
        b["glow"].add_rounded_shell(0.0, 0.98, 0.138, 0.062, 0.052, 0.032, (J["pelvis"], 0, 0, 0), p_exp=0.62)

        # Sculpted curved Storm Pauldron + Fin Spike on right shoulder
        b["armor"].add_rounded_shell(0.215, 1.445, 0.0, 0.185, 0.105, 0.195, (J["shoulder_R"], J["chest"], 0, 0), w4=(0.8, 0.2, 0, 0), yaw=0.1, pitch=-0.22, taper_top=0.68, p_exp=0.68)
        b["armor"].add_rounded_shell(0.268, 1.525, 0.0, 0.085, 0.125, 0.095, (J["shoulder_R"], J["chest"], 0, 0), w4=(0.8, 0.2, 0, 0), pitch=-0.35, taper_top=0.22, p_exp=0.62)

    else:
        # Sovereign Vanguard royal high collar
        b["cloth"].add_lofted_tube([
            {"pos": (0.0, 1.42, 0.0), "rx": 0.130, "rz": 0.115, "v": 0.10, "j4": (J["neck"], J["chest"], 0, 0), "w4": (0.6, 0.4, 0, 0)},
            {"pos": (0.0, 1.49, -0.008), "rx": 0.126, "rz": 0.118, "v": 0.06, "j4": (J["neck"], J["chest"], 0, 0), "w4": (0.7, 0.3, 0, 0)},
            {"pos": (0.0, 1.555, -0.016), "rx": 0.120, "rz": 0.122, "v": 0.02, "j4": (J["neck"], J["chest"], 0, 0), "w4": (0.7, 0.3, 0, 0)},
        ], segs=22)

        # Split royal flared longcoat tails with diamond gold border
        for sx in (-1.0, 1.0):
            cj = J["coat_L"] if sx < 0 else J["coat_R"]
            ang_a, ang_b = (0.74 * math.pi, 1.48 * math.pi) if sx < 0 else (-0.48 * math.pi, 0.26 * math.pi)
            b["cloth"].add_garment_wrap([
                {"pos": (0.0, 1.00, -0.01), "rx": 0.174, "rz": 0.132, "ripple": 0.004, "v": 0.54, "j4": (J["pelvis"], 0, 0, 0), "w4": (1, 0, 0, 0)},
                {"pos": (0.0, 0.78, -0.025), "rx": 0.205, "rz": 0.160, "ripple": 0.014, "v": 0.70, "j4": (cj, J["pelvis"], 0, 0), "w4": (0.78, 0.22, 0, 0)},
                {"pos": (0.0, 0.56, -0.045), "rx": 0.238, "rz": 0.195, "ripple": 0.020, "v": 0.85, "j4": (cj, J["pelvis"], 0, 0), "w4": (0.88, 0.12, 0, 0)},
                {"pos": (0.0, 0.34, -0.065), "rx": 0.270, "rz": 0.225, "ripple": 0.025, "v": 0.99, "j4": (cj, J["pelvis"], 0, 0), "w4": (0.92, 0.08, 0, 0)},
            ], ang_start=ang_a, ang_end=ang_b, segs=14, thickness=0.018)

        # Draped asymmetric fur shoulder mantle + twin beveled royal gold pauldrons
        b["trim"].add_rounded_shell(-0.075, 1.468, -0.055, 0.43, 0.112, 0.245, (J["chest"], J["shoulder_L"], 0, 0), w4=(0.75, 0.25, 0, 0), yaw=-0.12, p_exp=0.78, curve_z=-0.025)
        b["armor"].add_rounded_shell(-0.215, 1.445, 0.0, 0.175, 0.102, 0.185, (J["shoulder_L"], J["chest"], 0, 0), w4=(0.8, 0.2, 0, 0), pitch=0.22, taper_top=0.68, p_exp=0.68)
        b["armor"].add_rounded_shell(0.215, 1.445, 0.0, 0.175, 0.102, 0.185, (J["shoulder_R"], J["chest"], 0, 0), w4=(0.8, 0.2, 0, 0), pitch=-0.22, taper_top=0.68, p_exp=0.68)
        b["armor"].add_rounded_shell(0.0, 0.98, 0.122, 0.112, 0.082, 0.042, (J["pelvis"], 0, 0, 0), p_exp=0.60)
        b["glow"].add_rounded_shell(0.0, 1.38, 0.128, 0.054, 0.076, 0.032, (J["chest"], 0, 0, 0), taper_top=0.45, p_exp=0.62)

    # --- 5. Anatomically Sculpted Arms, Gauntlets & Articulated Hands ---
    for sx, sh_n, ua_n, fa_n, ha_n in (
        (-1.0, "shoulder_L", "upper_arm_L", "forearm_L", "hand_L"),
        ( 1.0, "shoulder_R", "upper_arm_R", "forearm_R", "hand_R"),
    ):
        arm_mat = b["skin"] if cfg.get("bare_arms", False) else b["cloth"]
        ax = sx * 0.205
        # Deltoid cap + sculpted bicep + elbow
        arm_mat.add_lofted_tube([
            {"pos": (ax, 1.425, 0.0), "rx": 0.072, "rz": 0.070, "v": 0.08, "j4": (J[ua_n], J[sh_n], 0, 0), "w4": (0.7, 0.3, 0, 0)},
            {"pos": (ax + sx * 0.012, 1.345, 0.0), "rx": 0.062, "rz": 0.062, "v": 0.32, "j4": (J[ua_n], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (ax + sx * 0.018, 1.255, 0.0), "rx": 0.056, "rz": 0.058, "v": 0.62, "j4": (J[ua_n], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (ax + sx * 0.020, 1.150, 0.0), "rx": 0.048, "rz": 0.048, "v": 0.90, "j4": (J[ua_n], J[fa_n], 0, 0), "w4": (0.55, 0.45, 0, 0)},
        ], segs=20, cap_top=True)

        # Contoured Armored Gauntlet with wrist taper
        b["armor"].add_lofted_tube([
            {"pos": (ax + sx * 0.020, 1.152, 0.0), "rx": 0.054, "rz": 0.054, "v": 0.10, "j4": (J[fa_n], J[ua_n], 0, 0), "w4": (0.7, 0.3, 0, 0)},
            {"pos": (ax + sx * 0.020, 1.075, 0.0), "rx": 0.058, "rz": 0.060, "v": 0.38, "j4": (J[fa_n], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (ax + sx * 0.020, 0.985, 0.0), "rx": 0.050, "rz": 0.052, "v": 0.68, "j4": (J[fa_n], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (ax + sx * 0.020, 0.920, 0.0), "rx": 0.042, "rz": 0.044, "v": 0.92, "j4": (J[fa_n], J[ha_n], 0, 0), "w4": (0.7, 0.3, 0, 0)},
        ], segs=20, cap_bot=True)
        b["glow"].add_rounded_shell(ax + sx * 0.072, 1.035, 0.0, 0.018, 0.080, 0.032, (J[fa_n], 0, 0, 0), p_exp=0.60, nu=10, nv=6)

        # Articulated Hand: wrist collar + curved palm + curled fingers + opposable thumb
        b["trim"].add_rounded_shell(ax + sx * 0.020, 0.918, 0.008, 0.082, 0.028, 0.092, (J[ha_n], J[fa_n], 0, 0), w4=(0.7, 0.3, 0, 0), p_exp=0.72)
        b["armor"].add_rounded_shell(ax + sx * 0.020, 0.876, 0.006, 0.066, 0.068, 0.074, (J[ha_n], J[fa_n], 0, 0), w4=(0.9, 0.1, 0, 0), p_exp=0.72)
        b["armor"].add_rounded_shell(ax + sx * 0.020, 0.834, 0.018, 0.062, 0.044, 0.056, (J[ha_n], 0, 0, 0), pitch=0.28, p_exp=0.76)
        b["armor"].add_rounded_shell(ax - sx * 0.008, 0.868, 0.054, 0.030, 0.048, 0.036, (J[ha_n], 0, 0, 0), pitch=-0.22, p_exp=0.76, nu=10, nv=6)

    # --- 6. Sculpted Combat Trousers, Curved Knee Plates & Contoured Boots (Soles STRICTLY y=0.000!) ---
    for sx, th_n, sh_n, ft_n in (
        (-1.0, "thigh_L", "shin_L", "foot_L"),
        ( 1.0, "thigh_R", "shin_R", "foot_R"),
    ):
        lx = sx * 0.105
        # Sculpted thigh & muscular taper to knee
        b["cloth"].add_lofted_tube([
            {"pos": (lx, 0.960, 0.0), "rx": 0.094, "rz": 0.098, "v": 0.08, "j4": (J[th_n], J["pelvis"], 0, 0), "w4": (0.65, 0.35, 0, 0)},
            {"pos": (lx, 0.820, 0.0), "rx": 0.090, "rz": 0.094, "v": 0.32, "j4": (J[th_n], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (lx, 0.675, 0.0), "rx": 0.078, "rz": 0.082, "v": 0.58, "j4": (J[th_n], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (lx, 0.520, 0.0), "rx": 0.068, "rz": 0.072, "v": 0.82, "j4": (J[th_n], J[sh_n], 0, 0), "w4": (0.55, 0.45, 0, 0)},
        ], segs=22, cap_top=True)

        # Curved beveled Knee Armor Guard
        b["armor"].add_rounded_shell(
            lx, 0.520, 0.068,
            0.094, 0.102, 0.056,
            (J[sh_n], J[th_n], 0, 0),
            w4=(0.65, 0.35, 0, 0),
            taper_top=0.82,
            p_exp=0.66,
            nu=12, nv=7,
            curve_z=-0.015,
        )

        # Knee-high contoured Calf Boot shaft + cuff trim
        b["armor"].add_lofted_tube([
            {"pos": (lx, 0.510, 0.0), "rx": 0.074, "rz": 0.076, "v": 0.10, "j4": (J[sh_n], J[th_n], 0, 0), "w4": (0.85, 0.15, 0, 0)},
            {"pos": (lx, 0.375, -0.006), "rx": 0.070, "rz": 0.076, "v": 0.38, "j4": (J[sh_n], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (lx, 0.235, -0.008), "rx": 0.060, "rz": 0.064, "v": 0.65, "j4": (J[sh_n], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (lx, 0.095, 0.0), "rx": 0.054, "rz": 0.058, "v": 0.88, "j4": (J[ft_n], J[sh_n], 0, 0), "w4": (0.65, 0.35, 0, 0)},
        ], segs=22)

        # Contoured Boot Foot + Rounded Toe Box + Grounded Tread Sole resting STRICTLY at y=0.000
        b["armor"].add_rounded_shell(
            lx, 0.060, 0.058,
            0.106, 0.076, 0.215,
            (J[ft_n], 0, 0, 0),
            taper_top=0.84,
            p_exp=0.74,
            nu=14, nv=7,
        )
        # Beveled sole grounded cleanly on y = 0.000 (center y=0.015, sy=0.030 -> minY = 0.000!)
        b["trim"].add_rounded_shell(
            lx, 0.015, 0.058,
            0.112, 0.030, 0.232,
            (J[ft_n], 0, 0, 0),
            taper_top=0.95,
            p_exp=0.42,
            nu=14, nv=5,
        )
        b["trim"].add_lofted_tube([
            {"pos": (lx, 0.435, 0.0), "rx": 0.078, "rz": 0.080, "v": 0.2, "j4": (J[sh_n], 0, 0, 0), "w4": (1, 0, 0, 0)},
            {"pos": (lx, 0.472, 0.0), "rx": 0.080, "rz": 0.082, "v": 0.8, "j4": (J[sh_n], 0, 0, 0), "w4": (1, 0, 0, 0)},
        ], segs=20, cap_top=True, cap_bot=True)
        b["glow"].add_rounded_shell(lx, 0.36, 0.074, 0.036, 0.078, 0.022, (J[sh_n], 0, 0, 0), p_exp=0.60, nu=10, nv=5)

    return b

# ==============================================================================
# 15-Clip Expressive Skeletal Animation Suite
# ==============================================================================

def build_15_animations() -> list:
    clips = []

    def q(rx=0.0, ry=0.0, rz=0.0):
        return euler_to_quat(math.radians(rx), math.radians(ry), math.radians(rz))

    def clip(name, duration, keyframes):
        return {"name": name, "duration": duration, "tracks": keyframes}

    def bounce_pelvis(y_list):
        base_y = BONE_WORLD[BONE_INDEX["pelvis"]][1]
        return [[0.0, base_y + dy, 0.0] for dy in y_list]

    # 0. IDLE
    t_idle = [0.0, 0.6, 1.2]
    clips.append(clip("idle", 1.2, {
        "pelvis": (t_idle, [q(4, -12, 0), q(6, -12, 0), q(4, -12, 0)], bounce_pelvis([-0.03, -0.055, -0.03])),
        "spine":  (t_idle, [q(6, 6, 0), q(8, 6, 0), q(6, 6, 0)]),
        "chest":  (t_idle, [q(4, 14, 0), q(6, 14, 0), q(4, 14, 0)]),
        "head":   (t_idle, [q(-6, -8, 0), q(-8, -8, 0), q(-6, -8, 0)]),
        "hair_back": (t_idle, [q(4, 0, 0), q(9, 0, 0), q(4, 0, 0)]),
        "upper_arm_L": (t_idle, [q(-42, 0, -18), q(-46, 0, -20), q(-42, 0, -18)]),
        "forearm_L":   (t_idle, [q(-78, 0, 12), q(-84, 0, 12), q(-78, 0, 12)]),
        "upper_arm_R": (t_idle, [q(-56, 0, 20), q(-62, 0, 22), q(-56, 0, 20)]),
        "forearm_R":   (t_idle, [q(-88, 0, -14), q(-94, 0, -14), q(-88, 0, -14)]),
        "thigh_L": (t_idle, [q(-16, 0, -7), q(-20, 0, -7), q(-16, 0, -7)]),
        "shin_L":  (t_idle, [q(24, 0, 0), q(30, 0, 0), q(24, 0, 0)]),
        "thigh_R": (t_idle, [q(14, 0, 8), q(18, 0, 8), q(14, 0, 8)]),
        "shin_R":  (t_idle, [q(18, 0, 0), q(24, 0, 0), q(18, 0, 0)]),
        "coat_L":  (t_idle, [q(-8, 0, -6), q(-12, 0, -8), q(-8, 0, -6)]),
        "coat_R":  (t_idle, [q(-8, 0, 6), q(-12, 0, 8), q(-8, 0, 6)]),
    }))

    # 1. WALK
    tw = [0.0, 0.2, 0.4, 0.6, 0.8]
    clips.append(clip("walk", 0.8, {
        "pelvis": (tw, [q(4, 0, 2), q(5, -4, 0), q(4, 0, -2), q(5, 4, 0), q(4, 0, 2)], bounce_pelvis([-0.02, -0.05, -0.02, -0.05, -0.02])),
        "chest":  (tw, [q(6, 5, 0), q(6, 0, 0), q(6, -5, 0), q(6, 0, 0), q(6, 5, 0)]),
        "head":   (tw, [q(-4, 0, 0)] * 5),
        "hair_back": (tw, [q(10, 0, 0), q(16, 0, 0), q(10, 0, 0), q(16, 0, 0), q(10, 0, 0)]),
        "upper_arm_L": (tw, [q(-24,0,-12), q(0,0,-12), q(22,0,-12), q(0,0,-12), q(-24,0,-12)]),
        "forearm_L":   (tw, [q(-32,0,0), q(-24,0,0), q(-18,0,0), q(-24,0,0), q(-32,0,0)]),
        "upper_arm_R": (tw, [q(22,0,12), q(0,0,12), q(-24,0,12), q(0,0,12), q(22,0,12)]),
        "forearm_R":   (tw, [q(-18,0,0), q(-24,0,0), q(-32,0,0), q(-24,0,0), q(-18,0,0)]),
        "thigh_L": (tw, [q(24,0,-3), q(-8,0,-3), q(-28,0,-3), q(0,0,-3), q(24,0,-3)]),
        "shin_L":  (tw, [q(12,0,0), q(32,0,0), q(16,0,0), q(44,0,0), q(12,0,0)]),
        "thigh_R": (tw, [q(-28,0,3), q(0,0,3), q(24,0,3), q(-8,0,3), q(-28,0,3)]),
        "shin_R":  (tw, [q(16,0,0), q(44,0,0), q(12,0,0), q(32,0,0), q(16,0,0)]),
        "coat_L":  (tw, [q(-14,0,-8), q(-20,0,-10), q(-10,0,-6), q(-18,0,-9), q(-14,0,-8)]),
        "coat_R":  (tw, [q(-10,0,6), q(-18,0,9), q(-14,0,8), q(-20,0,10), q(-10,0,6)]),
    }))

    # 2. RUN
    tr = [0.0, 0.14, 0.28, 0.42, 0.56]
    clips.append(clip("run", 0.56, {
        "pelvis": (tr, [q(16, -6, 0), q(18, 0, 0), q(16, 6, 0), q(18, 0, 0), q(16, -6, 0)], bounce_pelvis([-0.05, -0.09, -0.05, -0.09, -0.05])),
        "spine":  (tr, [q(14, 0, 0)] * 5),
        "chest":  (tr, [q(12, 8, 0), q(14, 0, 0), q(12, -8, 0), q(14, 0, 0), q(12, 8, 0)]),
        "head":   (tr, [q(-26, 0, 0)] * 5),
        "hair_back": (tr, [q(36, 0, 0), q(46, 0, 0), q(36, 0, 0), q(46, 0, 0), q(36, 0, 0)]),
        "upper_arm_L": (tr, [q(-54,0,-14), q(0,0,-14), q(48,0,-14), q(0,0,-14), q(-54,0,-14)]),
        "forearm_L":   (tr, [q(-88,0,0)] * 5),
        "upper_arm_R": (tr, [q(48,0,14), q(0,0,14), q(-54,0,14), q(0,0,14), q(48,0,14)]),
        "forearm_R":   (tr, [q(-88,0,0)] * 5),
        "thigh_L": (tr, [q(42,0,-4), q(-12,0,-4), q(-48,0,-4), q(10,0,-4), q(42,0,-4)]),
        "shin_L":  (tr, [q(16,0,0), q(68,0,0), q(32,0,0), q(76,0,0), q(16,0,0)]),
        "thigh_R": (tr, [q(-48,0,4), q(10,0,4), q(42,0,4), q(-12,0,4), q(-48,0,4)]),
        "shin_R":  (tr, [q(32,0,0), q(76,0,0), q(16,0,0), q(68,0,0), q(32,0,0)]),
        "coat_L":  (tr, [q(-34,0,-14), q(-44,0,-18), q(-32,0,-12), q(-44,0,-18), q(-34,0,-14)]),
        "coat_R":  (tr, [q(-32,0,12), q(-44,0,18), q(-34,0,14), q(-44,0,18), q(-32,0,12)]),
    }))

    # 3. TURN
    tt = [0.0, 0.18, 0.36]
    clips.append(clip("turn", 0.36, {
        "pelvis": (tt, [q(6, -32, 0), q(10, 0, 0), q(4, -12, 0)], bounce_pelvis([-0.03, -0.07, -0.03])),
        "chest":  (tt, [q(8, -28, 0), q(10, 12, 0), q(4, 14, 0)]),
        "head":   (tt, [q(-4, 24, 0), q(-6, -10, 0), q(-6, -8, 0)]),
        "hair_back": (tt, [q(8, -18, 0), q(16, 18, 0), q(6, 0, 0)]),
        "upper_arm_L": (tt, [q(-36,0,-24), q(-48,0,-32), q(-42,0,-18)]),
        "upper_arm_R": (tt, [q(-48,0,24), q(-64,0,32), q(-56,0,20)]),
        "thigh_L": (tt, [q(-14,0,-8), q(-30,0,-12), q(-16,0,-7)]),
        "shin_L":  (tt, [q(22,0,0), q(44,0,0), q(24,0,0)]),
        "thigh_R": (tt, [q(12,0,8), q(24,0,12), q(14,0,8)]),
        "coat_L":  (tt, [q(-10,0,-10), q(-22,0,-20), q(-8,0,-6)]),
        "coat_R":  (tt, [q(-10,0,10), q(-22,0,20), q(-8,0,6)]),
    }))

    # 4. PUNCH
    tp = [0.0, 0.12, 0.24, 0.44]
    clips.append(clip("punch", 0.44, {
        "pelvis": (tp, [q(8, 22, 0), q(12, -32, 0), q(10, -24, 0), q(4, -12, 0)], bounce_pelvis([-0.04, -0.06, -0.05, -0.03])),
        "spine":  (tp, [q(10, 14, 0), q(14, -22, 0), q(12, -16, 0), q(6, 6, 0)]),
        "chest":  (tp, [q(8, 26, 0), q(16, -34, 0), q(12, -24, 0), q(4, 14, 0)]),
        "head":   (tp, [q(-8, -22, 0), q(-10, 20, 0), q(-8, 12, 0), q(-6, -8, 0)]),
        "hair_back": (tp, [q(6, 12, 0), q(26, -16, 0), q(16, -10, 0), q(4, 0, 0)]),
        "upper_arm_R": (tp, [q(24, 0, 26), q(-88, -10, 6), q(-72, -6, 10), q(-56, 0, 20)]),
        "forearm_R":   (tp, [q(-115, 0, 0), q(-8, 0, 0), q(-24, 0, 0), q(-88, 0, -14)]),
        "upper_arm_L": (tp, [q(-42, 0, -18), q(18, 0, -26), q(10, 0, -22), q(-42, 0, -18)]),
        "forearm_L":   (tp, [q(-88, 0, 10), q(-104, 0, 14), q(-96, 0, 12), q(-78, 0, 12)]),
        "thigh_L": (tp, [q(-24, 0, -8), q(-36, 0, -10), q(-28, 0, -8), q(-16, 0, -7)]),
        "shin_L":  (tp, [q(34, 0, 0), q(46, 0, 0), q(36, 0, 0), q(24, 0, 0)]),
        "thigh_R": (tp, [q(18, 0, 8), q(32, 0, 10), q(24, 0, 8), q(14, 0, 8)]),
        "coat_L":  (tp, [q(-10, 0, -10), q(-28, 0, -18), q(-20, 0, -12), q(-8, 0, -6)]),
        "coat_R":  (tp, [q(-10, 0, 10), q(-22, 0, 16), q(-16, 0, 12), q(-8, 0, 6)]),
    }))

    # 5. KICK
    tk = [0.0, 0.14, 0.28, 0.50]
    clips.append(clip("kick", 0.50, {
        "pelvis": (tk, [q(6, -16, 0), q(-14, 48, -14), q(-10, 38, -10), q(4, -12, 0)], bounce_pelvis([-0.03, -0.02, -0.02, -0.03])),
        "spine":  (tk, [q(6, 0, 0), q(-12, -18, 12), q(-8, -12, 8), q(6, 6, 0)]),
        "chest":  (tk, [q(6, 12, 0), q(-10, -28, 16), q(-6, -18, 10), q(4, 14, 0)]),
        "head":   (tk, [q(-6, 0, 0), q(6, -14, -10), q(2, -10, -6), q(-6, -8, 0)]),
        "hair_back": (tk, [q(8, 0, 0), q(28, 22, 0), q(18, 14, 0), q(4, 0, 0)]),
        "thigh_R": (tk, [q(-18, 0, 10), q(-98, 16, 26), q(-78, 12, 20), q(14, 0, 8)]),
        "shin_R":  (tk, [q(76, 0, 0), q(6, 0, 0), q(24, 0, 0), q(18, 0, 0)]),
        "foot_R":  (tk, [q(12, 0, 0), q(24, 0, 0), q(14, 0, 0), q(0, 0, 0)]),
        "thigh_L": (tk, [q(-18, 0, -6), q(-12, 0, -10), q(-14, 0, -8), q(-16, 0, -7)]),
        "shin_L":  (tk, [q(24, 0, 0), q(16, 0, 0), q(20, 0, 0), q(24, 0, 0)]),
        "upper_arm_L": (tk, [q(-42,0,-22), q(-18,0,-52), q(-28,0,-36), q(-42,0,-18)]),
        "upper_arm_R": (tk, [q(-56,0,22), q(16,0,46), q(-12,0,34), q(-56,0,20)]),
        "coat_L":  (tk, [q(-10,0,-8), q(-32,0,-26), q(-22,0,-18), q(-8,0,-6)]),
        "coat_R":  (tk, [q(-10,0,8), q(-38,0,28), q(-24,0,18), q(-8,0,6)]),
    }))

    # 6. BLOCK
    tb = [0.0, 0.2, 0.4]
    clips.append(clip("block", 0.4, {
        "pelvis": (tb, [q(10, 0, 0)] * 3, bounce_pelvis([-0.10, -0.11, -0.10])),
        "spine":  (tb, [q(14, 0, 0)] * 3),
        "chest":  (tb, [q(12, 0, 0)] * 3),
        "head":   (tb, [q(10, 0, 0)] * 3),
        "upper_arm_L": (tb, [q(-78, 22, 16)] * 3),
        "forearm_L":   (tb, [q(-102, 0, 26)] * 3),
        "upper_arm_R": (tb, [q(-74, -22, -16)] * 3),
        "forearm_R":   (tb, [q(-104, 0, -26)] * 3),
        "thigh_L": (tb, [q(-32, 0, -14)] * 3),
        "shin_L":  (tb, [q(48, 0, 0)] * 3),
        "thigh_R": (tb, [q(-26, 0, 14)] * 3),
        "shin_R":  (tb, [q(42, 0, 0)] * 3),
        "coat_L":  (tb, [q(-16, 0, -14)] * 3),
        "coat_R":  (tb, [q(-16, 0, 14)] * 3),
    }))

    # 7. DODGE
    td = [0.0, 0.14, 0.28]
    clips.append(clip("dodge", 0.28, {
        "pelvis": (td, [q(24, 0, 0), q(32, -16, 0), q(10, 0, 0)], bounce_pelvis([-0.12, -0.18, -0.06])),
        "spine":  (td, [q(20, 0, 0), q(24, 10, 0), q(10, 0, 0)]),
        "head":   (td, [q(-28, 0, 0), q(-34, 0, 0), q(-12, 0, 0)]),
        "hair_back": (td, [q(34, 0, 0), q(56, 0, 0), q(18, 0, 0)]),
        "upper_arm_L": (td, [q(36, 0, -24), q(48, 0, -32), q(-22, 0, -16)]),
        "upper_arm_R": (td, [q(36, 0, 24), q(48, 0, 32), q(-22, 0, 16)]),
        "thigh_L": (td, [q(-38, 0, -10), q(-48, 0, -14), q(-22, 0, -8)]),
        "shin_L":  (td, [q(64, 0, 0), q(80, 0, 0), q(34, 0, 0)]),
        "thigh_R": (td, [q(16, 0, 10), q(26, 0, 14), q(8, 0, 8)]),
        "shin_R":  (td, [q(36, 0, 0), q(48, 0, 0), q(22, 0, 0)]),
        "coat_L":  (td, [q(-38, 0, -18), q(-54, 0, -26), q(-18, 0, -10)]),
        "coat_R":  (td, [q(-38, 0, 18), q(-54, 0, 26), q(-18, 0, 10)]),
    }))

    # 8. JUMP
    tj = [0.0, 0.14, 0.38, 0.60]
    clips.append(clip("jump", 0.60, {
        "pelvis": (tj, [q(14,0,0), q(-6,0,0), q(6,0,0), q(12,0,0)], bounce_pelvis([-0.14, 0.04, 0.02, -0.04])),
        "chest":  (tj, [q(14,0,0), q(-10,0,0), q(6,0,0), q(10,0,0)]),
        "head":   (tj, [q(-10,0,0), q(-14,0,0), q(6,0,0), q(10,0,0)]),
        "hair_back": (tj, [q(12,0,0), q(36,0,0), q(48,0,0), q(42,0,0)]),
        "upper_arm_L": (tj, [q(24,0,-22), q(-92,0,-38), q(-64,0,-32), q(-36,0,-28)]),
        "upper_arm_R": (tj, [q(24,0,22), q(-92,0,38), q(-64,0,32), q(-36,0,28)]),
        "thigh_L": (tj, [q(-42,0,-10), q(-28,0,-8), q(-52,0,-12), q(-36,0,-10)]),
        "shin_L":  (tj, [q(68,0,0), q(56,0,0), q(88,0,0), q(54,0,0)]),
        "thigh_R": (tj, [q(-36,0,10), q(-10,0,8), q(-32,0,12), q(-24,0,10)]),
        "shin_R":  (tj, [q(62,0,0), q(28,0,0), q(64,0,0), q(40,0,0)]),
        "coat_L":  (tj, [q(-14,0,-12), q(-48,0,-28), q(-58,0,-32), q(-42,0,-24)]),
        "coat_R":  (tj, [q(-14,0,12), q(-48,0,28), q(-58,0,32), q(-42,0,24)]),
    }))

    # 9. LANDING
    tl = [0.0, 0.11, 0.28]
    clips.append(clip("landing", 0.28, {
        "pelvis": (tl, [q(16, -6, 0), q(22, -10, 0), q(4, -12, 0)], bounce_pelvis([-0.10, -0.20, -0.03])),
        "spine":  (tl, [q(14, 0, 0), q(20, 4, 0), q(6, 6, 0)]),
        "chest":  (tl, [q(10, 8, 0), q(16, 12, 0), q(4, 14, 0)]),
        "head":   (tl, [q(-10, 0, 0), q(-16, -4, 0), q(-6, -8, 0)]),
        "hair_back": (tl, [q(34, 0, 0), q(44, 0, 0), q(6, 0, 0)]),
        "upper_arm_L": (tl, [q(-28,0,-38), q(-16,0,-44), q(-42,0,-18)]),
        "forearm_L":   (tl, [q(-48,0,8), q(-64,0,10), q(-78,0,12)]),
        "upper_arm_R": (tl, [q(-32,0,38), q(-20,0,44), q(-56,0,20)]),
        "forearm_R":   (tl, [q(-54,0,-8), q(-68,0,-10), q(-88,0,-14)]),
        "thigh_L": (tl, [q(-38,0,-12), q(-56,0,-16), q(-16,0,-7)]),
        "shin_L":  (tl, [q(64,0,0), q(92,0,0), q(24,0,0)]),
        "thigh_R": (tl, [q(-32,0,12), q(-48,0,16), q(14,0,8)]),
        "shin_R":  (tl, [q(56,0,0), q(82,0,0), q(18,0,0)]),
        "coat_L":  (tl, [q(-38,0,-22), q(-48,0,-28), q(-8,0,-6)]),
        "coat_R":  (tl, [q(-38,0,22), q(-48,0,28), q(-8,0,6)]),
    }))

    # 10. HIT_REACT
    th = [0.0, 0.12, 0.34]
    clips.append(clip("hit_react", 0.34, {
        "pelvis": (th, [q(-8, 0, 0), q(-18, 12, 0), q(4, -12, 0)], bounce_pelvis([-0.04, -0.07, -0.03])),
        "spine":  (th, [q(-14, 0, 0), q(-24, -10, 0), q(6, 6, 0)]),
        "chest":  (th, [q(-16, 0, 0), q(-28, -14, 0), q(4, 14, 0)]),
        "head":   (th, [q(-22, 0, 0), q(-34, 12, 0), q(-6, -8, 0)]),
        "hair_back": (th, [q(18, 0, 0), q(42, 0, 0), q(4, 0, 0)]),
        "upper_arm_L": (th, [q(-24,0,-38), q(14,0,-52), q(-42,0,-18)]),
        "upper_arm_R": (th, [q(-24,0,38), q(14,0,52), q(-56,0,20)]),
        "thigh_L": (th, [q(-16,0,-10), q(-26,0,-14), q(-16,0,-7)]),
        "shin_L":  (th, [q(34,0,0), q(46,0,0), q(24,0,0)]),
        "coat_L":  (th, [q(-24,0,-16), q(-38,0,-24), q(-8,0,-6)]),
        "coat_R":  (th, [q(-24,0,16), q(-38,0,24), q(-8,0,6)]),
    }))

    # 11. KNOCKBACK
    tkb = [0.0, 0.16, 0.34, 0.50]
    clips.append(clip("knockback", 0.50, {
        "pelvis": (tkb, [q(-22,0,0), q(-36,16,0), q(-24,8,0), q(4,-12,0)], bounce_pelvis([-0.04, -0.06, -0.10, -0.03])),
        "spine":  (tkb, [q(-22,0,0), q(-30,0,0), q(-16,0,0), q(6,6,0)]),
        "head":   (tkb, [q(-32,0,0), q(-42,0,0), q(-18,0,0), q(-6,-8,0)]),
        "hair_back": (tkb, [q(32,0,0), q(56,0,0), q(34,0,0), q(4,0,0)]),
        "upper_arm_L": (tkb, [q(-18,0,-58), q(24,0,-72), q(-12,0,-44), q(-42,0,-18)]),
        "upper_arm_R": (tkb, [q(-18,0,58), q(24,0,72), q(-12,0,44), q(-56,0,20)]),
        "thigh_L": (tkb, [q(-28,0,-14), q(-44,0,-18), q(-32,0,-12), q(-16,0,-7)]),
        "shin_L":  (tkb, [q(54,0,0), q(76,0,0), q(56,0,0), q(24,0,0)]),
        "coat_L":  (tkb, [q(-34,0,-24), q(-52,0,-34), q(-28,0,-20), q(-8,0,-6)]),
        "coat_R":  (tkb, [q(-34,0,24), q(-52,0,34), q(-28,0,20), q(-8,0,6)]),
    }))

    # 12. SPECIAL
    ts = [0.0, 0.22, 0.42, 0.72]
    clips.append(clip("special", 0.72, {
        "pelvis": (ts, [q(12, 34, 0), q(16, 42, 0), q(14, -22, 0), q(4, -12, 0)], bounce_pelvis([-0.08, -0.14, -0.08, -0.03])),
        "spine":  (ts, [q(14, 18, 0), q(16, 22, 0), q(18, -16, 0), q(6, 6, 0)]),
        "chest":  (ts, [q(10, 26, 0), q(12, 34, 0), q(18, -22, 0), q(4, 14, 0)]),
        "head":   (ts, [q(-12, -32, 0), q(-14, -38, 0), q(-14, 16, 0), q(-6, -8, 0)]),
        "hair_back": (ts, [q(18, 0, 0), q(32, 0, 0), q(48, 0, 0), q(6, 0, 0)]),
        "upper_arm_L": (ts, [q(18, 0, -24), q(26, 0, -18), q(-88, 12, -12), q(-42, 0, -18)]),
        "forearm_L":   (ts, [q(-104, 0, 0), q(-112, 0, 0), q(-10, 0, 0), q(-78, 0, 12)]),
        "upper_arm_R": (ts, [q(18, 0, 24), q(26, 0, 18), q(-88, -12, 12), q(-56, 0, 20)]),
        "forearm_R":   (ts, [q(-104, 0, 0), q(-112, 0, 0), q(-10, 0, 0), q(-88, 0, -14)]),
        "thigh_L": (ts, [q(-28,0,-12), q(-42,0,-16), q(-46,0,-14), q(-16,0,-7)]),
        "shin_L":  (ts, [q(48,0,0), q(74,0,0), q(68,0,0), q(24,0,0)]),
        "thigh_R": (ts, [q(22,0,12), q(28,0,16), q(32,0,14), q(14,0,8)]),
        "coat_L":  (ts, [q(-22,0,-18), q(-36,0,-26), q(-44,0,-28), q(-8,0,-6)]),
        "coat_R":  (ts, [q(-22,0,18), q(-36,0,26), q(-44,0,28), q(-8,0,6)]),
    }))

    # 13. VICTORY
    tv = [0.0, 0.35, 0.75, 1.2]
    clips.append(clip("victory", 1.2, {
        "pelvis": (tv, [q(4,-10,0), q(0,12,0), q(-4,16,0), q(-4,16,0)], bounce_pelvis([-0.03, 0.0, 0.0, 0.0])),
        "chest":  (tv, [q(2,8,0), q(-6,-10,0), q(-10,-14,0), q(-10,-14,0)]),
        "head":   (tv, [q(-4,0,0), q(-10,8,0), q(-12,12,0), q(-12,12,0)]),
        "hair_back": (tv, [q(6,0,0), q(22,0,0), q(14,0,0), q(10,0,0)]),
        "upper_arm_R": (tv, [q(-42,0,24), q(-146,0,28), q(-158,0,22), q(-156,0,22)]),
        "forearm_R":   (tv, [q(-78,0,0), q(-22,0,0), q(-12,0,0), q(-14,0,0)]),
        "upper_arm_L": (tv, [q(-30,0,-18), q(14,0,-26), q(18,0,-28), q(18,0,-28)]),
        "forearm_L":   (tv, [q(-56,0,0), q(-32,0,0), q(-28,0,0), q(-28,0,0)]),
        "thigh_L": (tv, [q(-12,0,-6), q(-6,0,-10), q(-6,0,-10), q(-6,0,-10)]),
        "shin_L":  (tv, [q(18,0,0), q(10,0,0), q(10,0,0), q(10,0,0)]),
        "thigh_R": (tv, [q(10,0,8), q(6,0,10), q(6,0,10), q(6,0,10)]),
        "shin_R":  (tv, [q(14,0,0), q(8,0,0), q(8,0,0), q(8,0,0)]),
        "coat_L":  (tv, [q(-12,0,-10), q(-26,0,-20), q(-18,0,-16), q(-14,0,-14)]),
        "coat_R":  (tv, [q(-12,0,10), q(-26,0,20), q(-18,0,16), q(-14,0,14)]),
    }))

    # 14. DEFEAT
    tdef = [0.0, 0.35, 0.72, 1.0]
    clips.append(clip("defeat", 1.0, {
        "pelvis": (tdef, [q(6,0,0), q(18,0,0), q(24,0,0), q(26,0,0)], bounce_pelvis([-0.04, -0.34, -0.52, -0.56])),
        "spine":  (tdef, [q(10,0,0), q(28,0,0), q(38,0,0), q(44,0,0)]),
        "chest":  (tdef, [q(8,0,0), q(22,0,0), q(32,0,0), q(36,0,0)]),
        "head":   (tdef, [q(14,0,0), q(28,0,0), q(38,0,0), q(42,0,0)]),
        "hair_back": (tdef, [q(12,0,0), q(26,0,0), q(16,0,0), q(12,0,0)]),
        "upper_arm_L": (tdef, [q(-18,0,-24), q(18,0,-32), q(-48,0,-24), q(-58,0,-20)]),
        "forearm_L":   (tdef, [q(-42,0,0), q(-28,0,0), q(-36,0,0), q(-26,0,0)]),
        "upper_arm_R": (tdef, [q(-18,0,24), q(18,0,32), q(-48,0,24), q(-58,0,20)]),
        "forearm_R":   (tdef, [q(-42,0,0), q(-28,0,0), q(-36,0,0), q(-26,0,0)]),
        "thigh_L": (tdef, [q(-24,0,-10), q(-78,0,-12), q(-92,0,-14), q(-96,0,-14)]),
        "shin_L":  (tdef, [q(42,0,0), q(108,0,0), q(126,0,0), q(128,0,0)]),
        "thigh_R": (tdef, [q(-12,0,10), q(-24,0,14), q(-10,0,16), q(-6,0,16)]),
        "shin_R":  (tdef, [q(24,0,0), q(88,0,0), q(116,0,0), q(122,0,0)]),
        "coat_L":  (tdef, [q(-10,0,-10), q(-22,0,-18), q(-28,0,-22), q(-28,0,-22)]),
        "coat_R":  (tdef, [q(-10,0,10), q(-22,0,18), q(-28,0,22), q(-28,0,22)]),
    }))

    return clips

# ==============================================================================
# Pack Skinned Multi-Clip GLB with Full Normal + ORM PBR Textures
# ==============================================================================

def pack_character_glb(cfg: dict, out_path: str):
    textures = build_character_textures(cfg)
    buckets = build_character_meshes(cfg)
    animations = build_15_animations()

    bin_data = bytearray()
    buffer_views = []
    accessors = []
    images = []
    gltf_textures = []
    materials = []
    primitives = []

    def add_view(raw: bytes, target: int = None) -> int:
        pad = (-len(bin_data)) % 4
        if pad:
            bin_data.extend(b"\x00" * pad)
        off = len(bin_data)
        bin_data.extend(raw)
        bv = {"buffer": 0, "byteOffset": off, "byteLength": len(raw)}
        if target is not None:
            bv["target"] = target
        buffer_views.append(bv)
        return len(buffer_views) - 1

    def add_png_tex(png_bytes: bytes, label: str) -> int:
        bv_img = add_view(png_bytes)
        img_id = len(images)
        images.append({"bufferView": bv_img, "mimeType": "image/png", "name": label})
        tex_id = len(gltf_textures)
        gltf_textures.append({"source": img_id, "sampler": 0})
        return tex_id

    # Material specs: (key, metallicFactor, roughnessFactor, doubleSided, emissive)
    mat_specs = {
        "face":  (1.00, 1.00, False, None),
        "skin":  (1.00, 1.00, False, None),
        "hair":  (1.00, 1.00, True,  None),
        "cloth": (1.00, 1.00, True,  None),
        "trim":  (1.00, 1.00, True,  None),
        "armor": (1.00, 1.00, False, None),
        "glow":  (0.15, 0.24, False, cfg["glow_emissive"]),
    }

    mat_index = {}
    for key, (met, rough, ds, em) in mat_specs.items():
        if len(buckets[key].idx) == 0:
            continue
        alb_png, nrm_png, orm_png = textures[key]
        alb_id = add_png_tex(alb_png, f"tex_{key}_albedo")
        pbr = {
            "baseColorTexture": {"index": alb_id},
            "metallicFactor": met,
            "roughnessFactor": rough,
        }
        m = {
            "name": f"mat_{key}",
            "pbrMetallicRoughness": pbr,
            "doubleSided": ds,
        }
        if nrm_png is not None:
            nrm_id = add_png_tex(nrm_png, f"tex_{key}_normal")
            m["normalTexture"] = {"index": nrm_id, "scale": 1.0}
        if orm_png is not None:
            orm_id = add_png_tex(orm_png, f"tex_{key}_orm")
            pbr["metallicRoughnessTexture"] = {"index": orm_id}
            m["occlusionTexture"] = {"index": orm_id, "strength": 0.72}
        if em is not None:
            m["emissiveFactor"] = em
        mat_index[key] = len(materials)
        materials.append(m)

    total_tris = 0
    for key, b in buckets.items():
        if len(b.idx) == 0:
            continue
        n_v = len(b.pos) // 3
        xs, ys, zs = b.pos[0::3], b.pos[1::3], b.pos[2::3]
        p_min, p_max = [min(xs), min(ys), min(zs)], [max(xs), max(ys), max(zs)]
        tangents = b.compute_tangents()

        bv_pos = add_view(struct.pack(f"<{len(b.pos)}f", *b.pos), 34962)
        bv_nrm = add_view(struct.pack(f"<{len(b.nrm)}f", *b.nrm), 34962)
        bv_tan = add_view(struct.pack(f"<{len(tangents)}f", *tangents), 34962)
        bv_uv  = add_view(struct.pack(f"<{len(b.uv)}f", *b.uv), 34962)
        bv_jnt = add_view(struct.pack(f"<{len(b.joints)}H", *b.joints), 34962)
        bv_wgt = add_view(struct.pack(f"<{len(b.weights)}f", *b.weights), 34962)
        bv_idx = add_view(struct.pack(f"<{len(b.idx)}I", *b.idx), 34963)

        acc_pos = len(accessors); accessors.append({"bufferView": bv_pos, "componentType": 5126, "count": n_v, "type": "VEC3", "min": p_min, "max": p_max})
        acc_nrm = len(accessors); accessors.append({"bufferView": bv_nrm, "componentType": 5126, "count": n_v, "type": "VEC3"})
        acc_tan = len(accessors); accessors.append({"bufferView": bv_tan, "componentType": 5126, "count": n_v, "type": "VEC4"})
        acc_uv  = len(accessors); accessors.append({"bufferView": bv_uv,  "componentType": 5126, "count": n_v, "type": "VEC2"})
        acc_jnt = len(accessors); accessors.append({"bufferView": bv_jnt, "componentType": 5123, "count": n_v, "type": "VEC4"})
        acc_wgt = len(accessors); accessors.append({"bufferView": bv_wgt, "componentType": 5126, "count": n_v, "type": "VEC4"})
        acc_idx = len(accessors); accessors.append({"bufferView": bv_idx, "componentType": 5125, "count": len(b.idx), "type": "SCALAR"})

        primitives.append({
            "attributes": {
                "POSITION": acc_pos,
                "NORMAL": acc_nrm,
                "TANGENT": acc_tan,
                "TEXCOORD_0": acc_uv,
                "JOINTS_0": acc_jnt,
                "WEIGHTS_0": acc_wgt,
            },
            "indices": acc_idx,
            "material": mat_index[key],
        })
        total_tris += len(b.idx) // 3

    joint_node_offset = 1
    nodes = [{"name": cfg["name"], "mesh": 0, "skin": 0, "children": [joint_node_offset]}]
    children_map = {i: [] for i in range(len(BONES))}
    for i, (_, parent, _) in enumerate(BONES):
        if parent >= 0:
            children_map[parent].append(joint_node_offset + i)
    for i, (bname, _, (lx, ly, lz)) in enumerate(BONES):
        node = {"name": bname, "translation": [lx, ly, lz]}
        if children_map[i]:
            node["children"] = children_map[i]
        nodes.append(node)

    ibm_floats = []
    for wx, wy, wz in BONE_WORLD:
        ibm_floats.extend(mat4_translate(-wx, -wy, -wz))
    bv_ibm = add_view(struct.pack(f"<{len(ibm_floats)}f", *ibm_floats))
    acc_ibm = len(accessors)
    accessors.append({"bufferView": bv_ibm, "componentType": 5126, "count": len(BONES), "type": "MAT4"})

    gltf_anims = []
    for anim in animations:
        channels = []
        samplers = []
        for bone_name, track_tuple in anim["tracks"].items():
            times = track_tuple[0]
            rots = track_tuple[1]
            bv_t = add_view(struct.pack(f"<{len(times)}f", *times))
            acc_t = len(accessors)
            accessors.append({"bufferView": bv_t, "componentType": 5126, "count": len(times), "type": "SCALAR", "min": [min(times)], "max": [max(times)]})

            flat_r = [c for q4 in rots for c in q4]
            bv_r = add_view(struct.pack(f"<{len(flat_r)}f", *flat_r))
            acc_r = len(accessors)
            accessors.append({"bufferView": bv_r, "componentType": 5126, "count": len(rots), "type": "VEC4"})

            target_node = joint_node_offset + BONE_INDEX[bone_name]
            smp_r = len(samplers)
            samplers.append({"input": acc_t, "interpolation": "LINEAR", "output": acc_r})
            channels.append({"sampler": smp_r, "target": {"node": target_node, "path": "rotation"}})

            if len(track_tuple) >= 3:
                trans = track_tuple[2]
                flat_tr = [c for p3 in trans for c in p3]
                bv_tr = add_view(struct.pack(f"<{len(flat_tr)}f", *flat_tr))
                acc_tr = len(accessors)
                accessors.append({"bufferView": bv_tr, "componentType": 5126, "count": len(trans), "type": "VEC3"})
                smp_tr = len(samplers)
                samplers.append({"input": acc_t, "interpolation": "LINEAR", "output": acc_tr})
                channels.append({"sampler": smp_tr, "target": {"node": target_node, "path": "translation"}})

        gltf_anims.append({"name": anim["name"], "channels": channels, "samplers": samplers})

    gltf = {
        "asset": {"version": "2.0", "generator": "AnimeLegends Sculpted PBR Fighter Generator"},
        "scene": 0,
        "scenes": [{"name": cfg["name"], "nodes": [0]}],
        "nodes": nodes,
        "meshes": [{"name": f"{cfg['name']}Mesh", "primitives": primitives}],
        "skins": [{"inverseBindMatrices": acc_ibm, "skeleton": joint_node_offset, "joints": [joint_node_offset + i for i in range(len(BONES))]}],
        "samplers": [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}],
        "images": images,
        "textures": gltf_textures,
        "materials": materials,
        "accessors": accessors,
        "bufferViews": buffer_views,
        "buffers": [{"byteLength": len(bin_data)}],
        "animations": gltf_anims,
    }

    write_glb_file(gltf, bin_data, out_path)
    print(f"Generated {out_path}: {os.path.getsize(out_path)/1024:.1f} KB, {total_tris:,} tris, {len(BONES)} bones, {len(gltf_anims)} clips, {len(images)} PBR textures")

def write_glb_file(gltf: dict, bin_data: bytearray, out_path: str):
    jbytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    jpad = (-len(jbytes)) % 4
    if jpad: jbytes += b" " * jpad
    bpad = (-len(bin_data)) % 4
    if bpad: bin_data.extend(b"\x00" * bpad)
    tlen = 12 + 8 + len(jbytes) + 8 + len(bin_data)
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, tlen))
        f.write(struct.pack("<II", len(jbytes), 0x4E4F534A))
        f.write(jbytes)
        f.write(struct.pack("<II", len(bin_data), 0x004E4942))
        f.write(bin_data)

# ==============================================================================
# Showcase Studio Pedestal + 3D World-Space Combat VFX Props (`props/*.glb`)
# ==============================================================================

def pack_static_prop_glb(name: str, buckets_with_mats: list, out_path: str):
    """
    Packs a static multi-material GLB prop.
    buckets_with_mats: list of (SkinnedBucket, material_dict, optional_png_tuple)
    """
    bin_data = bytearray()
    buffer_views = []
    accessors = []
    images = []
    gltf_textures = []
    materials = []
    primitives = []

    def add_view(raw: bytes, target: int = None) -> int:
        pad = (-len(bin_data)) % 4
        if pad:
            bin_data.extend(b"\x00" * pad)
        off = len(bin_data)
        bin_data.extend(raw)
        bv = {"buffer": 0, "byteOffset": off, "byteLength": len(raw)}
        if target is not None:
            bv["target"] = target
        buffer_views.append(bv)
        return len(buffer_views) - 1

    for bucket, mat_dict, tex_pngs in buckets_with_mats:
        if len(bucket.idx) == 0:
            continue
        mat = dict(mat_dict)
        if tex_pngs is not None:
            alb_png, nrm_png, orm_png = tex_pngs
            if alb_png is not None:
                bv = add_view(alb_png)
                img_id = len(images); images.append({"bufferView": bv, "mimeType": "image/png"})
                tx_id = len(gltf_textures); gltf_textures.append({"source": img_id, "sampler": 0})
                mat["pbrMetallicRoughness"]["baseColorTexture"] = {"index": tx_id}
            if nrm_png is not None:
                bv = add_view(nrm_png)
                img_id = len(images); images.append({"bufferView": bv, "mimeType": "image/png"})
                tx_id = len(gltf_textures); gltf_textures.append({"source": img_id, "sampler": 0})
                mat["normalTexture"] = {"index": tx_id, "scale": 1.0}
            if orm_png is not None:
                bv = add_view(orm_png)
                img_id = len(images); images.append({"bufferView": bv, "mimeType": "image/png"})
                tx_id = len(gltf_textures); gltf_textures.append({"source": img_id, "sampler": 0})
                mat["pbrMetallicRoughness"]["metallicRoughnessTexture"] = {"index": tx_id}
                mat["occlusionTexture"] = {"index": tx_id, "strength": 0.7}

        mat_id = len(materials)
        materials.append(mat)

        n_v = len(bucket.pos) // 3
        xs, ys, zs = bucket.pos[0::3], bucket.pos[1::3], bucket.pos[2::3]
        p_min, p_max = [min(xs), min(ys), min(zs)], [max(xs), max(ys), max(zs)]
        tangents = bucket.compute_tangents()

        bv_pos = add_view(struct.pack(f"<{len(bucket.pos)}f", *bucket.pos), 34962)
        bv_nrm = add_view(struct.pack(f"<{len(bucket.nrm)}f", *bucket.nrm), 34962)
        bv_tan = add_view(struct.pack(f"<{len(tangents)}f", *tangents), 34962)
        bv_uv  = add_view(struct.pack(f"<{len(bucket.uv)}f", *bucket.uv), 34962)
        bv_idx = add_view(struct.pack(f"<{len(bucket.idx)}I", *bucket.idx), 34963)

        acc_pos = len(accessors); accessors.append({"bufferView": bv_pos, "componentType": 5126, "count": n_v, "type": "VEC3", "min": p_min, "max": p_max})
        acc_nrm = len(accessors); accessors.append({"bufferView": bv_nrm, "componentType": 5126, "count": n_v, "type": "VEC3"})
        acc_tan = len(accessors); accessors.append({"bufferView": bv_tan, "componentType": 5126, "count": n_v, "type": "VEC4"})
        acc_uv  = len(accessors); accessors.append({"bufferView": bv_uv,  "componentType": 5126, "count": n_v, "type": "VEC2"})
        acc_idx = len(accessors); accessors.append({"bufferView": bv_idx, "componentType": 5125, "count": len(bucket.idx), "type": "SCALAR"})

        primitives.append({
            "attributes": {
                "POSITION": acc_pos,
                "NORMAL": acc_nrm,
                "TANGENT": acc_tan,
                "TEXCOORD_0": acc_uv,
            },
            "indices": acc_idx,
            "material": mat_id,
        })

    gltf = {
        "asset": {"version": "2.0", "generator": "AnimeLegends Prop Generator"},
        "scene": 0,
        "scenes": [{"name": name, "nodes": [0]}],
        "nodes": [{"name": name, "mesh": 0}],
        "meshes": [{"name": f"{name}Mesh", "primitives": primitives}],
        "samplers": [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}],
        "images": images,
        "textures": gltf_textures,
        "materials": materials,
        "accessors": accessors,
        "bufferViews": buffer_views,
        "buffers": [{"byteLength": len(bin_data)}],
    }
    write_glb_file(gltf, bin_data, out_path)

def generate_props():
    # 1. Studio Pedestal (obsidian basalt + gold trim ring + glowing cyan rune rim)
    stone_b = SkinnedBucket("stone")
    stone_b.add_lofted_tube([
        {"pos": (0.0, -0.16, 0.0), "rx": 1.15, "rz": 1.15, "v": 0.0, "j4": (0,0,0,0), "w4": (1,0,0,0)},
        {"pos": (0.0, -0.05, 0.0), "rx": 1.04, "rz": 1.04, "v": 0.45, "j4": (0,0,0,0), "w4": (1,0,0,0)},
        {"pos": (0.0, -0.002, 0.0), "rx": 0.92, "rz": 0.92, "v": 0.95, "j4": (0,0,0,0), "w4": (1,0,0,0)},
    ], segs=48, cap_top=True, cap_bot=True)

    ring_b = SkinnedBucket("gold_trim")
    ring_b.add_lofted_tube([
        {"pos": (0.0, -0.052, 0.0), "rx": 1.06, "rz": 1.06, "v": 0.1, "j4": (0,0,0,0), "w4": (1,0,0,0)},
        {"pos": (0.0, -0.036, 0.0), "rx": 1.08, "rz": 1.08, "v": 0.5, "j4": (0,0,0,0), "w4": (1,0,0,0)},
        {"pos": (0.0, -0.022, 0.0), "rx": 1.02, "rz": 1.02, "v": 0.9, "j4": (0,0,0,0), "w4": (1,0,0,0)},
    ], segs=48, cap_top=False, cap_bot=False)

    glow_b = SkinnedBucket("rune_glow")
    glow_b.add_lofted_tube([
        {"pos": (0.0, -0.015, 0.0), "rx": 0.94, "rz": 0.94, "v": 0.1, "j4": (0,0,0,0), "w4": (1,0,0,0)},
        {"pos": (0.0, -0.001, 0.0), "rx": 0.945, "rz": 0.945, "v": 0.9, "j4": (0,0,0,0), "w4": (1,0,0,0)},
    ], segs=48, cap_top=False, cap_bot=False)

    def stone_fn(u, v):
        n = fbm(u, v, 12, 3, 99)
        ring_line = abs(math.sin(u * math.pi * 16.0))
        c = 0.10 + n * 0.08
        return (c * 0.95, c * 1.0, c * 1.15, 0.45 + n * 0.30, 0.34 + n * 0.20, 0.18 + ring_line * 0.12, 0.92)
    stone_tex = bake_pbr_map_set(256, 256, stone_fn, normal_strength=2.8)

    pack_static_prop_glb("StudioPedestal", [
        (stone_b, {"name": "mat_stone", "pbrMetallicRoughness": {"metallicFactor": 1.0, "roughnessFactor": 1.0}}, stone_tex),
        (ring_b, {"name": "mat_gold", "pbrMetallicRoughness": {"baseColorFactor": [0.88, 0.68, 0.28, 1.0], "metallicFactor": 0.90, "roughnessFactor": 0.24}}, None),
        (glow_b, {"name": "mat_rune", "pbrMetallicRoughness": {"baseColorFactor": [0.16, 0.88, 1.0, 1.0], "metallicFactor": 0.1, "roughnessFactor": 0.2}, "emissiveFactor": [0.15, 0.82, 1.0]}, None),
    ], "app/src/main/assets/props/studio_pedestal.glb")

    # 2. 3D Crescent Slash Arc (`props/vfx_slash.glb`)
    slash_b = SkinnedBucket("slash")
    segs = 28
    top_v, bot_v = [], []
    for i in range(segs + 1):
        t = i / segs
        ang = lerp(-1.25, 1.25, t)
        envelope = math.sin(t * math.pi)
        r_out = 1.05 + 0.18 * envelope
        r_in = 1.02 - 0.36 * envelope
        ca, sa = math.cos(ang), math.sin(ang)
        top_v.append(slash_b.add_vertex((sa * r_out, 0.04 * envelope, ca * r_out), (0, 1, 0), (t, 0.0)))
        bot_v.append(slash_b.add_vertex((sa * r_in, -0.02 * envelope, ca * r_in), (0, 1, 0), (t, 1.0)))
    for i in range(segs):
        slash_b.add_quad_idx(bot_v[i], top_v[i], top_v[i + 1], bot_v[i + 1])
    pack_static_prop_glb("VfxSlash", [
        (slash_b, {"name": "mat_slash", "pbrMetallicRoughness": {"baseColorFactor": [1.0, 0.88, 0.45, 0.82], "metallicFactor": 0.0, "roughnessFactor": 0.25}, "emissiveFactor": [1.0, 0.72, 0.22], "alphaMode": "BLEND", "doubleSided": True}, None)
    ], "app/src/main/assets/props/vfx_slash.glb")

    # 3. 3D Ground Shockwave Ring (`props/vfx_ring.glb`)
    ring_vfx = SkinnedBucket("ring")
    segs = 36
    outer, inner = [], []
    for i in range(segs + 1):
        ang = (i / segs) * 2.0 * math.pi
        ca, sa = math.cos(ang), math.sin(ang)
        outer.append(ring_vfx.add_vertex((ca * 1.0, 0.06, sa * 1.0), (0, 1, 0), (i / segs, 0.0)))
        inner.append(ring_vfx.add_vertex((ca * 0.72, 0.03, sa * 0.72), (0, 1, 0), (i / segs, 1.0)))
    for i in range(segs):
        ring_vfx.add_quad_idx(inner[i], outer[i], outer[i + 1], inner[i + 1])
    pack_static_prop_glb("VfxRing", [
        (ring_vfx, {"name": "mat_ring", "pbrMetallicRoughness": {"baseColorFactor": [0.35, 0.90, 1.0, 0.78], "metallicFactor": 0.0, "roughnessFactor": 0.2}, "emissiveFactor": [0.25, 0.85, 1.0], "alphaMode": "BLEND", "doubleSided": True}, None)
    ], "app/src/main/assets/props/vfx_ring.glb")

    # 4. 3D Faceted Energy Shield Dome (`props/vfx_shield.glb`)
    shield_b = SkinnedBucket("shield")
    shield_b.add_rounded_shell(0.0, 1.0, 0.0, 1.65, 2.05, 1.65, (0, 0, 0, 0), p_exp=1.0, nu=12, nv=8)
    pack_static_prop_glb("VfxShield", [
        (shield_b, {"name": "mat_shield", "pbrMetallicRoughness": {"baseColorFactor": [0.20, 0.88, 1.0, 0.24], "metallicFactor": 0.1, "roughnessFactor": 0.12}, "emissiveFactor": [0.12, 0.68, 0.92], "alphaMode": "BLEND", "doubleSided": True}, None)
    ], "app/src/main/assets/props/vfx_shield.glb")

    # 5. 3D Charge Aura Vortex (`props/vfx_aura.glb`)
    aura_b = SkinnedBucket("aura")
    aura_b.add_lofted_tube([
        {"pos": (0.0, 0.04, 0.0), "rx": 0.68, "rz": 0.68, "v": 0.0, "j4": (0,0,0,0), "w4": (1,0,0,0)},
        {"pos": (0.0, 0.65, 0.0), "rx": 0.56, "rz": 0.56, "y_wave": 0.08, "v": 0.45, "j4": (0,0,0,0), "w4": (1,0,0,0)},
        {"pos": (0.0, 1.45, 0.0), "rx": 0.72, "rz": 0.72, "y_wave": 0.12, "v": 0.95, "j4": (0,0,0,0), "w4": (1,0,0,0)},
    ], segs=24, cap_top=False, cap_bot=False)
    pack_static_prop_glb("VfxAura", [
        (aura_b, {"name": "mat_aura", "pbrMetallicRoughness": {"baseColorFactor": [1.0, 0.68, 0.22, 0.36], "metallicFactor": 0.0, "roughnessFactor": 0.2}, "emissiveFactor": [1.0, 0.56, 0.14], "alphaMode": "BLEND", "doubleSided": True}, None)
    ], "app/src/main/assets/props/vfx_aura.glb")
    print("Generated showcase pedestal & 4 combat 3D VFX props in app/src/main/assets/props/")

# ==============================================================================
# 3 Iconic Anime Fighter Specifications
# ==============================================================================

FIGHTERS = [
    {
        "name": "KairoFlameWarrior",
        "out": "app/src/main/assets/models/kairo_flame_warrior.glb",
        "outfit_style": "brawler_hoodie",
        "hair_style": "spiky_flame",
        "open_chest": True,
        "bare_arms": False,
        "chest_tattoo": True,
        "skin_rgb": (0.94, 0.77, 0.66),
        "eye_rgb": (0.98, 0.42, 0.16),
        "eye_dark": (0.48, 0.08, 0.06),
        "hair_base": (0.10, 0.09, 0.11),
        "hair_tip": (0.76, 0.16, 0.14),
        "cloth_a": (0.12, 0.11, 0.14),
        "cloth_b": (0.74, 0.13, 0.14),
        "trim_rgb": (0.88, 0.78, 0.56),
        "armor_rgb": (0.68, 0.16, 0.16),
        "glow_rgb": (1.00, 0.44, 0.12),
        "glow_emissive": [0.95, 0.34, 0.08],
    },
    {
        "name": "RyujinStormWarrior",
        "out": "app/src/main/assets/models/ryujin_storm_warrior.glb",
        "outfit_style": "tactical_longcoat",
        "hair_style": "layered_side",
        "open_chest": False,
        "bare_arms": True,
        "chest_tattoo": False,
        "skin_rgb": (0.95, 0.80, 0.72),
        "eye_rgb": (0.24, 0.82, 0.98),
        "eye_dark": (0.06, 0.24, 0.48),
        "hair_base": (0.10, 0.13, 0.20),
        "hair_tip": (0.40, 0.74, 0.92),
        "cloth_a": (0.11, 0.16, 0.28),
        "cloth_b": (0.24, 0.42, 0.62),
        "trim_rgb": (0.84, 0.88, 0.94),
        "armor_rgb": (0.34, 0.40, 0.48),
        "glow_rgb": (0.22, 0.88, 1.00),
        "glow_emissive": [0.16, 0.78, 1.00],
    },
    {
        "name": "SorenSovereignVanguard",
        "out": "app/src/main/assets/models/soren_vanguard.glb",
        "outfit_style": "sovereign_coat",
        "hair_style": "royal_swept",
        "open_chest": False,
        "bare_arms": False,
        "chest_tattoo": False,
        "skin_rgb": (0.95, 0.80, 0.70),
        "eye_rgb": (0.98, 0.74, 0.24),
        "eye_dark": (0.42, 0.22, 0.06),
        "hair_base": (0.78, 0.56, 0.28),
        "hair_tip": (0.96, 0.78, 0.44),
        "cloth_a": (0.10, 0.34, 0.44),
        "cloth_b": (0.16, 0.52, 0.62),
        "trim_rgb": (0.94, 0.88, 0.78),
        "armor_rgb": (0.84, 0.66, 0.28),
        "glow_rgb": (0.36, 0.94, 0.82),
        "glow_emissive": [0.22, 0.82, 0.72],
    },
]

def main():
    for cfg in FIGHTERS:
        pack_character_glb(cfg, cfg["out"])
    generate_props()

if __name__ == "__main__":
    main()

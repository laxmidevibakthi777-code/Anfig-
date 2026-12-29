#!/usr/bin/env python3
"""
Generates a richly sculpted, AAA anime-inspired 3D multiplayer battle arena
("Sakura Sky Citadel") as a self-contained glTF 2.0 binary (.glb) with embedded
PBR Albedo + Tangent-Space Normal + ORM (AO/Roughness/Metallic) PNG textures
and computed MikkTSpace-compatible TANGENT attributes.

Gameplay Parity:
  All walkable zones, arched bridges, staircases, spawn plazas, and obstacle
  colliders match ArenaWorld.kt and server/src/arenaWorldSim.js 1:1.

Pure Python 3 standard library (no numpy/PIL required).
Output: app/src/main/assets/environments/ancient_sky_temple.glb
"""

import json
import math
import os
import random
import struct
import zlib

# ==============================================================================
# Minimal Pure-Python PNG Encoder & Procedural Noise Helpers
# ==============================================================================

def _png_chunk(chunk_type: bytes, data: bytes) -> bytes:
    c = chunk_type + data
    return struct.pack(">I", len(data)) + c + struct.pack(">I", zlib.crc32(c) & 0xFFFFFFFF)

def encode_png_rgba(width: int, height: int, pixels: bytearray) -> bytes:
    raw = bytearray()
    stride = width * 4
    for y in range(height):
        raw.append(0)
        start = y * stride
        raw.extend(pixels[start:start + stride])
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    idat = zlib.compress(bytes(raw), level=6)
    return b"\x89PNG\r\n\x1a\n" + _png_chunk(b"IHDR", ihdr) + _png_chunk(b"IDAT", idat) + _png_chunk(b"IEND", b"")

def _clamp(v: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return lo if v < lo else (hi if v > hi else v)

def _lerp(a: float, b: float, t: float) -> float:
    return a + (b - a) * t

def _smooth(t: float) -> float:
    t = _clamp(t)
    return t * t * (3.0 - 2.0 * t)

def _hash2(ix: int, iy: int, seed: int = 0) -> float:
    n = (ix * 374761393 + iy * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0

def _vnoise(x: float, y: float, period: int = 16, seed: int = 0) -> float:
    ix = int(math.floor(x))
    iy = int(math.floor(y))
    fx = x - ix
    fy = y - iy
    u = _smooth(fx)
    v = _smooth(fy)
    x0 = ix % period
    x1 = (ix + 1) % period
    y0 = iy % period
    y1 = (iy + 1) % period
    n00 = _hash2(x0, y0, seed)
    n10 = _hash2(x1, y0, seed)
    n01 = _hash2(x0, y1, seed)
    n11 = _hash2(x1, y1, seed)
    return _lerp(_lerp(n00, n10, u), _lerp(n01, n11, u), v)

def _fbm(u: float, v: float, base_freq: int = 4, octaves: int = 3, seed: int = 0) -> float:
    total = 0.0
    amp = 0.5
    norm = 0.0
    freq = base_freq
    for o in range(octaves):
        total += amp * _vnoise(u * freq, v * freq, period=freq, seed=seed + o * 17)
        norm += amp
        amp *= 0.5
        freq *= 2
    return total / norm if norm else 0.5

def make_albedo_png(w: int, h: int, fn) -> bytes:
    buf = bytearray(w * h * 4)
    idx = 0
    inv_w, inv_h = 1.0 / w, 1.0 / h
    for y in range(h):
        v = (y + 0.5) * inv_h
        for x in range(w):
            u = (x + 0.5) * inv_w
            r, g, b, a = fn(u, v)
            buf[idx] = int(_clamp(r) * 255)
            buf[idx + 1] = int(_clamp(g) * 255)
            buf[idx + 2] = int(_clamp(b) * 255)
            buf[idx + 3] = int(_clamp(a) * 255)
            idx += 4
    return encode_png_rgba(w, h, buf)

def bake_pbr_tex_set(w: int, h: int, fn, norm_strength: float = 2.6):
    """
    Single-pass PBR texture baker:
      fn(u, v) -> (r, g, b, a, height, rough, metal, ao)
    Returns (albedo_png, normal_png, orm_png).
    """
    albedo = bytearray(w * h * 4)
    orm = bytearray(w * h * 4)
    heights = [0.5] * (w * h)
    inv_w, inv_h = 1.0 / w, 1.0 / h
    idx = 0
    p = 0
    for y in range(h):
        v = (y + 0.5) * inv_h
        for x in range(w):
            u = (x + 0.5) * inv_w
            r, g, b, a, ht, rough, metal, ao = fn(u, v)
            albedo[idx] = int(_clamp(r) * 255)
            albedo[idx + 1] = int(_clamp(g) * 255)
            albedo[idx + 2] = int(_clamp(b) * 255)
            albedo[idx + 3] = int(_clamp(a) * 255)
            # glTF ORM packing: R=AO, G=Roughness, B=Metallic
            orm[idx] = int(_clamp(ao) * 255)
            orm[idx + 1] = int(_clamp(rough) * 255)
            orm[idx + 2] = int(_clamp(metal) * 255)
            orm[idx + 3] = 255
            heights[p] = ht
            idx += 4
            p += 1

    nrm = bytearray(w * h * 4)
    idx = 0
    for y in range(h):
        ym = (y - 1) % h
        yp = (y + 1) % h
        for x in range(w):
            xm = (x - 1) % w
            xp = (x + 1) % w
            dx = (heights[y * w + xp] - heights[y * w + xm]) * norm_strength
            dy = (heights[yp * w + x] - heights[ym * w + x]) * norm_strength
            nx = -dx
            ny = -dy
            nz = 1.0
            inv_len = 1.0 / math.sqrt(nx * nx + ny * ny + nz * nz)
            nrm[idx] = int((nx * inv_len * 0.5 + 0.5) * 255)
            nrm[idx + 1] = int((ny * inv_len * 0.5 + 0.5) * 255)
            nrm[idx + 2] = int((nz * inv_len * 0.5 + 0.5) * 255)
            nrm[idx + 3] = 255
            idx += 4

    return (
        encode_png_rgba(w, h, albedo),
        encode_png_rgba(w, h, nrm),
        encode_png_rgba(w, h, orm),
    )

# ==============================================================================
# Rich Procedural Anime PBR Texture Suite (Albedo + Normal + ORM)
# ==============================================================================

def build_textures() -> dict:
    tex = {}

    # 1. Warm carved limestone flagstone plaza with mossy grout & relief normals
    def flagstone(u, v):
        n = _fbm(u, v, 4, 3, 1)
        fine = _fbm(u, v, 16, 2, 11)
        tiles = 4.0
        row = int(v * tiles)
        u_shift = u * tiles + (0.5 if row % 2 else 0.0)
        su = u_shift % 1.0
        sv = (v * tiles) % 1.0
        jitter = (_hash2(int(u_shift) % 4, row % 4, 21) - 0.5) * 0.08
        edge = min(su, 1.0 - su, sv, 1.0 - sv)
        grout = edge < 0.042
        crack = abs(_fbm(u + 0.13, v + 0.37, 8, 2, 31) - 0.5) < 0.013
        if grout:
            moss = _smooth((n - 0.42) * 4.5)
            r = _lerp(0.24, 0.22, moss)
            g = _lerp(0.23, 0.42, moss)
            b = _lerp(0.20, 0.18, moss)
            return (r, g, b, 1.0, 0.15 + fine * 0.10, 0.94, 0.0, 0.55)
        elif crack:
            return (0.30, 0.27, 0.23, 1.0, 0.25, 0.92, 0.0, 0.65)
        else:
            bevel = _smooth(edge / 0.11)
            base = 0.72 + jitter + (n - 0.5) * 0.16 + (fine - 0.5) * 0.08
            r = base * 1.05 * (0.86 + 0.14 * bevel)
            g = base * 0.97 * (0.86 + 0.14 * bevel)
            b = base * 0.85 * (0.86 + 0.14 * bevel)
            ht = 0.60 + 0.28 * bevel + (fine - 0.5) * 0.14
            rough = _clamp(0.76 - bevel * 0.10 + (fine - 0.5) * 0.12, 0.45, 0.95)
            if fine > 0.79 and n > 0.60:
                r, g, b = 0.97, 0.74, 0.80
                rough = 0.65
            return (r, g, b, 1.0, ht, rough, 0.0, 0.86 + 0.14 * bevel)
    tex["flagstone"] = bake_pbr_tex_set(256, 256, flagstone, norm_strength=2.8)

    # 2. Central ornate tournament medallion (512x512 crisp inlay & gold filigree)
    def medallion(u, v):
        dx = (u - 0.5) * 2.0
        dy = (v - 0.5) * 2.0
        rad = math.sqrt(dx * dx + dy * dy)
        ang = math.atan2(dy, dx)
        n = _fbm(u, v, 8, 2, 43)
        fine = _fbm(u, v, 24, 2, 47)
        if rad > 0.97:
            return (0.24, 0.40, 0.36, 1.0, 0.35, 0.82, 0.0, 0.78)
        if 0.86 < rad <= 0.97:
            vein = math.sin((u * 8.0 + v * 6.0) * math.pi + n * 3.0) * 0.5 + 0.5
            return (0.14 + vein * 0.06, 0.48 + vein * 0.12, 0.44 + vein * 0.10, 1.0, 0.72 + vein * 0.08, 0.32, 0.05, 0.95)
        if 0.80 < rad <= 0.86 or 0.50 < rad <= 0.55 or 0.18 < rad <= 0.22:
            shine = 0.88 + 0.12 * math.sin(ang * 16.0)
            return (0.95 * shine, 0.78 * shine, 0.30 * shine, 1.0, 0.92, 0.22, 0.92, 1.0)
        spoke = abs(math.sin(ang * 4.0))
        if 0.22 < rad < 0.80 and spoke < 0.050:
            return (0.94, 0.76, 0.30, 1.0, 0.88, 0.24, 0.90, 0.98)
        if 0.62 < rad <= 0.72:
            rune = math.sin(ang * 16.0)
            if rune > 0.22:
                return (0.96, 0.80, 0.34, 1.0, 0.85, 0.26, 0.85, 0.96)
            return (0.18, 0.22, 0.28, 1.0, 0.42, 0.58, 0.10, 0.76)
        if rad <= 0.50:
            side = dx + 0.18 * math.sin(dy * math.pi * 1.8)
            glow = 1.0 - _smooth(rad / 0.50) * 0.25
            if side < 0.0:
                r, g, b = 0.90 * glow, 0.32 * glow, 0.22 * glow
            else:
                r, g, b = 0.18 * glow, 0.70 * glow, 0.94 * glow
            if rad <= 0.18:
                r, g, b = 0.98, 0.92, 0.74
            return (r, g, b, 1.0, 0.75 + (fine - 0.5) * 0.06, 0.28, 0.22, 0.96)
        petal = math.cos(ang * 8.0)
        if 0.50 < rad < 0.80 and petal > 0.64:
            return (0.94, 0.66, 0.74, 1.0, 0.70, 0.44, 0.10, 0.94)
        base = 0.58 + (n - 0.5) * 0.14
        return (base * 0.82, base * 0.82, base * 0.86, 1.0, 0.52 + (fine - 0.5) * 0.12, 0.66, 0.04, 0.88)
    tex["medallion"] = bake_pbr_tex_set(512, 512, medallion, norm_strength=2.4)

    # 3. Lush anime meadow grass & moss terrain
    def grass(u, v):
        n = _fbm(u, v, 4, 3, 5)
        blade = _fbm(u * 1.8, v * 0.9, 16, 2, 19)
        flower = _hash2(int(u * 36), int(v * 36), 77)
        r = _lerp(0.13, 0.30, n) + (blade - 0.5) * 0.08
        g = _lerp(0.40, 0.66, n) + (blade - 0.5) * 0.10
        b = _lerp(0.13, 0.22, n)
        if flower > 0.974:
            r, g, b = 0.98, 0.86, 0.32
        elif flower > 0.952 and n > 0.50:
            r, g, b = 0.98, 0.72, 0.82
        return (r, g, b, 1.0, 0.45 + blade * 0.45, 0.86 - n * 0.08, 0.0, 0.75 + n * 0.22)
    tex["grass"] = bake_pbr_tex_set(256, 256, grass, norm_strength=2.6)

    # 4. Stratified alpine cliff basalt/granite with deep fissures & moss
    def cliff(u, v):
        strata = math.sin(v * math.pi * 12.0 + _fbm(u, v, 4, 2, 61) * 4.8) * 0.5 + 0.5
        n = _fbm(u, v, 8, 3, 67)
        crag = _fbm(u, v, 24, 2, 71)
        base = 0.30 + strata * 0.18 + (n - 0.5) * 0.18
        r, g, b = base * 1.04, base * 1.00, base * 0.95
        ht = strata * 0.45 + n * 0.35 + crag * 0.20
        rough = 0.88
        if n > 0.63:
            moss = _smooth((n - 0.63) * 5.0)
            r = _lerp(r, 0.20, moss)
            g = _lerp(g, 0.44, moss)
            b = _lerp(b, 0.18, moss)
            rough = _lerp(0.88, 0.92, moss)
        return (r, g, b, 1.0, ht, rough, 0.0, 0.65 + strata * 0.32)
    tex["cliff"] = bake_pbr_tex_set(256, 256, cliff, norm_strength=4.2)

    # 5. Cobblestone pathway & packed warm earth
    def cobble(u, v):
        n = _fbm(u, v, 8, 3, 83)
        tu = (u * 6.0) % 1.0
        tv = (v * 6.0) % 1.0
        dist = math.sqrt((tu - 0.5) ** 2 + (tv - 0.5) ** 2)
        if dist < 0.39 + (n - 0.5) * 0.09:
            dome = _smooth(1.0 - dist / 0.42)
            tone = 0.60 + (n - 0.5) * 0.18 + dome * 0.12
            return (tone * 1.06, tone * 0.96, tone * 0.84, 1.0, 0.45 + dome * 0.50, 0.70 - dome * 0.10, 0.0, 0.82 + dome * 0.18)
        return (0.34 + n * 0.08, 0.31 + n * 0.08, 0.24 + n * 0.05, 1.0, 0.15, 0.95, 0.0, 0.55)
    tex["cobble"] = bake_pbr_tex_set(256, 256, cobble, norm_strength=3.6)

    # 6. Lacquered vermilion-red wood & gold trim
    def vermilion(u, v):
        grain = math.sin(v * 64.0 + _fbm(u, v, 4, 2, 91) * 6.0) * 0.05
        n = _fbm(u, v, 8, 2, 97)
        if v < 0.08 or v > 0.92:
            return (0.92, 0.74, 0.28, 1.0, 0.88, 0.24, 0.85, 0.98)
        r = 0.72 + grain + (n - 0.5) * 0.08
        g = 0.14 + grain * 0.4
        b = 0.11 + grain * 0.3
        return (r, g, b, 1.0, 0.55 + grain * 2.0, 0.34, 0.04, 0.94)
    tex["vermilion"] = bake_pbr_tex_set(128, 128, vermilion, norm_strength=1.8)

    # 7. Dedicated dark fissured sakura/cedar tree bark (replaces grey granite trunks!)
    def wood_bark(u, v):
        furrow = math.sin(u * math.pi * 24.0 + _fbm(u, v, 4, 2, 101) * 5.0) * 0.5 + 0.5
        knot = _fbm(u * 2.0, v * 0.7, 8, 3, 103)
        base = 0.18 + furrow * 0.16 + (knot - 0.5) * 0.10
        r = base * 1.18
        g = base * 0.86
        b = base * 0.68
        # Subtle green moss near lower roots / knots
        if knot > 0.68 and furrow < 0.45:
            moss = _smooth((knot - 0.68) * 4.5)
            r = _lerp(r, 0.18, moss)
            g = _lerp(g, 0.34, moss)
            b = _lerp(b, 0.14, moss)
        return (r, g, b, 1.0, furrow * 0.65 + knot * 0.35, 0.88, 0.0, 0.65 + furrow * 0.32)
    tex["wood_bark"] = bake_pbr_tex_set(256, 256, wood_bark, norm_strength=4.0)

    # 8. Fluted ceramic Japanese kawara roof tiles
    def roof(u, v):
        rib = math.sin(u * math.pi * 24.0) * 0.5 + 0.5
        row = (v * 10.0) % 1.0
        lip = 1.0 if row < 0.13 else 0.0
        n = _fbm(u, v, 8, 2, 107)
        shade = 0.72 + 0.28 * rib - 0.14 * lip + (n - 0.5) * 0.08
        ht = rib * 0.68 + (1.0 - lip) * 0.28
        return (0.14 * shade, 0.30 * shade, 0.37 * shade, 1.0, ht, 0.36, 0.14, 0.78 + rib * 0.22)
    tex["roof"] = bake_pbr_tex_set(256, 256, roof, norm_strength=3.4)

    # 9. Crystal turquoise alpine water with glossy wave normal map (for HDR IBL + SSR!)
    def water(u, v):
        w1 = math.sin((u * 10.0 + v * 6.0) * math.pi + _fbm(u, v, 4, 2, 113) * 3.8)
        w2 = math.sin((u * 8.0 - v * 12.0) * math.pi + _fbm(u + 0.3, v + 0.2, 4, 2, 127) * 3.8)
        ripple = _fbm(u, v, 16, 2, 131)
        caustic = _smooth((w1 * w2 + 0.35) * 1.05)
        r = _lerp(0.05, 0.34, caustic * 0.65) + ripple * 0.03
        g = _lerp(0.38, 0.78, caustic * 0.70) + ripple * 0.04
        b = _lerp(0.56, 0.90, caustic * 0.75) + ripple * 0.04
        ht = 0.5 + w1 * 0.18 + w2 * 0.16 + (ripple - 0.5) * 0.14
        return (r, g, b, 1.0, ht, 0.07, 0.08, 1.0)
    tex["water"] = bake_pbr_tex_set(256, 256, water, norm_strength=1.45)

    # 10. 2x2 Foliage atlas (Sakura, Crimson Maple, Emerald Cedar, Golden Ginkgo)
    def foliage_atlas(u, v):
        n = _fbm(u, v, 16, 3, 149)
        d = _fbm(u, v, 32, 2, 157)
        val = _clamp(n * 0.65 + d * 0.45)
        if u < 0.5 and v < 0.5:  # Pink Sakura
            r, g, b = _lerp(0.80, 1.00, val), _lerp(0.34, 0.80, val), _lerp(0.50, 0.88, val)
        elif u >= 0.5 and v < 0.5:  # Fiery Maple
            r, g, b = _lerp(0.64, 0.98, val), _lerp(0.11, 0.38, val), _lerp(0.06, 0.15, val)
        elif u < 0.5 and v >= 0.5:  # Emerald Cedar
            r, g, b = _lerp(0.08, 0.24, val), _lerp(0.28, 0.58, val), _lerp(0.10, 0.24, val)
        else:  # Golden Ginkgo
            r, g, b = _lerp(0.76, 1.00, val), _lerp(0.50, 0.84, val), _lerp(0.08, 0.22, val)
        return (r, g, b, 1.0, val, 0.72, 0.0, 0.70 + val * 0.30)
    tex["foliage"] = bake_pbr_tex_set(256, 256, foliage_atlas, norm_strength=2.4)

    # 11. Warm shoji lattice & sunlit rice paper lantern panels
    def shoji(u, v):
        gx = (u * 8.0) % 1.0
        gy = (v * 6.0) % 1.0
        frame = (gx < 0.11 or gx > 0.89 or gy < 0.12 or gy > 0.88 or u < 0.05 or u > 0.95 or v < 0.08 or v > 0.92)
        if frame:
            return (0.20, 0.12, 0.08, 1.0, 0.85, 0.68, 0.0, 0.76)
        glow = 0.88 + 0.12 * math.sin(v * math.pi)
        return (1.0 * glow, 0.86 * glow, 0.56 * glow, 1.0, 0.40, 0.52, 0.0, 1.0)
    tex["shoji"] = bake_pbr_tex_set(128, 128, shoji, norm_strength=2.2)

    # 12. Polished celadon jade railings & trim
    def jade_stone(u, v):
        n = _fbm(u, v, 8, 3, 173)
        vein = math.sin((u * 6.0 + v * 4.0) * math.pi + n * 4.0) * 0.5 + 0.5
        base = 0.52 + (n - 0.5) * 0.20 + vein * 0.10
        return (base * 0.56, base * 0.84, base * 0.80, 1.0, 0.55 + vein * 0.25, 0.34, 0.12, 0.92)
    tex["jade"] = bake_pbr_tex_set(128, 128, jade_stone, norm_strength=1.8)

    # 13. Chiseled temple granite for statues, pillars, steps & lanterns
    def granite(u, v):
        n = _fbm(u, v, 8, 3, 181)
        speck = _hash2(int(u * 64), int(v * 64), 191)
        b = 0.62 + (n - 0.5) * 0.20 + (speck - 0.5) * 0.08
        moss = _smooth((n - 0.68) * 5.0)
        r = _lerp(b * 1.03, 0.28, moss)
        g = _lerp(b * 0.99, 0.46, moss)
        bl = _lerp(b * 0.94, 0.26, moss)
        return (r, g, bl, 1.0, 0.5 + (n - 0.5) * 0.3 + (speck - 0.5) * 0.15, 0.78, 0.02, 0.82 + n * 0.16)
    tex["granite"] = bake_pbr_tex_set(256, 256, granite, norm_strength=2.8)

    # 14. Cascading waterfall foam streaks
    def waterfall(u, v):
        streak = _fbm(u * 2.8, v * 0.45, 8, 3, 197)
        foam = _smooth((streak - 0.32) * 2.5)
        r = _lerp(0.32, 0.96, foam)
        g = _lerp(0.74, 0.98, foam)
        b = _lerp(0.92, 1.00, foam)
        return (r, g, b, 1.0, streak, 0.18, 0.05, 1.0)
    tex["waterfall"] = bake_pbr_tex_set(128, 256, waterfall, norm_strength=2.4)

    # 15. Craggy snow-capped mountain range
    def mountain(u, v):
        n = _fbm(u, v, 8, 3, 211)
        crag = _fbm(u, v, 24, 2, 213)
        snow_line = 0.40 + (n - 0.5) * 0.24
        snow = _smooth((snow_line - v) * 6.0)
        rock_r = 0.24 + n * 0.14
        rock_g = 0.30 + n * 0.15
        rock_b = 0.44 + n * 0.18
        r = _lerp(rock_r, 0.95, snow)
        g = _lerp(rock_g, 0.97, snow)
        b = _lerp(rock_b, 1.00, snow)
        return (r, g, b, 1.0, n * 0.6 + crag * 0.4, _lerp(0.90, 0.68, snow), 0.0, 0.72 + n * 0.26)
    tex["mountain"] = bake_pbr_tex_set(256, 256, mountain, norm_strength=3.6)

    # 16. Festival silk banner crimson/gold emblem
    def banner(u, v):
        weave = math.sin(u * 90.0) * math.sin(v * 90.0) * 0.04
        border = u < 0.12 or u > 0.88 or v < 0.06 or v > 0.94
        if border:
            return (0.94, 0.76, 0.28, 1.0, 0.75 + weave, 0.32, 0.78, 0.98)
        dx, dy = u - 0.5, v - 0.42
        dist = math.sqrt(dx * dx + dy * dy)
        if 0.14 < dist < 0.20:
            return (0.96, 0.82, 0.36, 1.0, 0.78, 0.28, 0.85, 0.98)
        if dist <= 0.14:
            return (0.18, 0.64, 0.90, 1.0, 0.65, 0.45, 0.25, 0.96)
        return (0.76 + weave, 0.12, 0.16, 1.0, 0.5 + weave * 2.5, 0.72, 0.02, 0.92)
    tex["banner"] = bake_pbr_tex_set(128, 128, banner, norm_strength=1.8)

    # 17. Burnished Imperial Gold Metal for pagoda spires, bridge giboshi caps & accents
    def gold_metal(u, v):
        n = _fbm(u, v, 8, 2, 223)
        brush = math.sin(u * 40.0 + n * 3.0) * 0.04
        return (0.96 + brush, 0.78 + brush, 0.30, 1.0, 0.5 + brush * 3.0, 0.20 + n * 0.08, 0.96, 0.96)
    tex["gold_metal"] = bake_pbr_tex_set(128, 128, gold_metal, norm_strength=1.5)

    # 18. Golden-hour anime sky dome (unlit 360-degree backdrop matching HdrEnvironmentBuilder)
    def sky_dome(u, v):
        h = _clamp(v)
        if h < 0.42:
            t = _smooth(h / 0.42)
            r = _lerp(0.11, 0.34, t)
            g = _lerp(0.32, 0.66, t)
            b = _lerp(0.76, 0.96, t)
        elif h < 0.58:
            t = _smooth((h - 0.42) / 0.16)
            r = _lerp(0.34, 0.98, t)
            g = _lerp(0.66, 0.76, t)
            b = _lerp(0.96, 0.60, t)
        else:
            t = _smooth((h - 0.58) / 0.42)
            r = _lerp(0.98, 0.26, t)
            g = _lerp(0.76, 0.36, t)
            b = _lerp(0.60, 0.52, t)
        # Warm golden sun glow matching HDR sun direction (east-south-west sunset azimuth)
        du = (u - 0.22) * 2.0
        dv = (h - 0.45) * 3.2
        sd = math.sqrt(du * du + dv * dv)
        sun_halo = math.exp(-sd * sd * 7.5)
        sun_core = math.exp(-sd * sd * 48.0)
        r += sun_halo * 0.58 + sun_core * 0.50
        g += sun_halo * 0.42 + sun_core * 0.45
        b += sun_halo * 0.18 + sun_core * 0.30
        if 0.18 < h < 0.52:
            cn = _fbm(u * 2.0, h * 3.0, 4, 3, 233)
            band = math.sin((h - 0.18) / 0.34 * math.pi)
            cloud = _smooth((cn - 0.47) * 4.4) * band
            # Warm sunlit peach edge on clouds
            edge_tint = 0.85 + 0.15 * sun_halo
            r = _lerp(r, 1.00, cloud * 0.80)
            g = _lerp(g, 0.91 * edge_tint, cloud * 0.76)
            b = _lerp(b, 0.84 * edge_tint, cloud * 0.72)
        return (r, g, b, 1.0)
    tex["sky"] = make_albedo_png(512, 256, sky_dome)

    return tex

# ==============================================================================
# Mesh Builder Grouped by Material + Beveled, Curved & Sculpted Primitives
# ==============================================================================

class MeshBucket:
    def __init__(self, name: str):
        self.name = name
        self.pos = []
        self.nrm = []
        self.uv = []
        self.idx = []

    def add_quad(self, p0, p1, p2, p3, uv0=(0,0), uv1=(1,0), uv2=(1,1), uv3=(0,1), normal=None):
        if normal is None:
            ax, ay, az = p1[0]-p0[0], p1[1]-p0[1], p1[2]-p0[2]
            bx, by, bz = p3[0]-p0[0], p3[1]-p0[1], p3[2]-p0[2]
            nx = ay*bz - az*by
            ny = az*bx - ax*bz
            nz = ax*by - ay*bx
            ln = math.sqrt(nx*nx + ny*ny + nz*nz)
            normal = (nx/ln, ny/ln, nz/ln) if ln > 1e-8 else (0.0, 1.0, 0.0)
        base = len(self.pos) // 3
        for p, t in ((p0, uv0), (p1, uv1), (p2, uv2), (p3, uv3)):
            self.pos.extend(p)
            self.nrm.extend(normal)
            self.uv.extend(t)
        self.idx.extend((base, base + 1, base + 2, base, base + 2, base + 3))

    def add_tri(self, p0, p1, p2, uv0=(0,0), uv1=(1,0), uv2=(0.5,1), normal=None):
        if normal is None:
            ax, ay, az = p1[0]-p0[0], p1[1]-p0[1], p1[2]-p0[2]
            bx, by, bz = p2[0]-p0[0], p2[1]-p0[1], p2[2]-p0[2]
            nx = ay*bz - az*by
            ny = az*bx - ax*bz
            nz = ax*by - ay*bx
            ln = math.sqrt(nx*nx + ny*ny + nz*nz)
            normal = (nx/ln, ny/ln, nz/ln) if ln > 1e-8 else (0.0, 1.0, 0.0)
        base = len(self.pos) // 3
        for p, t in ((p0, uv0), (p1, uv1), (p2, uv2)):
            self.pos.extend(p)
            self.nrm.extend(normal)
            self.uv.extend(t)
        self.idx.extend((base, base + 1, base + 2))

    def add_box(self, cx, cy, cz, sx, sy, sz, uv_scale=0.35, yaw=0.0):
        hx, hy, hz = sx * 0.5, sy * 0.5, sz * 0.5
        cs, sn = math.cos(yaw), math.sin(yaw)
        def tr(lx, ly, lz):
            return (cx + lx * cs - lz * sn, cy + ly, cz + lx * sn + lz * cs)
        def rn(nx, ny, nz):
            return (nx * cs - nz * sn, ny, nx * sn + nz * cs)
        self.add_quad(tr(-hx, hy, hz), tr(hx, hy, hz), tr(hx, hy, -hz), tr(-hx, hy, -hz),
                      (0, 0), (sx*uv_scale, 0), (sx*uv_scale, sz*uv_scale), (0, sz*uv_scale), rn(0, 1, 0))
        self.add_quad(tr(-hx, -hy, -hz), tr(hx, -hy, -hz), tr(hx, -hy, hz), tr(-hx, -hy, hz),
                      (0, 0), (sx*uv_scale, 0), (sx*uv_scale, sz*uv_scale), (0, sz*uv_scale), rn(0, -1, 0))
        self.add_quad(tr(-hx, -hy, hz), tr(hx, -hy, hz), tr(hx, hy, hz), tr(-hx, hy, hz),
                      (0, sy*uv_scale), (sx*uv_scale, sy*uv_scale), (sx*uv_scale, 0), (0, 0), rn(0, 0, 1))
        self.add_quad(tr(hx, -hy, -hz), tr(-hx, -hy, -hz), tr(-hx, hy, -hz), tr(hx, hy, -hz),
                      (0, sy*uv_scale), (sx*uv_scale, sy*uv_scale), (sx*uv_scale, 0), (0, 0), rn(0, 0, -1))
        self.add_quad(tr(hx, -hy, hz), tr(hx, -hy, -hz), tr(hx, hy, -hz), tr(hx, hy, hz),
                      (0, sy*uv_scale), (sz*uv_scale, sy*uv_scale), (sz*uv_scale, 0), (0, 0), rn(1, 0, 0))
        self.add_quad(tr(-hx, -hy, -hz), tr(-hx, -hy, hz), tr(-hx, hy, hz), tr(-hx, hy, -hz),
                      (0, sy*uv_scale), (sz*uv_scale, sy*uv_scale), (sz*uv_scale, 0), (0, 0), rn(-1, 0, 0))

    def add_beveled_box(self, cx, cy, cz, sx, sy, sz, bevel=0.08, uv_scale=0.35, yaw=0.0):
        """Chamfered stone/timber block with crisp specular catchlights along every edge."""
        b = min(bevel, sx * 0.25, sy * 0.25, sz * 0.25)
        if b < 0.01:
            self.add_box(cx, cy, cz, sx, sy, sz, uv_scale, yaw)
            return
        hx, hy, hz = sx * 0.5, sy * 0.5, sz * 0.5
        ix, iy, iz = hx - b, hy - b, hz - b
        cs, sn = math.cos(yaw), math.sin(yaw)
        def tr(lx, ly, lz):
            return (cx + lx * cs - lz * sn, cy + ly, cz + lx * sn + lz * cs)
        # 3 vertical profiles: bottom (-hy, inset), mid-bot (-iy, full), mid-top (+iy, full), top (+hy, inset)
        # Build octagonal profile ring at a height y and half-extents rx, rz
        def oct_ring(rx, rz, y, inset):
            ax, az = rx - inset, rz - inset
            return [
                tr(-ax, y, rz), tr(ax, y, rz),
                tr(rx, y, az), tr(rx, y, -az),
                tr(ax, y, -rz), tr(-ax, y, -rz),
                tr(-rx, y, -az), tr(-rx, y, az),
            ]
        r_bot = oct_ring(hx - b * 0.5, hz - b * 0.5, -hy, b * 0.8)
        r_mb = oct_ring(hx, hz, -iy, b)
        r_mt = oct_ring(hx, hz, iy, b)
        r_top = oct_ring(hx - b * 0.5, hz - b * 0.5, hy, b * 0.8)
        for r0, r1 in ((r_bot, r_mb), (r_mb, r_mt), (r_mt, r_top)):
            for i in range(8):
                ni = (i + 1) % 8
                self.add_quad(r0[i], r0[ni], r1[ni], r1[i],
                              (i * 0.25, 1.0), ((i + 1) * 0.25, 1.0),
                              ((i + 1) * 0.25, 0.0), (i * 0.25, 0.0))
        # Top cap & bottom cap
        ct = tr(0, hy, 0)
        cb = tr(0, -hy, 0)
        for i in range(8):
            ni = (i + 1) % 8
            self.add_tri(ct, r_top[i], r_top[ni], (0.5, 0.5), (0.5 + math.cos(i)*0.4, 0.5 + math.sin(i)*0.4), (0.5 + math.cos(ni)*0.4, 0.5 + math.sin(ni)*0.4), (0, 1, 0))
            self.add_tri(cb, r_bot[ni], r_bot[i], (0.5, 0.5), (0.5 + math.cos(ni)*0.4, 0.5 + math.sin(ni)*0.4), (0.5 + math.cos(i)*0.4, 0.5 + math.sin(i)*0.4), (0, -1, 0))

    def add_cylinder(self, cx, y0, y1, cz, r0, r1, segs=12, cap_top=True, cap_bot=False, uv_scale=0.5, phase=0.0):
        for i in range(segs):
            a0 = phase + (i / segs) * 2.0 * math.pi
            a1 = phase + ((i + 1) / segs) * 2.0 * math.pi
            c0, s0 = math.cos(a0), math.sin(a0)
            c1, s1 = math.cos(a1), math.sin(a1)
            p0 = (cx + c0 * r0, y0, cz + s0 * r0)
            p1 = (cx + c1 * r0, y0, cz + s1 * r0)
            p2 = (cx + c1 * r1, y1, cz + s1 * r1)
            p3 = (cx + c0 * r1, y1, cz + s0 * r1)
            n0 = (c0, 0.0, s0)
            n1 = (c1, 0.0, s1)
            base = len(self.pos) // 3
            u0 = i / segs * 2.0 * uv_scale
            u1 = (i + 1) / segs * 2.0 * uv_scale
            for p, n, uv in ((p0, n0, (u0, 1.0)), (p3, n0, (u0, 0.0)), (p2, n1, (u1, 0.0)), (p1, n1, (u1, 1.0))):
                self.pos.extend(p)
                self.nrm.extend(n)
                self.uv.extend(uv)
            self.idx.extend((base, base + 1, base + 2, base, base + 2, base + 3))
            if cap_top and r1 > 0.001:
                self.add_tri(
                    (cx, y1, cz), p2, p3,
                    (0.5, 0.5),
                    (0.5 + c1 * 0.49 * uv_scale, 0.5 + s1 * 0.49 * uv_scale),
                    (0.5 + c0 * 0.49 * uv_scale, 0.5 + s0 * 0.49 * uv_scale),
                    (0.0, 1.0, 0.0),
                )
            if cap_bot and r0 > 0.001:
                self.add_tri(
                    (cx, y0, cz), p0, p1,
                    (0.5, 0.5),
                    (0.5 + c0 * 0.49 * uv_scale, 0.5 + s0 * 0.49 * uv_scale),
                    (0.5 + c1 * 0.49 * uv_scale, 0.5 + s1 * 0.49 * uv_scale),
                    (0.0, -1.0, 0.0),
                )

    def add_branch_tube(self, pts_radii, segs=8, uv_scale=0.6):
        """Smooth organic multi-segment curved branch/trunk with analytical normals."""
        rings = []
        for idx_p, (px, py, pz, rad) in enumerate(pts_radii):
            if idx_p == 0:
                tx, ty, tz = pts_radii[1][0] - px, pts_radii[1][1] - py, pts_radii[1][2] - pz
            elif idx_p == len(pts_radii) - 1:
                tx, ty, tz = px - pts_radii[-2][0], py - pts_radii[-2][1], pz - pts_radii[-2][2]
            else:
                tx = pts_radii[idx_p + 1][0] - pts_radii[idx_p - 1][0]
                ty = pts_radii[idx_p + 1][1] - pts_radii[idx_p - 1][1]
                tz = pts_radii[idx_p + 1][2] - pts_radii[idx_p - 1][2]
            tl = math.sqrt(tx*tx + ty*ty + tz*tz) + 1e-6
            tx, ty, tz = tx/tl, ty/tl, tz/tl
            # Orthonormal basis around tangent
            upx, upy, upz = (1.0, 0.0, 0.0) if abs(ty) > 0.9 else (0.0, 1.0, 0.0)
            bx = ty * upz - tz * upy
            by = tz * upx - tx * upz
            bz = tx * upy - ty * upx
            bl = math.sqrt(bx*bx + by*by + bz*bz) + 1e-6
            bx, by, bz = bx/bl, by/bl, bz/bl
            cx_v = ty * bz - tz * by
            cy_v = tz * bx - tx * bz
            cz_v = tx * by - ty * bx
            ring = []
            v_coord = idx_p / max(1, len(pts_radii) - 1) * 2.0 * uv_scale
            for s in range(segs + 1):
                a = (s / segs) * 2.0 * math.pi
                ca, sa = math.cos(a), math.sin(a)
                nx = bx * ca + cx_v * sa
                ny = by * ca + cy_v * sa
                nz = bz * ca + cz_v * sa
                ring.append((px + nx * rad, py + ny * rad, pz + nz * rad, nx, ny, nz, (s / segs) * uv_scale, v_coord))
            rings.append(ring)

        for r_i in range(len(rings) - 1):
            r0, r1 = rings[r_i], rings[r_i + 1]
            for s in range(segs):
                a, b, c, d = r0[s], r0[s + 1], r1[s + 1], r1[s]
                base = len(self.pos) // 3
                for v in (a, d, c, b):
                    self.pos.extend((v[0], v[1], v[2]))
                    self.nrm.extend((v[3], v[4], v[5]))
                    self.uv.extend((v[6], v[7]))
                self.idx.extend((base, base + 1, base + 2, base, base + 2, base + 3))

    def add_icosa_blob(self, cx, cy, cz, rx, ry, rz, uv_box=(0.0, 0.0, 0.5, 0.5), lat=5, lon=9, seed=0, rough_amp=0.18):
        """High-resolution sculpted organic blob for lush sakura canopies & mossy boulders."""
        u0, v0, u1, v1 = uv_box
        rings = []
        for i in range(lat + 1):
            phi = (i / lat) * math.pi
            sp = math.sin(phi)
            cp = math.cos(phi)
            ring = []
            for j in range(lon + 1):
                theta = (j / lon) * 2.0 * math.pi
                if j == lon:
                    f = ring[0]
                    ring.append((f[0], f[1], f[2], f[3], f[4], f[5], u1, _lerp(v0, v1, i / lat)))
                else:
                    nx = sp * math.cos(theta)
                    ny = cp
                    nz = sp * math.sin(theta)
                    lobe = math.sin(theta * 3.0 + seed * 0.7) * math.cos(phi * 2.0 - seed * 0.4)
                    fine = math.cos(theta * 5.0 - seed * 1.1) * sp
                    jit = 1.0 + rough_amp * (0.65 * lobe + 0.35 * fine) if 0 < i < lat else 1.0
                    px = cx + nx * rx * jit
                    py = cy + ny * ry * jit
                    pz = cz + nz * rz * jit
                    # Slightly flattened bottoms look more realistic for tree canopies/rocks
                    if ny < -0.25 and rough_amp < 0.20:
                        py = cy + (ny * 0.80 - 0.05) * ry * jit
                    ring.append((px, py, pz, nx, ny, nz, _lerp(u0, u1, j / lon), _lerp(v0, v1, i / lat)))
            rings.append(ring)
        for i in range(lat):
            for j in range(lon):
                a = rings[i][j]
                b = rings[i][j + 1]
                c = rings[i + 1][j + 1]
                d = rings[i + 1][j]
                base = len(self.pos) // 3
                for v in (a, b, c, d):
                    self.pos.extend((v[0], v[1], v[2]))
                    self.nrm.extend((v[3], v[4], v[5]))
                    self.uv.extend((v[6], v[7]))
                self.idx.extend((base, base + 1, base + 2, base, base + 2, base + 3))

    def add_sculpted_cliff_mass(self, cx, cz, rx, ry, rz, yaw=0.0, seed=0, grass_bucket=None):
        """Multi-ring stratified organic rocky cliff outcrop (replaces flat rectangular boxes!)."""
        cs, sn = math.cos(yaw), math.sin(yaw)
        segs = 14
        levels = 5
        rings = []
        top_y = -1.25 + ry
        for lv in range(levels + 1):
            t = lv / levels
            y = _lerp(-1.35, top_y, t)
            taper = 1.0 - t * 0.24
            ledge = 1.0 + 0.08 * math.sin(t * math.pi * 3.0 + seed)
            ring = []
            for s in range(segs + 1):
                ang = (s / segs) * 2.0 * math.pi
                crag = 1.0 + 0.17 * math.sin(ang * 3.0 + seed * 0.9) + 0.10 * math.cos(ang * 5.0 - t * 4.0 + seed)
                lx = math.cos(ang) * rx * taper * ledge * crag
                lz = math.sin(ang) * rz * taper * ledge * crag
                wx = cx + lx * cs - lz * sn
                wz = cz + lx * sn + lz * cs
                ring.append((wx, y, wz, (s / segs) * 4.0, (1.0 - t) * 2.0))
            rings.append(ring)
        for lv in range(levels):
            r0, r1 = rings[lv], rings[lv + 1]
            for s in range(segs):
                p0, p1, p2, p3 = r0[s], r0[s + 1], r1[s + 1], r1[s]
                # CCW outward: p0 -> p3 -> p2 -> p1
                self.add_quad(
                    (p0[0], p0[1], p0[2]), (p3[0], p3[1], p3[2]),
                    (p2[0], p2[1], p2[2]), (p1[0], p1[1], p1[2]),
                    (p0[3], p0[4]), (p3[3], p3[4]), (p2[3], p2[4]), (p1[3], p1[4]),
                )
        # Crown mossy grass cap over cliff top
        top_r = rings[-1]
        cap_target = grass_bucket if grass_bucket is not None else self
        cap_center = (cx, top_y + 0.22, cz)
        for s in range(segs):
            p0 = top_r[s]
            p1 = top_r[s + 1]
            cap_target.add_tri(
                cap_center,
                (p1[0], p1[1] + 0.04, p1[2]),
                (p0[0], p0[1] + 0.04, p0[2]),
                (0.5, 0.5),
                (0.5 + math.cos((s + 1) / segs * 6.28) * 1.4, 0.5 + math.sin((s + 1) / segs * 6.28) * 1.4),
                (0.5 + math.cos(s / segs * 6.28) * 1.4, 0.5 + math.sin(s / segs * 6.28) * 1.4),
                (0.0, 1.0, 0.0),
            )
        return top_y + 0.08

    def add_curved_roof(self, cx, base_y, cz, w, d, h, overhang=0.65, gold_bucket=None):
        """Swept Japanese pagoda/shrine hip-and-gable roof with upturned corner ridges."""
        hw, hd = w * 0.5 + overhang, d * 0.5 + overhang
        rw, rd = w * 0.26, d * 0.14
        mid_hw, mid_hd = _lerp(hw, rw, 0.54), _lerp(hd, rd, 0.54)
        mid_y = base_y + h * 0.34
        top_y = base_y + h
        eave_lift = 0.28
        def ring(hw_, hd_, y_, lift=0.0):
            return [
                (cx - hw_, y_ + lift, cz + hd_),
                (cx + hw_, y_ + lift, cz + hd_),
                (cx + hw_, y_ + lift, cz - hd_),
                (cx - hw_, y_ + lift, cz - hd_),
            ]
        r0 = ring(hw, hd, base_y, eave_lift)
        r1 = ring(mid_hw, mid_hd, mid_y, 0.04)
        r2 = ring(rw, rd, top_y, 0.0)
        for i in range(4):
            ni = (i + 1) % 4
            self.add_quad(r0[i], r0[ni], r1[ni], r1[i], (0, 1), (2.4, 1), (1.9, 0.5), (0.5, 0.5))
            self.add_quad(r1[i], r1[ni], r2[ni], r2[i], (0.5, 0.5), (1.9, 0.5), (1.4, 0), (0.8, 0))
            if gold_bucket is not None:
                # Upturned golden ridge ornaments at each roof corner tip
                gold_bucket.add_beveled_box(r0[i][0], r0[i][1] + 0.08, r0[i][2], 0.18, 0.16, 0.18, bevel=0.04)
        self.add_quad(r2[0], r2[1], r2[2], r2[3], (0, 0), (1, 0), (1, 1), (0, 1), (0, 1, 0))
        self.add_quad(r0[3], r0[2], r0[1], r0[0], (0, 0), (1, 0), (1, 1), (0, 1), (0, -1, 0))

    def compute_tangents(self):
        """Compute MikkTSpace-compatible orthogonal per-vertex TANGENT VEC4."""
        n_verts = len(self.pos) // 3
        tan1 = [0.0] * (n_verts * 3)
        tan2 = [0.0] * (n_verts * 3)
        for i in range(0, len(self.idx), 3):
            i0, i1, i2 = self.idx[i], self.idx[i + 1], self.idx[i + 2]
            x0, y0, z0 = self.pos[i0*3], self.pos[i0*3+1], self.pos[i0*3+2]
            x1, y1, z1 = self.pos[i1*3], self.pos[i1*3+1], self.pos[i1*3+2]
            x2, y2, z2 = self.pos[i2*3], self.pos[i2*3+1], self.pos[i2*3+2]
            u0, v0 = self.uv[i0*2], self.uv[i0*2+1]
            u1, v1 = self.uv[i1*2], self.uv[i1*2+1]
            u2, v2 = self.uv[i2*2], self.uv[i2*2+1]
            dx1, dy1, dz1 = x1 - x0, y1 - y0, z1 - z0
            dx2, dy2, dz2 = x2 - x0, y2 - y0, z2 - z0
            du1, dv1 = u1 - u0, v1 - v0
            du2, dv2 = u2 - u0, v2 - v0
            denom = du1 * dv2 - du2 * dv1
            r = 1.0 / denom if abs(denom) > 1e-8 else 0.0
            sx = (dv2 * dx1 - dv1 * dx2) * r
            sy = (dv2 * dy1 - dv1 * dy2) * r
            sz = (dv2 * dz1 - dv1 * dz2) * r
            tx = (du1 * dx2 - du2 * dx1) * r
            ty = (du1 * dy2 - du2 * dy1) * r
            tz = (du1 * dz2 - du2 * dz1) * r
            for ii in (i0, i1, i2):
                k = ii * 3
                tan1[k] += sx; tan1[k+1] += sy; tan1[k+2] += sz
                tan2[k] += tx; tan2[k+1] += ty; tan2[k+2] += tz

        tangents = [0.0] * (n_verts * 4)
        for v in range(n_verts):
            k = v * 3
            nx, ny, nz = self.nrm[k], self.nrm[k+1], self.nrm[k+2]
            tx, ty, tz = tan1[k], tan1[k+1], tan1[k+2]
            ndott = nx * tx + ny * ty + nz * tz
            ox = tx - nx * ndott
            oy = ty - ny * ndott
            oz = tz - nz * ndott
            ln = math.sqrt(ox*ox + oy*oy + oz*oz)
            if ln > 1e-6:
                ox /= ln; oy /= ln; oz /= ln
            else:
                if abs(ny) < 0.9:
                    ox, oy, oz = -nz, 0.0, nx
                else:
                    ox, oy, oz = 1.0, 0.0, 0.0
                ln2 = math.sqrt(ox*ox + oy*oy + oz*oz) + 1e-6
                ox /= ln2; oy /= ln2; oz /= ln2
            cx = ny * oz - nz * oy
            cy = nz * ox - nx * oz
            cz = nx * oy - ny * ox
            bx, by, bz = tan2[k], tan2[k+1], tan2[k+2]
            w = -1.0 if (cx * bx + cy * by + cz * bz) < 0.0 else 1.0
            q = v * 4
            tangents[q] = ox; tangents[q+1] = oy; tangents[q+2] = oz; tangents[q+3] = w
        return tangents

# ==============================================================================
# Build Entire Sakura Sky Citadel 3D Scene
# ==============================================================================

def bridge_arch_y(t: float, y_start: float, y_end: float, crest: float = 0.58) -> float:
    base = _lerp(y_start, y_end, t)
    arch = math.sin(t * math.pi) * (crest - _lerp(y_start, y_end, 0.5))
    return base + arch

def build_scene():
    buckets = {
        "flagstone": MeshBucket("flagstone"),
        "medallion": MeshBucket("medallion"),
        "grass": MeshBucket("grass"),
        "cliff": MeshBucket("cliff"),
        "cobble": MeshBucket("cobble"),
        "vermilion": MeshBucket("vermilion"),
        "wood_bark": MeshBucket("wood_bark"),
        "roof": MeshBucket("roof"),
        "water": MeshBucket("water"),
        "foliage": MeshBucket("foliage"),
        "shoji": MeshBucket("shoji"),
        "jade": MeshBucket("jade"),
        "granite": MeshBucket("granite"),
        "waterfall": MeshBucket("waterfall"),
        "mountain": MeshBucket("mountain"),
        "banner": MeshBucket("banner"),
        "gold_metal": MeshBucket("gold_metal"),
        "sky": MeshBucket("sky"),
    }

    # --- Helper architectural & botanical builders ---
    def add_torii(cx, y0, cz, span=5.2, height=4.6, yaw=0.0):
        cs, sn = math.cos(yaw), math.sin(yaw)
        def tr(lx, lz): return (cx + lx * cs - lz * sn, cz + lx * sn + lz * cs)
        for side in (-1.0, 1.0):
            px, pz = tr(side * span * 0.5, 0.0)
            buckets["granite"].add_cylinder(px, y0, y0 + 0.58, pz, 0.40, 0.34, segs=12)
            buckets["gold_metal"].add_cylinder(px, y0 + 0.56, y0 + 0.68, pz, 0.36, 0.36, segs=12)
            buckets["vermilion"].add_cylinder(px, y0 + 0.64, y0 + height, pz, 0.29, 0.23, segs=12)
        # Nuki lower tie-beam
        buckets["vermilion"].add_beveled_box(cx, y0 + height - 0.85, cz, span + 1.5, 0.26, 0.28, bevel=0.04, uv_scale=0.35, yaw=yaw)
        # Curved segmented Kasagi top beam with upturned tips!
        segs_k = 7
        half_k = (span + 2.6) * 0.5
        for i in range(segs_k):
            t0, t1 = (i / segs_k) * 2.0 - 1.0, ((i + 1) / segs_k) * 2.0 - 1.0
            tm = (t0 + t1) * 0.5
            curve = (tm * tm) * 0.28
            lx = tm * half_k
            px, pz = tr(lx, 0.0)
            seg_w = (half_k * 2.0) / segs_k + 0.05
            buckets["vermilion"].add_beveled_box(px, y0 + height + curve, cz + (pz - cz), seg_w, 0.30, 0.44, bevel=0.05, yaw=yaw)
            buckets["roof"].add_beveled_box(px, y0 + height + 0.24 + curve, cz + (pz - cz), seg_w + 0.04, 0.18, 0.58, bevel=0.05, yaw=yaw)
        # Gakuzuka imperial tablet plaque
        buckets["gold_metal"].add_beveled_box(cx, y0 + height - 0.40, cz, 0.78, 0.76, 0.20, bevel=0.04, yaw=yaw)
        buckets["shoji"].add_box(cx, y0 + height - 0.40, cz, 0.60, 0.58, 0.22, uv_scale=0.9, yaw=yaw)

    def add_lantern(cx, y0, cz, scale=1.0):
        buckets["granite"].add_cylinder(cx, y0, y0 + 0.26 * scale, cz, 0.38 * scale, 0.30 * scale, segs=8)
        buckets["granite"].add_cylinder(cx, y0 + 0.26 * scale, y0 + 1.05 * scale, cz, 0.16 * scale, 0.14 * scale, segs=8)
        buckets["granite"].add_cylinder(cx, y0 + 1.02 * scale, y0 + 1.14 * scale, cz, 0.30 * scale, 0.30 * scale, segs=8)
        buckets["shoji"].add_box(cx, y0 + 1.32 * scale, cz, 0.34 * scale, 0.38 * scale, 0.34 * scale, uv_scale=1.0)
        buckets["roof"].add_cylinder(cx, y0 + 1.50 * scale, y0 + 1.82 * scale, cz, 0.54 * scale, 0.08 * scale, segs=8)
        buckets["gold_metal"].add_icosa_blob(cx, y0 + 1.86 * scale, cz, 0.09 * scale, 0.12 * scale, 0.09 * scale, uv_box=(0,0,1,1), lat=3, lon=6, rough_amp=0.0)

    def add_sakura_tree(cx, y0, cz, scale=1.0, seed=0):
        rng = random.Random(seed)
        lean_x = (rng.random() - 0.5) * 0.9 * scale
        lean_z = (rng.random() - 0.5) * 0.9 * scale
        # Main curved bark trunk with root flare
        buckets["wood_bark"].add_branch_tube([
            (cx, y0 - 0.06, cz, 0.36 * scale),
            (cx + lean_x * 0.25, y0 + 0.75 * scale, cz + lean_z * 0.25, 0.24 * scale),
            (cx + lean_x * 0.70, y0 + 1.65 * scale, cz + lean_z * 0.70, 0.17 * scale),
            (cx + lean_x, y0 + 2.45 * scale, cz + lean_z, 0.11 * scale),
        ], segs=8)
        # Spreading primary branches
        bx0, by0, bz0 = cx + lean_x * 0.65, y0 + 1.55 * scale, cz + lean_z * 0.65
        for ang_b, dist_b in ((0.4, 1.05), (2.5, 1.10), (-1.7, 0.95)):
            ex = bx0 + math.cos(ang_b + seed) * dist_b * scale
            ez = bz0 + math.sin(ang_b + seed) * dist_b * scale
            buckets["wood_bark"].add_branch_tube([
                (bx0, by0, bz0, 0.14 * scale),
                ((bx0 + ex) * 0.5, by0 + 0.48 * scale, (bz0 + ez) * 0.5, 0.09 * scale),
                (ex, by0 + 0.85 * scale, ez, 0.05 * scale),
            ], segs=6)
        # Dense layered pink sakura blossom clusters
        for dx, dy, dz, r in [
            (0.0, 2.75, 0.0, 1.38),
            (-1.02, 2.42, 0.48, 1.05),
            (1.02, 2.52, -0.38, 1.08),
            (0.28, 3.35, 0.22, 0.98),
            (-0.45, 2.82, -0.92, 0.96),
            (0.65, 2.95, 0.78, 0.86),
        ]:
            buckets["foliage"].add_icosa_blob(
                cx + lean_x * 0.5 + dx * scale, y0 + dy * scale, cz + lean_z * 0.5 + dz * scale,
                r * scale * 1.16, r * scale * 0.70, r * scale * 1.10,
                uv_box=(0.02, 0.02, 0.48, 0.48), lat=5, lon=8, seed=seed + int(dx * 10 + dz * 7), rough_amp=0.16,
            )

    def add_maple_tree(cx, y0, cz, scale=1.0, golden=False, seed=0):
        rng = random.Random(seed)
        lx = (rng.random() - 0.5) * 0.7 * scale
        lz = (rng.random() - 0.5) * 0.7 * scale
        uv_box = (0.52, 0.52, 0.98, 0.98) if golden else (0.52, 0.02, 0.98, 0.48)
        buckets["wood_bark"].add_branch_tube([
            (cx, y0 - 0.05, cz, 0.32 * scale),
            (cx + lx * 0.3, y0 + 0.85 * scale, cz + lz * 0.3, 0.21 * scale),
            (cx + lx * 0.8, y0 + 1.80 * scale, cz + lz * 0.8, 0.14 * scale),
            (cx + lx, y0 + 2.45 * scale, cz + lz, 0.09 * scale),
        ], segs=8)
        bx0, by0, bz0 = cx + lx * 0.7, y0 + 1.75 * scale, cz + lz * 0.7
        for ang_b in (0.9, -1.8):
            ex = bx0 + math.cos(ang_b + seed) * 0.9 * scale
            ez = bz0 + math.sin(ang_b + seed) * 0.9 * scale
            buckets["wood_bark"].add_branch_tube([
                (bx0, by0, bz0, 0.11 * scale),
                (ex, by0 + 0.72 * scale, ez, 0.05 * scale),
            ], segs=6)
        for dx, dy, dz, r in [
            (0.0, 2.75, 0.0, 1.28),
            (-0.90, 2.38, -0.38, 0.98),
            (0.90, 2.52, 0.48, 1.00),
            (0.0, 3.32, 0.20, 0.90),
            (-0.35, 2.65, 0.75, 0.82),
        ]:
            buckets["foliage"].add_icosa_blob(
                cx + lx * 0.4 + dx * scale, y0 + dy * scale, cz + lz * 0.4 + dz * scale,
                r * scale * 1.12, r * scale * 0.68, r * scale * 1.12,
                uv_box=uv_box, lat=5, lon=8, seed=seed + int(dx * 11 + dy * 5), rough_amp=0.16,
            )

    def add_pine_tree(cx, y0, cz, scale=1.0):
        buckets["wood_bark"].add_branch_tube([
            (cx, y0 - 0.05, cz, 0.30 * scale),
            (cx, y0 + 1.4 * scale, cz, 0.18 * scale),
            (cx, y0 + 3.0 * scale, cz, 0.09 * scale),
        ], segs=7)
        for ty, tr, th in [(1.65, 1.58, 2.05), (2.85, 1.24, 1.85), (3.95, 0.86, 1.60)]:
            buckets["foliage"].add_cylinder(
                cx, y0 + ty * scale, y0 + (ty + th) * scale, cz,
                tr * scale, 0.08 * scale, segs=9, cap_top=True, cap_bot=True, uv_scale=0.2,
            )
            n_verts = 9 * 4 + 9 * 6
            start_uv = len(buckets["foliage"].uv) - n_verts * 2
            for k in range(max(0, start_uv), len(buckets["foliage"].uv), 2):
                buckets["foliage"].uv[k] = 0.05 + (buckets["foliage"].uv[k] % 1.0) * 0.40
                buckets["foliage"].uv[k + 1] = 0.55 + (buckets["foliage"].uv[k + 1] % 1.0) * 0.40

    def add_grass_tuft(cx, y0, cz, scale=1.0, seed=0):
        rng = random.Random(seed)
        for k in range(4):
            a = k * 0.78 + rng.random() * 0.4
            ca, sa = math.cos(a), math.sin(a)
            w_b = 0.24 * scale
            h_b = (0.34 + rng.random() * 0.20) * scale
            p0 = (cx - ca * w_b, y0, cz - sa * w_b)
            p1 = (cx + ca * w_b, y0, cz + sa * w_b)
            p2 = (cx + sa * 0.14 * scale, y0 + h_b, cz - ca * 0.14 * scale)
            buckets["grass"].add_tri(p0, p1, p2, (0.2, 0.9), (0.8, 0.9), (0.5, 0.1))
            buckets["grass"].add_tri(p1, p0, p2, (0.2, 0.9), (0.8, 0.9), (0.5, 0.1))

    def add_pagoda(cx, y0, cz, width=6.4, depth=4.6, tiers=2, yaw=0.0):
        # Two-step beveled stone plinth base
        buckets["granite"].add_beveled_box(cx, y0 + 0.24, cz, width + 1.5, 0.48, depth + 1.5, bevel=0.08, uv_scale=0.35, yaw=yaw)
        buckets["granite"].add_beveled_box(cx, y0 + 0.56, cz, width + 0.8, 0.20, depth + 0.8, bevel=0.05, uv_scale=0.35, yaw=yaw)
        cur_y = y0 + 0.66
        cs, sn = math.cos(yaw), math.sin(yaw)
        for t in range(tiers):
            sc = 1.0 - t * 0.28
            tw, td = width * sc, depth * sc
            th = (2.8 - t * 0.55)
            # Warm glowing shoji core
            buckets["shoji"].add_box(cx, cur_y + th * 0.5, cz, tw, th, td, uv_scale=0.5, yaw=yaw)
            # Wrap-around vermilion veranda rail trim on lower tier
            if t == 0:
                buckets["vermilion"].add_beveled_box(cx, cur_y + 0.14, cz, tw + 0.55, 0.18, td + 0.55, bevel=0.04, yaw=yaw)
            # Vermilion corner & mid pillars
            for sx in (-1.0, 0.0, 1.0):
                for sz in (-1.0, 1.0):
                    if sx == 0.0 and t > 0:
                        continue
                    lx, lz = sx * (tw * 0.5 + 0.08), sz * (td * 0.5 + 0.08)
                    px, pz = cx + lx * cs - lz * sn, cz + lx * sn + lz * cs
                    buckets["vermilion"].add_cylinder(px, cur_y, cur_y + th + 0.1, pz, 0.19, 0.16, segs=8)
            buckets["roof"].add_curved_roof(cx, cur_y + th - 0.15, cz, tw + 0.45, td + 0.45, 1.38 * sc + 0.35, overhang=0.98 * sc, gold_bucket=buckets["gold_metal"])
            cur_y += th + 1.08 * sc
        # Imperial golden sorin spire
        buckets["gold_metal"].add_cylinder(cx, cur_y, cur_y + 0.28, cz, 0.32, 0.24, segs=10)
        buckets["gold_metal"].add_cylinder(cx, cur_y + 0.28, cur_y + 2.45, cz, 0.12, 0.03, segs=8)
        for ring_y in (0.65, 1.05, 1.45):
            buckets["gold_metal"].add_cylinder(cx, cur_y + ring_y, cur_y + ring_y + 0.08, cz, 0.22, 0.22, segs=10)

    def add_railing_seg(x0, z0, x1, z1, y0):
        mx, mz = (x0 + x1) * 0.5, (z0 + z1) * 0.5
        dx, dz = x1 - x0, z1 - z0
        length = math.sqrt(dx * dx + dz * dz)
        yaw = -math.atan2(dz, dx)
        buckets["jade"].add_beveled_box(mx, y0 + 0.28, mz, length, 0.56, 0.26, bevel=0.05, uv_scale=0.5, yaw=yaw)
        buckets["vermilion"].add_beveled_box(mx, y0 + 0.72, mz, length + 0.12, 0.15, 0.22, bevel=0.04, uv_scale=0.5, yaw=yaw)
        for px, pz in ((x0, z0), (x1, z1)):
            buckets["jade"].add_beveled_box(px, y0 + 0.48, pz, 0.38, 0.96, 0.38, bevel=0.05, uv_scale=0.5)
            buckets["gold_metal"].add_icosa_blob(px, y0 + 1.04, pz, 0.13, 0.15, 0.13, uv_box=(0,0,1,1), lat=4, lon=8, rough_amp=0.0)

    def add_guardian_fist(cx, y0, cz, side_sign=1.0):
        buckets["granite"].add_beveled_box(cx, y0 + 0.54, cz, 2.35, 1.08, 2.35, bevel=0.10, uv_scale=0.4)
        buckets["jade"].add_beveled_box(cx, y0 + 1.15, cz, 2.52, 0.18, 2.52, bevel=0.05, uv_scale=0.4)
        # Sculpted tapered stone forearm
        buckets["granite"].add_cylinder(cx, y0 + 1.20, y0 + 3.45, cz, 0.74, 0.56, segs=12)
        # Jade + gold armored wrist cuff
        buckets["jade"].add_cylinder(cx, y0 + 2.40, y0 + 2.80, cz, 0.76, 0.76, segs=12)
        buckets["gold_metal"].add_cylinder(cx, y0 + 2.76, y0 + 2.86, cz, 0.78, 0.78, segs=12)
        # Beveled sculpted palm & curled fingers
        buckets["granite"].add_beveled_box(cx, y0 + 3.90, cz, 1.38, 1.26, 1.18, bevel=0.14, uv_scale=0.45, yaw=side_sign * 0.22)
        for fi in range(4):
            off = (fi - 1.5) * 0.32
            buckets["granite"].add_beveled_box(cx + off, y0 + 4.38, cz + 0.50, 0.27, 0.82, 0.42, bevel=0.06, uv_scale=0.6)
        buckets["granite"].add_beveled_box(cx - side_sign * 0.74, y0 + 3.85, cz + 0.36, 0.40, 0.76, 0.50, bevel=0.07, uv_scale=0.6)

    def add_banner_pole(cx, y0, cz, yaw=0.0):
        buckets["vermilion"].add_cylinder(cx, y0, y0 + 3.95, cz, 0.09, 0.07, segs=8)
        buckets["gold_metal"].add_icosa_blob(cx, y0 + 4.02, cz, 0.11, 0.15, 0.11, uv_box=(0,0,1,1), lat=3, lon=6, rough_amp=0.0)
        buckets["vermilion"].add_box(cx, y0 + 3.72, cz, 0.96, 0.09, 0.09, yaw=yaw)
        cs, sn = math.cos(yaw), math.sin(yaw)
        def tr(lx, lz): return (cx + lx * cs - lz * sn, cz + lx * sn + lz * cs)
        p0 = (*tr(-0.36, 0.0), y0 + 3.66)
        p1 = (*tr(0.36, 0.0), y0 + 3.66)
        p2 = (*tr(0.36, 0.0), y0 + 1.56)
        p3 = (*tr(-0.36, 0.0), y0 + 1.56)
        buckets["banner"].add_quad(p0, p1, p2, p3, (0, 0), (1, 0), (1, 1), (0, 1))
        buckets["banner"].add_quad(p1, p0, p3, p2, (0, 0), (1, 0), (1, 1), (0, 1))

    # ==========================================================================
    # 1. CENTRAL OCTAGONAL TOURNAMENT PLAZA (y = 0.0, exact ArenaWorld parity)
    # ==========================================================================
    oct_phase = math.pi / 8.0
    buckets["flagstone"].add_cylinder(0.0, -1.5, 0.0, 0.0, 7.65, 7.82, segs=8, cap_top=True, cap_bot=False, uv_scale=1.2, phase=oct_phase)
    # Crisp central carved gold/jade tournament medallion right at y = 0.016
    buckets["medallion"].add_cylinder(0.0, 0.002, 0.018, 0.0, 3.25, 3.25, segs=32, cap_top=True, cap_bot=False, uv_scale=1.0)
    # Outer beveled stone rim & diagonal balustrades
    for i in range(8):
        a0 = (i / 8.0) * 2.0 * math.pi + oct_phase
        a1 = ((i + 1) / 8.0) * 2.0 * math.pi + oct_phase
        x0, z0 = math.cos(a0) * 7.82, math.sin(a0) * 7.82
        x1, z1 = math.cos(a1) * 7.82, math.sin(a1) * 7.82
        if i in (0, 2, 4, 6):
            add_railing_seg(x0 * 0.94, z0 * 0.94, x1 * 0.94, z1 * 0.94, 0.0)
        # Beveled upper stone cornice + tapered rocky cliff support
        buckets["granite"].add_quad(
            (x0 * 1.01, 0.01, z0 * 1.01), (x1 * 1.01, 0.01, z1 * 1.01),
            (x1 * 1.03, -0.26, z1 * 1.03), (x0 * 1.03, -0.26, z0 * 1.03),
            (0, 0), (2.4, 0), (2.4, 0.3), (0, 0.3),
        )
        buckets["cliff"].add_quad(
            (x0 * 1.02, -0.26, z0 * 1.02), (x1 * 1.02, -0.26, z1 * 1.02),
            (x1 * 1.08, -1.5, z1 * 1.08), (x0 * 1.08, -1.5, z0 * 1.08),
            (0, 0), (2.2, 0), (2.2, 0.8), (0, 0.8),
        )

    for sx, sz in ((-5.0, -5.0), (5.0, -5.0), (-5.0, 5.0), (5.0, 5.0)):
        add_lantern(sx, 0.0, sz, scale=0.95)
        add_grass_tuft(sx * 1.08, 0.0, sz * 1.08, scale=0.75, seed=int(abs(sx * 10 + sz)))

    # ==========================================================================
    # 2. WEST CRIMSON ARCHED BRIDGE & SAKURA SHRINE TERRACE
    # ==========================================================================
    steps = 14
    for i in range(steps):
        t0, t1 = i / steps, (i + 1) / steps
        x0, x1 = _lerp(-6.8, -10.8, t0), _lerp(-6.8, -10.8, t1)
        y0, y1 = bridge_arch_y(t0, 0.0, 0.28, 0.58), bridge_arch_y(t1, 0.0, 0.28, 0.58)
        buckets["vermilion"].add_quad((x1, y1, 1.85), (x0, y0, 1.85), (x0, y0, -1.85), (x1, y1, -1.85), (0,0), (0.6,0), (0.6,1.2), (0,1.2))
        buckets["vermilion"].add_quad((x1, y1 - 0.26, 1.85), (x0, y0 - 0.26, 1.85), (x0, y0, 1.85), (x1, y1, 1.85))
        buckets["vermilion"].add_quad((x0, y0 - 0.26, -1.85), (x1, y1 - 0.26, -1.85), (x1, y1, -1.85), (x0, y0, -1.85))
        for sz in (-1.82, 1.82):
            buckets["vermilion"].add_quad((x0, y0 + 0.58, sz), (x1, y1 + 0.58, sz), (x1, y1 + 0.74, sz), (x0, y0 + 0.74, sz))
            if i % 2 == 0:
                buckets["vermilion"].add_beveled_box(x0, y0 + 0.36, sz, 0.16, 0.76, 0.16, bevel=0.03)
                if i == 0 or i == steps - 2:
                    buckets["gold_metal"].add_icosa_blob(x0, y0 + 0.84, sz, 0.11, 0.13, 0.11, uv_box=(0,0,1,1), lat=3, lon=6, rough_amp=0.0)
    for px in (-7.9, -9.7):
        buckets["granite"].add_beveled_box(px, -0.5, 1.65, 0.44, 1.5, 0.44, bevel=0.06)
        buckets["granite"].add_beveled_box(px, -0.5, -1.65, 0.44, 1.5, 0.44, bevel=0.06)

    # West Sakura Shrine Terrace
    buckets["flagstone"].add_beveled_box(-13.8, 0.28 - 0.78, 0.0, 6.0, 1.56, 11.2, bevel=0.10, uv_scale=0.35)
    buckets["grass"].add_beveled_box(-15.5, 0.30, 0.0, 3.0, 0.06, 10.6, bevel=0.02, uv_scale=0.3)
    buckets["cliff"].add_beveled_box(-13.8, -1.0, 0.0, 6.4, 1.32, 11.6, bevel=0.18, uv_scale=0.22)
    add_pagoda(-14.6, 0.28, -2.9, width=3.2, depth=2.8, tiers=1, yaw=math.pi * 0.5)
    add_lantern(-11.4, 0.28, 2.35, scale=0.9)
    add_lantern(-11.4, 0.28, -2.35, scale=0.9)
    add_sakura_tree(-15.4, 0.28, 0.9, scale=1.25, seed=101)
    add_sakura_tree(-12.2, 0.28, -4.6, scale=1.15, seed=102)
    add_sakura_tree(-15.9, 0.28, -4.7, scale=1.35, seed=103)
    add_maple_tree(-13.0, 0.28, 4.7, scale=1.05, golden=False, seed=104)
    buckets["cliff"].add_icosa_blob(-14.8, 0.68, 3.6, 1.15, 0.85, 1.0, uv_box=(0,0,1,1), lat=5, lon=9, seed=201, rough_amp=0.22)
    buckets["cliff"].add_icosa_blob(-13.9, 0.50, 4.2, 0.62, 0.45, 0.58, uv_box=(0,0,1,1), lat=4, lon=8, seed=202, rough_amp=0.20)
    add_grass_tuft(-14.1, 0.28, 2.9, scale=0.9, seed=211)
    add_grass_tuft(-15.2, 0.28, -1.2, scale=0.85, seed=212)
    add_banner_pole(-11.0, 0.28, -4.2, yaw=math.pi * 0.5)
    add_banner_pole(-11.0, 0.28, 4.2, yaw=math.pi * 0.5)

    # ==========================================================================
    # 3. EAST JADE ARCHED BRIDGE & AUTUMN DOJO TERRACE
    # ==========================================================================
    for i in range(steps):
        t0, t1 = i / steps, (i + 1) / steps
        x0, x1 = _lerp(6.8, 10.8, t0), _lerp(6.8, 10.8, t1)
        y0, y1 = bridge_arch_y(t0, 0.0, 0.28, 0.58), bridge_arch_y(t1, 0.0, 0.28, 0.58)
        buckets["vermilion"].add_quad((x0, y0, 1.85), (x1, y1, 1.85), (x1, y1, -1.85), (x0, y0, -1.85), (0,0), (0.6,0), (0.6,1.2), (0,1.2))
        buckets["vermilion"].add_quad((x0, y0 - 0.26, 1.85), (x1, y1 - 0.26, 1.85), (x1, y1, 1.85), (x0, y0, 1.85))
        buckets["vermilion"].add_quad((x1, y1 - 0.26, -1.85), (x0, y0 - 0.26, -1.85), (x0, y0, -1.85), (x1, y1, -1.85))
        for sz in (-1.82, 1.82):
            buckets["jade"].add_quad((x0, y0 + 0.58, sz), (x1, y1 + 0.58, sz), (x1, y1 + 0.74, sz), (x0, y0 + 0.74, sz))
            if i % 2 == 0:
                buckets["jade"].add_beveled_box(x0, y0 + 0.36, sz, 0.16, 0.76, 0.16, bevel=0.03)
                if i == 0 or i == steps - 2:
                    buckets["gold_metal"].add_icosa_blob(x0, y0 + 0.84, sz, 0.11, 0.13, 0.11, uv_box=(0,0,1,1), lat=3, lon=6, rough_amp=0.0)
    for px in (7.9, 9.7):
        buckets["granite"].add_beveled_box(px, -0.5, 1.65, 0.44, 1.5, 0.44, bevel=0.06)
        buckets["granite"].add_beveled_box(px, -0.5, -1.65, 0.44, 1.5, 0.44, bevel=0.06)

    # East Autumn Dojo Terrace
    buckets["flagstone"].add_beveled_box(13.8, 0.28 - 0.78, 0.0, 6.0, 1.56, 11.2, bevel=0.10, uv_scale=0.35)
    buckets["grass"].add_beveled_box(15.5, 0.30, 0.0, 3.0, 0.06, 10.6, bevel=0.02, uv_scale=0.3)
    buckets["cliff"].add_beveled_box(13.8, -1.0, 0.0, 6.4, 1.32, 11.6, bevel=0.18, uv_scale=0.22)
    add_pagoda(14.6, 0.28, -2.9, width=3.2, depth=2.8, tiers=1, yaw=-math.pi * 0.5)
    add_lantern(11.4, 0.28, 2.35, scale=0.9)
    add_lantern(11.4, 0.28, -2.35, scale=0.9)
    add_maple_tree(15.4, 0.28, 0.9, scale=1.28, golden=False, seed=301)
    add_maple_tree(12.2, 0.28, -4.6, scale=1.18, golden=True, seed=302)
    add_pine_tree(15.9, 0.28, -4.6, scale=1.25)
    add_sakura_tree(13.2, 0.28, 4.7, scale=1.08, seed=304)
    buckets["cliff"].add_icosa_blob(14.8, 0.68, 3.6, 1.15, 0.85, 1.0, uv_box=(0,0,1,1), lat=5, lon=9, seed=401, rough_amp=0.22)
    buckets["cliff"].add_icosa_blob(13.9, 0.50, 4.2, 0.62, 0.45, 0.58, uv_box=(0,0,1,1), lat=4, lon=8, seed=402, rough_amp=0.20)
    add_grass_tuft(14.1, 0.28, 2.9, scale=0.9, seed=411)
    add_grass_tuft(15.2, 0.28, -1.2, scale=0.85, seed=412)
    add_banner_pole(11.0, 0.28, -4.2, yaw=math.pi * 0.5)
    add_banner_pole(11.0, 0.28, 4.2, yaw=math.pi * 0.5)

    # ==========================================================================
    # 4. NORTH GRAND STAIRCASE & UPPER SKY CITADEL SANCTUARY (y = 1.35)
    # ==========================================================================
    stair_count = 10
    for s in range(stair_count):
        t0, t1 = s / stair_count, (s + 1) / stair_count
        z0 = _lerp(-6.8, -10.8, t0)
        z1 = _lerp(-6.8, -10.8, t1)
        sy = _lerp(0.0, 1.35, t1)
        buckets["granite"].add_beveled_box(0.0, sy - 0.8, (z0 + z1) * 0.5, 5.6, 1.6, abs(z1 - z0) + 0.05, bevel=0.04, uv_scale=0.35)
    for sx in (-2.96, 2.96):
        buckets["jade"].add_beveled_box(sx, 0.62, -8.8, 0.38, 1.85, 4.2, bevel=0.06, uv_scale=0.4)
        add_lantern(sx, 1.35, -10.4, scale=0.85)

    buckets["flagstone"].add_beveled_box(0.0, 1.35 - 1.2, -14.7, 19.6, 2.4, 7.8, bevel=0.12, uv_scale=0.3)
    buckets["cliff"].add_beveled_box(0.0, -0.35, -15.2, 20.8, 3.0, 8.8, bevel=0.28, uv_scale=0.18)

    add_torii(0.0, 1.35, -10.9, span=5.2, height=4.5, yaw=0.0)
    add_pagoda(0.0, 1.35, -16.8, width=6.6, depth=4.4, tiers=2, yaw=0.0)
    add_guardian_fist(-6.8, 1.35, -12.6, side_sign=1.0)
    add_guardian_fist(6.8, 1.35, -12.6, side_sign=-1.0)

    add_banner_pole(-4.8, 1.35, -13.4)
    add_banner_pole(4.8, 1.35, -13.4)
    add_banner_pole(-8.4, 1.35, -11.3)
    add_banner_pole(8.4, 1.35, -11.3)
    add_sakura_tree(-8.2, 1.35, -15.6, scale=1.45, seed=501)
    add_sakura_tree(-5.6, 1.35, -17.2, scale=1.35, seed=502)
    add_maple_tree(8.2, 1.35, -15.6, scale=1.45, golden=False, seed=503)
    add_maple_tree(5.6, 1.35, -17.2, scale=1.35, golden=True, seed=504)
    add_railing_seg(-9.4, -10.95, -3.15, -10.95, 1.35)
    add_railing_seg(3.15, -10.95, 9.4, -10.95, 1.35)

    # ==========================================================================
    # 5. SOUTH COURTYARD APPROACH & COBBLE ROAD
    # ==========================================================================
    for s in range(7):
        t0, t1 = s / 7.0, (s + 1) / 7.0
        z0, z1 = _lerp(6.8, 9.6, t0), _lerp(6.8, 9.6, t1)
        sy = _lerp(0.0, -0.32, t1)
        buckets["cobble"].add_beveled_box(0.0, sy - 0.65, (z0 + z1) * 0.5, 5.4, 1.3, abs(z1 - z0) + 0.05, bevel=0.04, uv_scale=0.35)
    buckets["cobble"].add_beveled_box(0.0, -0.32 - 0.55, 12.1, 12.4, 1.1, 5.0, bevel=0.08, uv_scale=0.3)
    buckets["cliff"].add_beveled_box(0.0, -1.25, 12.2, 13.0, 1.0, 5.4, bevel=0.18, uv_scale=0.2)
    add_lantern(-3.4, -0.32, 10.6, scale=0.88)
    add_lantern(3.4, -0.32, 10.6, scale=0.88)
    add_lantern(-4.8, -0.32, 13.6, scale=0.88)
    add_lantern(4.8, -0.32, 13.6, scale=0.88)

    # ==========================================================================
    # 6. REFLECTIVE TURQUOISE LAKE, LOTUS PADS, WATERFALLS & SCULPTED CLIFFS
    # ==========================================================================
    # Subdivided reflective water surface for clean vertex lighting + wave normal reflections
    w_grid = 10
    w_min, w_max = -46.0, 46.0
    for ix in range(w_grid):
        for iz in range(w_grid):
            x0 = _lerp(w_min, w_max, ix / w_grid)
            x1 = _lerp(w_min, w_max, (ix + 1) / w_grid)
            z0 = _lerp(w_min, w_max, iz / w_grid)
            z1 = _lerp(w_min, w_max, (iz + 1) / w_grid)
            u0, u1 = (ix / w_grid) * 14.0, ((ix + 1) / w_grid) * 14.0
            v0, v1 = (iz / w_grid) * 14.0, ((iz + 1) / w_grid) * 14.0
            buckets["water"].add_quad(
                (x0, -0.82, z1), (x1, -0.82, z1), (x1, -0.82, z0), (x0, -0.82, z0),
                (u0, v1), (u1, v1), (u1, v0), (u0, v0), (0.0, 1.0, 0.0),
            )

    # Floating lotus lily pads & shoreline mossy boulders
    rng_lily = random.Random(606)
    for idx_l in range(34):
        ang = rng_lily.random() * 2.0 * math.pi
        rad = 8.9 + rng_lily.random() * 14.5
        lx, lz = math.cos(ang) * rad, math.sin(ang) * rad
        if abs(lz) < 2.2 and 6.2 < abs(lx) < 11.4:
            continue
        if abs(lx) < 3.6 and -11.5 < lz < 15.0:
            continue
        if idx_l % 5 == 0:
            buckets["cliff"].add_icosa_blob(lx, -0.76, lz, 0.85, 0.48, 0.78, uv_box=(0,0,1,1), lat=4, lon=7, seed=650 + idx_l, rough_amp=0.22)
        else:
            buckets["grass"].add_cylinder(lx, -0.80, -0.78, lz, 0.44 + rng_lily.random() * 0.28, 0.42, segs=9)

    # Organic Sculpted Valley Cliffs (NO MORE GIANT FLAT RECTANGULAR BOXES!)
    cliff_defs = [
        # (cx, cz, rx, ry, rz, yaw, seed)
        (-24.5, -14.0, 9.2, 8.8, 7.6, 0.25, 11),
        (24.5, -14.0, 9.2, 8.8, 7.6, -0.25, 22),
        (-13.5, -24.5, 9.4, 9.6, 6.8, 0.08, 33),
        (13.5, -24.5, 9.4, 9.6, 6.8, -0.08, 44),
        (0.0, -29.0, 11.5, 11.4, 7.2, 0.0, 55),
        (-28.5, 3.0, 7.8, 5.4, 11.2, 0.12, 66),
        (28.5, 3.0, 7.8, 5.4, 11.2, -0.12, 77),
        (-22.5, 20.5, 9.0, 4.5, 7.0, -0.30, 88),
        (22.5, 20.5, 9.0, 4.5, 7.0, 0.30, 99),
    ]
    for cx, cz, rx, ry, rz, yaw, sd in cliff_defs:
        buckets["cliff"].add_sculpted_cliff_mass(cx, cz, rx, ry, rz, yaw=yaw, seed=sd, grass_bucket=buckets["grass"])

    # Twin Multi-Segment Curved Cascading Waterfalls + Rocky Flanks + Foam Rings
    for wx in (-13.5, 13.5):
        wf_segs = 8
        for k in range(wf_segs):
            t0, t1 = k / wf_segs, (k + 1) / wf_segs
            y0 = _lerp(8.5, -0.82, t0 * t0 * 0.4 + t0 * 0.6)
            y1 = _lerp(8.5, -0.82, t1 * t1 * 0.4 + t1 * 0.6)
            z0 = _lerp(-19.5, -18.2, t0 ** 0.7)
            z1 = _lerp(-19.5, -18.2, t1 ** 0.7)
            w0 = _lerp(1.55, 2.05, t0)
            w1 = _lerp(1.55, 2.05, t1)
            buckets["waterfall"].add_quad(
                (wx - w1, y1, z1), (wx + w1, y1, z1),
                (wx + w0, y0, z0), (wx - w0, y0, z0),
                (0.0, t1 * 2.4), (1.0, t1 * 2.4), (1.0, t0 * 2.4), (0.0, t0 * 2.4),
            )
        buckets["waterfall"].add_cylinder(wx, -0.80, -0.72, -18.1, 2.75, 2.05, segs=14)
        buckets["cliff"].add_icosa_blob(wx - 2.3, 0.1, -18.6, 1.3, 1.4, 1.2, uv_box=(0,0,1,1), lat=4, lon=7, seed=int(abs(wx*5)), rough_amp=0.25)
        buckets["cliff"].add_icosa_blob(wx + 2.3, 0.1, -18.6, 1.3, 1.4, 1.2, uv_box=(0,0,1,1), lat=4, lon=7, seed=int(abs(wx*7)), rough_amp=0.25)

    # Background traditional watchtowers & sanctuary pavilions perched on sculpted cliffs
    add_pagoda(-22.5, 7.6, -12.5, width=4.0, depth=3.6, tiers=2, yaw=0.4)
    add_pagoda(22.5, 7.6, -12.5, width=4.0, depth=3.6, tiers=2, yaw=-0.4)
    add_pagoda(-26.0, 4.0, 3.0, width=3.6, depth=3.0, tiers=1, yaw=1.4)
    add_pagoda(26.0, 4.0, 3.0, width=3.6, depth=3.0, tiers=1, yaw=-1.4)

    # Rich Multi-Biome Surrounding Forest (dark-bark Sakura, Crimson Maple, Emerald Pine, Golden Ginkgo)
    rng_tree = random.Random(777)
    forest_zones = [
        (-22.0, -16.5, 7.6, 10),
        (22.0, -16.5, 7.6, 10),
        (-26.5, -1.5, 4.0, 8),
        (26.5, -1.5, 4.0, 8),
        (-13.5, -24.5, 8.4, 9),
        (13.5, -24.5, 8.4, 9),
        (0.0, -29.0, 10.2, 9),
        (-22.5, 20.0, 3.2, 6),
        (22.5, 20.0, 3.2, 6),
    ]
    tseed = 1000
    for fcx, fcz, fy, count in forest_zones:
        for _ in range(count):
            tx = fcx + (rng_tree.random() - 0.5) * 9.5
            tz = fcz + (rng_tree.random() - 0.5) * 7.8
            sc = 1.12 + rng_tree.random() * 0.85
            pick = rng_tree.random()
            if pick < 0.38:
                add_pine_tree(tx, fy, tz, scale=sc)
            elif pick < 0.64:
                add_sakura_tree(tx, fy, tz, scale=sc * 0.92, seed=tseed)
            elif pick < 0.84:
                add_maple_tree(tx, fy, tz, scale=sc * 0.92, golden=False, seed=tseed)
            else:
                add_maple_tree(tx, fy, tz, scale=sc * 0.92, golden=True, seed=tseed)
            tseed += 1

    # ==========================================================================
    # 7. MULTI-RIDGE SCULPTED SNOW-CAPPED ALPINE MOUNTAIN RANGE
    # ==========================================================================
    mtn_segs = 44
    rng_mtn = random.Random(888)
    ridge_pts = []
    for i in range(mtn_segs):
        a = (i / mtn_segs) * 2.0 * math.pi
        rad_m = 52.0 + rng_mtn.random() * 14.0
        peak_h = 15.0 + rng_mtn.random() * 16.0
        if i % 2 == 1:
            peak_h *= 0.68  # alternating saddles and jagged peaks!
        if math.sin(a) > 0.62:
            peak_h *= 0.58  # keep southern camera horizon luminous
        ridge_pts.append((a, rad_m, peak_h))

    for i in range(mtn_segs):
        a0, r0, h0 = ridge_pts[i]
        a1, r1, h1 = ridge_pts[(i + 1) % mtn_segs]
        am = (a0 + a1) * 0.5 if i < mtn_segs - 1 else (a0 + 2.0 * math.pi / mtn_segs * 0.5)
        hm = max(h0, h1) * (0.85 + rng_mtn.random() * 0.25)
        rm = (r0 + r1) * 0.5 - 2.2
        b0 = (math.cos(a0) * (r0 - 6.0), -1.8, math.sin(a0) * (r0 - 6.0))
        b1 = (math.cos(a1) * (r1 - 6.0), -1.8, math.sin(a1) * (r1 - 6.0))
        m0 = (math.cos(a0) * r0, h0 * 0.45, math.sin(a0) * r0)
        m1 = (math.cos(a1) * r1, h1 * 0.45, math.sin(a1) * r1)
        pk = (math.cos(am) * (rm + 4.5), hm, math.sin(am) * (rm + 4.5))
        # Lower rocky foothill quad + upper snow-capped peak tris
        buckets["mountain"].add_quad(b0, b1, m1, m0, (0.0, 1.0), (1.0, 1.0), (1.0, 0.52), (0.0, 0.52))
        buckets["mountain"].add_tri(m0, m1, pk, (0.0, 0.52), (1.0, 0.52), (0.5, 0.0))

    # ==========================================================================
    # 8. 360-DEGREE GOLDEN-HOUR ALPINE SKY DOME
    # ==========================================================================
    sky_r = 98.0
    sky_lat, sky_lon = 14, 28
    srings = []
    for i in range(sky_lat + 1):
        phi = (i / sky_lat) * math.pi
        sp, cp = math.sin(phi), math.cos(phi)
        row = []
        for j in range(sky_lon + 1):
            theta = (j / sky_lon) * 2.0 * math.pi
            nx = sp * math.cos(theta)
            ny = cp
            nz = sp * math.sin(theta)
            row.append((nx * sky_r, ny * sky_r + 2.0, nz * sky_r, -nx, -ny, -nz, j / sky_lon, i / sky_lat))
        srings.append(row)
    sky_b = buckets["sky"]
    for i in range(sky_lat):
        for j in range(sky_lon):
            a = srings[i][j]
            b = srings[i][j + 1]
            c = srings[i + 1][j + 1]
            d = srings[i + 1][j]
            base = len(sky_b.pos) // 3
            for v in (a, b, c, d):
                sky_b.pos.extend((v[0], v[1], v[2]))
                sky_b.nrm.extend((v[3], v[4], v[5]))
                sky_b.uv.extend((v[6], v[7]))
            sky_b.idx.extend((base, base + 1, base + 2, base, base + 2, base + 3))

    return buckets

# ==============================================================================
# Pack GLB Binary (glTF 2.0 with Normal + ORM + TANGENT)
# ==============================================================================

def pack_glb(buckets: dict, textures: dict, out_path: str):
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
        offset = len(bin_data)
        bin_data.extend(raw)
        bv = {"buffer": 0, "byteOffset": offset, "byteLength": len(raw)}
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

    # Material PBR definitions: key -> (metallicFactor, roughnessFactor, doubleSided, unlit, emissive, normalScale)
    mat_specs = {
        "flagstone":  (0.05, 0.92, False, False, None, 1.0),
        "medallion":  (1.00, 1.00, False, False, [0.06, 0.05, 0.03], 0.9),
        "grass":      (0.00, 1.00, True,  False, None, 0.85),
        "cliff":      (0.04, 1.00, False, False, None, 1.25),
        "cobble":     (0.04, 1.00, False, False, None, 1.15),
        "vermilion":  (0.35, 1.00, True,  False, None, 0.70),
        "wood_bark":  (0.00, 1.00, False, False, None, 1.25),
        "roof":       (0.25, 1.00, True,  False, None, 1.15),
        "water":      (0.18, 0.92, False, False, [0.01, 0.04, 0.06], 0.90),
        "foliage":    (0.00, 1.00, True,  False, None, 0.85),
        "shoji":      (0.00, 1.00, True,  False, [0.46, 0.34, 0.14], 0.8),
        "jade":       (0.22, 1.00, False, False, None, 0.8),
        "granite":    (0.05, 1.00, False, False, None, 1.0),
        "waterfall":  (0.10, 0.90, True,  False, [0.14, 0.24, 0.30], 0.95),
        "mountain":   (0.00, 1.00, True,  False, None, 1.10),
        "banner":     (0.60, 1.00, True,  False, None, 0.7),
        "gold_metal": (1.00, 1.00, True,  False, None, 0.6),
        "sky":        (0.00, 1.00, True,  True,  None, 0.0),
    }

    mat_index = {}
    has_tangents = {}
    for name in buckets.keys():
        if len(buckets[name].idx) == 0:
            continue
        metallic, roughness, ds, unlit, emissive, nscale = mat_specs[name]
        tex_entry = textures[name]
        if unlit:
            tex_id = add_png_tex(tex_entry, f"tex_{name}")
            mat = {
                "name": f"mat_{name}",
                "pbrMetallicRoughness": {
                    "baseColorTexture": {"index": tex_id},
                    "metallicFactor": metallic,
                    "roughnessFactor": roughness,
                },
                "doubleSided": ds,
                "extensions": {"KHR_materials_unlit": {}},
            }
            has_tangents[name] = False
        else:
            albedo_png, normal_png, orm_png = tex_entry
            tex_alb = add_png_tex(albedo_png, f"tex_{name}_albedo")
            tex_nrm = add_png_tex(normal_png, f"tex_{name}_normal")
            tex_orm = add_png_tex(orm_png, f"tex_{name}_orm")
            mat = {
                "name": f"mat_{name}",
                "pbrMetallicRoughness": {
                    "baseColorTexture": {"index": tex_alb},
                    "metallicRoughnessTexture": {"index": tex_orm},
                    "metallicFactor": metallic,
                    "roughnessFactor": roughness,
                },
                "normalTexture": {"index": tex_nrm, "scale": nscale},
                "occlusionTexture": {"index": tex_orm, "strength": 0.85},
                "doubleSided": ds,
            }
            if emissive is not None:
                mat["emissiveFactor"] = emissive
            has_tangents[name] = True
        mat_index[name] = len(materials)
        materials.append(mat)

    sky_primitives = []
    total_tris = 0
    for name, b in buckets.items():
        if len(b.idx) == 0:
            continue
        pos_f = struct.pack(f"<{len(b.pos)}f", *b.pos)
        nrm_f = struct.pack(f"<{len(b.nrm)}f", *b.nrm)
        uv_f = struct.pack(f"<{len(b.uv)}f", *b.uv)
        idx_u = struct.pack(f"<{len(b.idx)}I", *b.idx)

        n_verts = len(b.pos) // 3
        xs, ys, zs = b.pos[0::3], b.pos[1::3], b.pos[2::3]
        p_min = [min(xs), min(ys), min(zs)]
        p_max = [max(xs), max(ys), max(zs)]

        bv_pos = add_view(pos_f, 34962)
        bv_nrm = add_view(nrm_f, 34962)
        bv_uv = add_view(uv_f, 34962)
        bv_idx = add_view(idx_u, 34963)

        acc_pos = len(accessors)
        accessors.append({"bufferView": bv_pos, "componentType": 5126, "count": n_verts, "type": "VEC3", "min": p_min, "max": p_max})
        acc_nrm = len(accessors)
        accessors.append({"bufferView": bv_nrm, "componentType": 5126, "count": n_verts, "type": "VEC3"})
        acc_uv = len(accessors)
        accessors.append({"bufferView": bv_uv, "componentType": 5126, "count": n_verts, "type": "VEC2"})
        acc_idx = len(accessors)
        accessors.append({"bufferView": bv_idx, "componentType": 5125, "count": len(b.idx), "type": "SCALAR"})

        attrs = {"POSITION": acc_pos, "NORMAL": acc_nrm, "TEXCOORD_0": acc_uv}
        if has_tangents.get(name, False):
            tangents = b.compute_tangents()
            tan_f = struct.pack(f"<{len(tangents)}f", *tangents)
            bv_tan = add_view(tan_f, 34962)
            acc_tan = len(accessors)
            accessors.append({"bufferView": bv_tan, "componentType": 5126, "count": n_verts, "type": "VEC4"})
            attrs["TANGENT"] = acc_tan

        prim = {
            "attributes": attrs,
            "indices": acc_idx,
            "material": mat_index[name],
        }
        if name == "sky":
            sky_primitives.append(prim)
        else:
            primitives.append(prim)
        total_tris += len(b.idx) // 3

    nodes = [{"name": "ArenaRoot", "mesh": 0}]
    meshes = [{"name": "SakuraSkyCitadelMesh", "primitives": primitives}]
    scene_nodes = [0]
    if sky_primitives:
        nodes.append({"name": "SkyDome", "mesh": 1})
        meshes.append({"name": "SkyDomeMesh", "primitives": sky_primitives})
        scene_nodes.append(1)

    gltf = {
        "asset": {"version": "2.0", "generator": "AnimeLegends PBR SakuraSkyCitadel Generator v2"},
        "extensionsUsed": ["KHR_materials_unlit"],
        "scene": 0,
        "scenes": [{"name": "SakuraSkyCitadel", "nodes": scene_nodes}],
        "nodes": nodes,
        "meshes": meshes,
        "samplers": [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}],
        "images": images,
        "textures": gltf_textures,
        "materials": materials,
        "accessors": accessors,
        "bufferViews": buffer_views,
        "buffers": [{"byteLength": len(bin_data)}],
    }

    json_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    jpad = (-len(json_bytes)) % 4
    if jpad:
        json_bytes += b" " * jpad
    bpad = (-len(bin_data)) % 4
    if bpad:
        bin_data.extend(b"\x00" * bpad)

    total_len = 12 + 8 + len(json_bytes) + 8 + len(bin_data)
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total_len))
        f.write(struct.pack("<II", len(json_bytes), 0x4E4F534A))
        f.write(json_bytes)
        f.write(struct.pack("<II", len(bin_data), 0x004E4942))
        f.write(bin_data)

    print(f"Generated {out_path}")
    print(f"  Size: {total_len:,} bytes ({total_len/1024:.1f} KB)")
    print(f"  Primitives (draw calls): {len(primitives)}")
    print(f"  Embedded PNG textures (Albedo+Normal+ORM): {len(images)}")
    print(f"  Total triangles: {total_tris:,}")

def main():
    print("Baking procedural anime PBR Albedo + Normal + ORM textures...")
    textures = build_textures()
    print("Sculpting Sakura Sky Citadel 3D geometry...")
    buckets = build_scene()
    out_path = "app/src/main/assets/environments/ancient_sky_temple.glb"
    pack_glb(buckets, textures, out_path)

if __name__ == "__main__":
    main()

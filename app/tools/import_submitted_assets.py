#!/usr/bin/env python3
"""
Processes, optimizes, and integrates all user-submitted 3D character models,
architectural map GLBs, Demo Scene (.fbx/.blend), and Window Textures (.zip)
into Android Filament-compatible glTF 2.0 binary (.glb) assets under
app/src/main/assets/, while archiving raw originals in imported_assets/.
"""

import io
import json
import math
import os
import shutil
import struct
import subprocess
import tempfile
import zipfile
import zlib

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ASSETS_DIR = os.path.join(ROOT, "app", "src", "main", "assets")
MODELS_DIR = os.path.join(ASSETS_DIR, "models")
ENVS_DIR = os.path.join(ASSETS_DIR, "environments")
ARCHIVE_DIR = os.path.join(ROOT, "imported_assets")

SRC_HINA = "3d_anime_character_girl_for_blender.glb"
SRC_HARUKA = "rigged_anime_girl_outfits__facial_expressions.glb"
SRC_AIKO = "rigged_anime_japanese_high_school_girl.glb"
SRC_PALACE = "chinese-palace-hall.glb"
SRC_CITY_BLDG = "realistic-city-building.glb"
SRC_DEMO_ZIP = "Demo Scene.zip"
SRC_WINDOW_ZIP = "Window Textures.zip"


def src_path(filename: str) -> str:
    p_root = os.path.join(ROOT, filename)
    if os.path.exists(p_root):
        return p_root
    p_arch = os.path.join(ARCHIVE_DIR, filename)
    if os.path.exists(p_arch):
        return p_arch
    raise FileNotFoundError(f"Missing submitted asset: {filename}")


def read_glb(path: str):
    with open(path, "rb") as f:
        data = f.read()
    magic, ver, total_len = struct.unpack("<III", data[:12])
    assert magic == 0x46546C67 and ver == 2, f"Invalid GLB: {path}"
    c0_len, c0_type = struct.unpack("<II", data[12:20])
    assert c0_type == 0x4E4F534A
    gltf = json.loads(data[20:20 + c0_len].decode("utf-8").rstrip("\x00 "))
    c1_off = 20 + c0_len
    if c1_off + 8 <= len(data):
        c1_len, c1_type = struct.unpack("<II", data[c1_off:c1_off + 8])
        assert c1_type == 0x004E4942
        bin_data = bytearray(data[c1_off + 8:c1_off + 8 + c1_len])
    else:
        bin_data = bytearray()
    return gltf, bin_data


def write_glb(gltf: dict, bin_data: bytearray, out_path: str):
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


def resize_image_bytes(raw_bytes: bytes, mime: str, max_dim: int, to_jpeg: bool, quality: int = 88) -> tuple[bytes, str]:
    ext_in = ".png" if "png" in mime else ".jpg"
    ext_out = ".jpg" if to_jpeg else ".png"
    out_mime = "image/jpeg" if to_jpeg else "image/png"
    with tempfile.TemporaryDirectory() as td:
        p_in = os.path.join(td, f"in{ext_in}")
        p_out = os.path.join(td, f"out{ext_out}")
        with open(p_in, "wb") as f:
            f.write(raw_bytes)
        cmd = ["convert", p_in, "-resize", f"{max_dim}x{max_dim}>"]
        if to_jpeg:
            cmd += ["-quality", str(quality), "-strip"]
        else:
            cmd += ["-strip"]
        cmd.append(p_out)
        subprocess.run(cmd, check=True)
        with open(p_out, "rb") as f:
            return f.read(), out_mime


def repack_glb_with_resized_images(src_file: str, out_path: str, max_dim: int = 1024, force_jpeg_rgb: bool = True, jpeg_quality: int = 88):
    gltf, bin_data = read_glb(src_file)
    bvs = gltf.get("bufferViews", [])
    imgs = gltf.get("images", [])
    img_bv_set = set()
    img_replacements = {}
    for idx, im in enumerate(imgs):
        bv_idx = im.get("bufferView")
        if bv_idx is None:
            continue
        img_bv_set.add(bv_idx)
        bv = bvs[bv_idx]
        off = bv.get("byteOffset", 0)
        raw = bytes(bin_data[off:off + bv["byteLength"]])
        mime = im.get("mimeType", "image/png")
        has_alpha = False
        if raw[:8] == b"\x89PNG\r\n\x1a\n" and len(raw) >= 26:
            ctype = raw[25]
            has_alpha = ctype in (4, 6)
        to_jpeg = (force_jpeg_rgb and not has_alpha) or mime == "image/jpeg"
        new_bytes, new_mime = resize_image_bytes(raw, mime, max_dim, to_jpeg=to_jpeg, quality=jpeg_quality)
        if len(new_bytes) < len(raw) or max_dim < 2048:
            img_replacements[bv_idx] = new_bytes
            im["mimeType"] = new_mime

    # Rebuild compact binary buffer preserving alignment
    new_bin = bytearray()
    for bvi, bv in enumerate(bvs):
        pad = (-len(new_bin)) % 4
        if pad:
            new_bin.extend(b"\x00" * pad)
        new_off = len(new_bin)
        if bvi in img_replacements:
            chunk = img_replacements[bvi]
        else:
            old_off = bv.get("byteOffset", 0)
            chunk = bytes(bin_data[old_off:old_off + bv["byteLength"]])
        new_bin.extend(chunk)
        bv["byteOffset"] = new_off
        bv["byteLength"] = len(chunk)

    gltf["buffers"][0]["byteLength"] = len(new_bin)
    write_glb(gltf, new_bin, out_path)
    print(f"Wrote {out_path}: {os.path.getsize(out_path):,} bytes (images={len(imgs)})")


def extract_haruka_mech(src_file: str, out_path: str):
    """
    rigged_anime_girl_outfits__facial_expressions.glb bundles 4 overlapping rigs,
    three at 0.0079x (1cm) scale and 'MECH RIG' at full 1.61m combat scale (53 bones, Take 01 clip).
    Isolate 'MECH RIG' cleanly into a standalone self-contained glTF 2.0 character GLB
    so Filament renders crisp armor, eyes, visor glow & Take 01 motion without 1cm ghosts.
    """
    gltf, bin_data = read_glb(src_file)
    nodes = gltf["nodes"]

    # Gather kept nodes: [0] Sketchfab_model -> [1] Root -> [64] MECH RIG subtree
    keep_nodes = []
    def collect(ni):
        keep_nodes.append(ni)
        for c in nodes[ni].get("children", []):
            collect(c)

    keep_nodes.extend([0, 1])
    collect(64)
    keep_nodes = sorted(set(keep_nodes))
    node_map = {old: new for new, old in enumerate(keep_nodes)}

    # Gather referenced meshes, skins, materials, textures, images, accessors
    used_meshes = sorted({nodes[i]["mesh"] for i in keep_nodes if "mesh" in nodes[i]})
    used_skins = sorted({nodes[i]["skin"] for i in keep_nodes if "skin" in nodes[i]})
    mesh_map = {old: new for new, old in enumerate(used_meshes)}
    skin_map = {old: new for new, old in enumerate(used_skins)}

    used_mats = set()
    used_accs = set()
    for mi in used_meshes:
        for p in gltf["meshes"][mi]["primitives"]:
            if "material" in p:
                used_mats.add(p["material"])
            if "indices" in p:
                used_accs.add(p["indices"])
            for acc in p["attributes"].values():
                used_accs.add(acc)
    for si in used_skins:
        sk = gltf["skins"][si]
        if "inverseBindMatrices" in sk:
            used_accs.add(sk["inverseBindMatrices"])

    # Animations: keep only channels targeting kept nodes
    new_anims = []
    for anim in gltf.get("animations", []):
        kept_ch = []
        used_samplers = set()
        for ch in anim["channels"]:
            if ch["target"]["node"] in node_map:
                kept_ch.append(ch)
                used_samplers.add(ch["sampler"])
        if kept_ch:
            sampler_list = sorted(used_samplers)
            s_map = {old: new for new, old in enumerate(sampler_list)}
            new_samplers = []
            for si in sampler_list:
                s = dict(anim["samplers"][si])
                used_accs.add(s["input"])
                used_accs.add(s["output"])
                new_samplers.append(s)
            new_channels = []
            for ch in kept_ch:
                c2 = json.loads(json.dumps(ch))
                c2["sampler"] = s_map[ch["sampler"]]
                c2["target"]["node"] = node_map[ch["target"]["node"]]
                new_channels.append(c2)
            new_anims.append({"name": anim.get("name", "idle"), "samplers": new_samplers, "channels": new_channels})

    mat_list = sorted(used_mats)
    mat_map = {old: new for new, old in enumerate(mat_list)}
    used_texs = set()
    for mi in mat_list:
        m_str = json.dumps(gltf["materials"][mi])
        mat_obj = gltf["materials"][mi]
        def collect_tex(obj):
            if isinstance(obj, dict):
                if "index" in obj and set(obj.keys()) & {"index"} and ("texCoord" in obj or len(obj) <= 3):
                    # TextureInfo check via parent keys below
                    pass
                for k, v in obj.items():
                    if k.endswith("Texture") and isinstance(v, dict) and "index" in v:
                        used_texs.add(v["index"])
                    else:
                        collect_tex(v)
            elif isinstance(obj, list):
                for item in obj:
                    collect_tex(item)
        collect_tex(mat_obj)

    tex_list = sorted(used_texs)
    tex_map = {old: new for new, old in enumerate(tex_list)}
    used_imgs = sorted({gltf["textures"][ti]["source"] for ti in tex_list})
    img_map = {old: new for new, old in enumerate(used_imgs)}

    acc_list = sorted(used_accs)
    acc_map = {old: new for new, old in enumerate(acc_list)}
    used_bvs = sorted({gltf["accessors"][ai]["bufferView"] for ai in acc_list} |
                      {gltf["images"][ii]["bufferView"] for ii in used_imgs if "bufferView" in gltf["images"][ii]})
    bv_map = {old: new for new, old in enumerate(used_bvs)}

    new_bin = bytearray()
    new_bvs = []
    for old_bvi in used_bvs:
        bv = dict(gltf["bufferViews"][old_bvi])
        pad = (-len(new_bin)) % 4
        if pad:
            new_bin.extend(b"\x00" * pad)
        old_off = bv.get("byteOffset", 0)
        chunk = bytes(bin_data[old_off:old_off + bv["byteLength"]])
        bv["byteOffset"] = len(new_bin)
        bv["buffer"] = 0
        new_bin.extend(chunk)
        new_bvs.append(bv)

    new_accs = []
    for ai in acc_list:
        a = json.loads(json.dumps(gltf["accessors"][ai]))
        a["bufferView"] = bv_map[a["bufferView"]]
        new_accs.append(a)

    new_imgs = []
    for ii in used_imgs:
        im = json.loads(json.dumps(gltf["images"][ii]))
        if "bufferView" in im:
            im["bufferView"] = bv_map[im["bufferView"]]
        new_imgs.append(im)

    new_texs = []
    for ti in tex_list:
        t = json.loads(json.dumps(gltf["textures"][ti]))
        t["source"] = img_map[t["source"]]
        new_texs.append(t)

    def remap_mat_tex(obj):
        if isinstance(obj, dict):
            out = {}
            for k, v in obj.items():
                if k.endswith("Texture") and isinstance(v, dict) and "index" in v:
                    v2 = dict(v)
                    v2["index"] = tex_map[v["index"]]
                    out[k] = v2
                else:
                    out[k] = remap_mat_tex(v)
            return out
        if isinstance(obj, list):
            return [remap_mat_tex(x) for x in obj]
        return obj

    new_mats = [remap_mat_tex(gltf["materials"][mi]) for mi in mat_list]

    new_meshes = []
    for mi in used_meshes:
        m = json.loads(json.dumps(gltf["meshes"][mi]))
        for p in m["primitives"]:
            if "material" in p:
                p["material"] = mat_map[p["material"]]
            if "indices" in p:
                p["indices"] = acc_map[p["indices"]]
            p["attributes"] = {k: acc_map[v] for k, v in p["attributes"].items()}
        new_meshes.append(m)

    new_skins = []
    for si in used_skins:
        sk = json.loads(json.dumps(gltf["skins"][si]))
        sk["joints"] = [node_map[j] for j in sk["joints"]]
        if "inverseBindMatrices" in sk:
            sk["inverseBindMatrices"] = acc_map[sk["inverseBindMatrices"]]
        new_skins.append(sk)

    new_nodes = []
    for ni in keep_nodes:
        n = json.loads(json.dumps(nodes[ni]))
        if ni == 1:
            n["children"] = [node_map[64]]
        elif "children" in n:
            n["children"] = [node_map[c] for c in n["children"] if c in node_map]
        if "mesh" in n:
            n["mesh"] = mesh_map[n["mesh"]]
        if "skin" in n:
            n["skin"] = skin_map[n["skin"]]
        new_nodes.append(n)

    out_gltf = {
        "asset": {"version": "2.0", "generator": "AnimeLegends Haruka Mech Extractor"},
        "scene": 0,
        "scenes": [{"name": "HarukaMech", "nodes": [0]}],
        "nodes": new_nodes,
        "meshes": new_meshes,
        "skins": new_skins,
        "animations": new_anims,
        "samplers": gltf.get("samplers", []),
        "images": new_imgs,
        "textures": new_texs,
        "materials": new_mats,
        "accessors": new_accs,
        "bufferViews": new_bvs,
        "buffers": [{"byteLength": len(new_bin)}],
    }
    if "extensionsUsed" in gltf:
        out_gltf["extensionsUsed"] = gltf["extensionsUsed"]
    write_glb(out_gltf, new_bin, out_path)
    print(f"Wrote {out_path}: {os.path.getsize(out_path):,} bytes (nodes={len(new_nodes)}, meshes={len(new_meshes)})")


# ==============================================================================
# Pure Geometry Builder & SkyDome Helper for New 3D Arenas
# ==============================================================================

class SimpleMeshBucket:
    def __init__(self):
        self.pos = []
        self.nrm = []
        self.uv = []
        self.idx = []

    def add_quad(self, p0, p1, p2, p3, u0=(0,0), u1=(1,0), u2=(1,1), u3=(0,1), normal=None):
        if normal is None:
            ax, ay, az = p1[0]-p0[0], p1[1]-p0[1], p1[2]-p0[2]
            bx, by, bz = p2[0]-p0[0], p2[1]-p0[1], p2[2]-p0[2]
            nx, ny, nz = ay*bz - az*by, az*bx - ax*bz, ax*by - ay*bx
            ln = math.sqrt(nx*nx + ny*ny + nz*nz) or 1.0
            normal = (nx/ln, ny/ln, nz/ln)
        base = len(self.pos) // 3
        for p, u in ((p0, u0), (p1, u1), (p2, u2), (p3, u3)):
            self.pos.extend(p)
            self.nrm.extend(normal)
            self.uv.extend(u)
        self.idx.extend([base, base+1, base+2, base, base+2, base+3])

    def add_box(self, x0, x1, y0, y1, z0, z1, uv_scale=0.25):
        sx = abs(x1 - x0) * uv_scale
        sy = abs(y1 - y0) * uv_scale
        sz = abs(z1 - z0) * uv_scale
        # Top (+Y)
        self.add_quad((x0,y1,z1), (x1,y1,z1), (x1,y1,z0), (x0,y1,z0), (0,0), (sx,0), (sx,sz), (0,sz), (0,1,0))
        # Bottom (-Y)
        self.add_quad((x0,y0,z0), (x1,y0,z0), (x1,y0,z1), (x0,y0,z1), (0,0), (sx,0), (sx,sz), (0,sz), (0,-1,0))
        # Front (+Z)
        self.add_quad((x0,y0,z1), (x1,y0,z1), (x1,y1,z1), (x0,y1,z1), (0,0), (sx,0), (sx,sy), (0,sy), (0,0,1))
        # Back (-Z)
        self.add_quad((x1,y0,z0), (x0,y0,z0), (x0,y1,z0), (x1,y1,z0), (0,0), (sx,0), (sx,sy), (0,sy), (0,0,-1))
        # Right (+X)
        self.add_quad((x1,y0,z1), (x1,y0,z0), (x1,y1,z0), (x1,y1,z1), (0,0), (sz,0), (sz,sy), (0,sy), (1,0,0))
        # Left (-X)
        self.add_quad((x0,y0,z0), (x0,y0,z1), (x0,y1,z1), (x0,y1,z0), (0,0), (sz,0), (sz,sy), (0,sy), (-1,0,0))

    def add_cylinder(self, cx, cz, y0, y1, r, segs=12):
        base_top = len(self.pos) // 3
        for i in range(segs):
            a0 = 2.0 * math.pi * i / segs
            a1 = 2.0 * math.pi * (i + 1) / segs
            x0, z0 = cx + math.cos(a0)*r, cz + math.sin(a0)*r
            x1, z1 = cx + math.cos(a1)*r, cz + math.sin(a1)*r
            nx, nz = math.cos((a0+a1)*0.5), math.sin((a0+a1)*0.5)
            self.add_quad((x0,y0,z0), (x1,y0,z1), (x1,y1,z1), (x0,y1,z0),
                          (i/segs, 0), ((i+1)/segs, 0), ((i+1)/segs, 1), (i/segs, 1), (nx, 0, nz))

    def add_dome(self, radius=92.0, rings=12, segs=24):
        for r_i in range(rings):
            phi0 = -0.35 * math.pi + (0.85 * math.pi) * (r_i / rings)
            phi1 = -0.35 * math.pi + (0.85 * math.pi) * ((r_i + 1) / rings)
            y0, cr0 = math.sin(phi0)*radius, math.cos(phi0)*radius
            y1, cr1 = math.sin(phi1)*radius, math.cos(phi1)*radius
            v0, v1 = r_i / rings, (r_i + 1) / rings
            for s_i in range(segs):
                th0 = 2.0 * math.pi * s_i / segs
                th1 = 2.0 * math.pi * (s_i + 1) / segs
                p00 = (cr0*math.cos(th0), y0, cr0*math.sin(th0))
                p10 = (cr0*math.cos(th1), y0, cr0*math.sin(th1))
                p11 = (cr1*math.cos(th1), y1, cr1*math.sin(th1))
                p01 = (cr1*math.cos(th0), y1, cr1*math.sin(th0))
                # Inward normal
                nx, ny, nz = -math.cos(phi0)*math.cos(th0), -math.sin(phi0), -math.cos(phi0)*math.sin(th0)
                self.add_quad(p10, p00, p01, p11, ((s_i+1)/segs, v0), (s_i/segs, v0), (s_i/segs, v1), ((s_i+1)/segs, v1), (nx, ny, nz))


def make_solid_png_jpeg(w, h, fn, jpeg=True, quality=86):
    # Encode PPM in memory then convert via ImageMagick to fast PNG/JPEG
    ppm_header = f"P6\n{w} {h}\n255\n".encode("ascii")
    buf = bytearray(w * h * 3)
    idx = 0
    for y in range(h):
        v = (y + 0.5) / h
        for x in range(w):
            u = (x + 0.5) / w
            r, g, b = fn(u, v)
            buf[idx] = max(0, min(255, int(r * 255)))
            buf[idx+1] = max(0, min(255, int(g * 255)))
            buf[idx+2] = max(0, min(255, int(b * 255)))
            idx += 3
    ext = ".jpg" if jpeg else ".png"
    with tempfile.TemporaryDirectory() as td:
        p_in = os.path.join(td, "tex.ppm")
        p_out = os.path.join(td, f"tex{ext}")
        with open(p_in, "wb") as f:
            f.write(ppm_header + buf)
        cmd = ["convert", p_in]
        if jpeg:
            cmd += ["-quality", str(quality), "-strip"]
        else:
            cmd += ["-strip"]
        cmd.append(p_out)
        subprocess.run(cmd, check=True)
        with open(p_out, "rb") as f:
            return f.read(), ("image/jpeg" if jpeg else "image/png")


def append_bucket_to_gltf(gltf: dict, bin_data: bytearray, name: str, bucket: SimpleMeshBucket, mat_def: dict, textures_to_add: list[tuple[bytes, str]], parent_mesh_idx: int = None, node_name: str = None, node_transform: dict = None):
    if not bucket.idx:
        return
    def add_view(raw: bytes, target: int = None) -> int:
        pad = (-len(bin_data)) % 4
        if pad:
            bin_data.extend(b"\x00" * pad)
        off = len(bin_data)
        bin_data.extend(raw)
        bv = {"buffer": 0, "byteOffset": off, "byteLength": len(raw)}
        if target is not None:
            bv["target"] = target
        gltf["bufferViews"].append(bv)
        return len(gltf["bufferViews"]) - 1

    # Add images/textures referenced
    tex_ids = []
    for img_bytes, mime in textures_to_add:
        bvi = add_view(img_bytes)
        ii = len(gltf["images"])
        gltf["images"].append({"bufferView": bvi, "mimeType": mime, "name": f"{name}_img_{ii}"})
        ti = len(gltf["textures"])
        gltf["textures"].append({"source": ii, "sampler": 0})
        tex_ids.append(ti)

    mat = json.loads(json.dumps(mat_def))
    # Replace placeholder "$TEX0" etc.
    def resolve_tex(obj):
        if isinstance(obj, dict):
            return {k: resolve_tex(v) for k, v in obj.items()}
        if isinstance(obj, list):
            return [resolve_tex(x) for x in obj]
        if isinstance(obj, str) and obj.startswith("$TEX"):
            return tex_ids[int(obj[4:])]
        return obj
    mat = resolve_tex(mat)
    mat_idx = len(gltf["materials"])
    gltf["materials"].append(mat)

    n_verts = len(bucket.pos) // 3
    xs, ys, zs = bucket.pos[0::3], bucket.pos[1::3], bucket.pos[2::3]
    bv_pos = add_view(struct.pack(f"<{len(bucket.pos)}f", *bucket.pos), 34962)
    bv_nrm = add_view(struct.pack(f"<{len(bucket.nrm)}f", *bucket.nrm), 34962)
    bv_uv = add_view(struct.pack(f"<{len(bucket.uv)}f", *bucket.uv), 34962)
    bv_idx = add_view(struct.pack(f"<{len(bucket.idx)}I", *bucket.idx), 34963)

    acc_pos = len(gltf["accessors"])
    gltf["accessors"].append({"bufferView": bv_pos, "componentType": 5126, "count": n_verts, "type": "VEC3", "min": [min(xs), min(ys), min(zs)], "max": [max(xs), max(ys), max(zs)]})
    acc_nrm = len(gltf["accessors"])
    gltf["accessors"].append({"bufferView": bv_nrm, "componentType": 5126, "count": n_verts, "type": "VEC3"})
    acc_uv = len(gltf["accessors"])
    gltf["accessors"].append({"bufferView": bv_uv, "componentType": 5126, "count": n_verts, "type": "VEC2"})
    acc_idx = len(gltf["accessors"])
    gltf["accessors"].append({"bufferView": bv_idx, "componentType": 5125, "count": len(bucket.idx), "type": "SCALAR"})

    prim = {
        "attributes": {"POSITION": acc_pos, "NORMAL": acc_nrm, "TEXCOORD_0": acc_uv},
        "indices": acc_idx,
        "material": mat_idx,
    }
    if parent_mesh_idx is not None:
        gltf["meshes"][parent_mesh_idx]["primitives"].append(prim)
    else:
        mi = len(gltf["meshes"])
        gltf["meshes"].append({"name": node_name or name, "primitives": [prim]})
        ni = len(gltf["nodes"])
        n = {"name": node_name or name, "mesh": mi}
        if node_transform:
            n.update(node_transform)
        gltf["nodes"].append(n)
        gltf["scenes"][0]["nodes"].append(ni)


def build_chinese_palace_arena(out_path: str):
    """
    Wraps uploaded chinese-palace-hall.glb (unit scaled) at 14.5x scale behind an
    Imperial Crimson & Jade Tournament Courtyard at y=0, complete with steps,
    lantern pillars, and an unlit SkyDome node.
    """
    tmp_palace = out_path + ".tmp.glb"
    repack_glb_with_resized_images(src_path(SRC_PALACE), tmp_palace, max_dim=1024, force_jpeg_rgb=True, jpeg_quality=86)
    gltf, bin_data = read_glb(tmp_palace)
    os.remove(tmp_palace)

    gltf.setdefault("samplers", [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}])
    gltf.setdefault("extensionsUsed", [])
    if "KHR_materials_unlit" not in gltf["extensionsUsed"]:
        gltf["extensionsUsed"].append("KHR_materials_unlit")

    # Uploaded chinese-palace-hall minY = -0.576. Scale 14.5x => bottom sits at -0.576*14.5 = -8.352;
    # raise by +9.05m so palace veranda & stairs meet the courtyard steps around y=0.70m cleanly!
    palace_node = gltf["nodes"][0]
    palace_node["name"] = "ChinesePalaceHall"
    palace_node["scale"] = [14.5, 14.5, 14.5]
    palace_node["translation"] = [0.0, 9.05, -20.5]

    # Courtyard floor (jade + cream imperial marble tiles + central crimson seal)
    def marble_fn(u, v):
        tu, tv = (u * 4.0) % 1.0, (v * 4.0) % 1.0
        edge = min(tu, 1.0 - tu, tv, 1.0 - tv)
        if edge < 0.035:
            return (0.28, 0.24, 0.20)
        dx, dy = abs(u - 0.5), abs(v - 0.5)
        n = 0.04 * math.sin(u * 25.0) * math.cos(v * 23.0)
        if dx < 0.08 or dy < 0.08:
            return (0.86 + n, 0.72 + n, 0.42 + n)
        return (0.78 + n, 0.75 + n, 0.70 + n)

    marble_img, marble_mime = make_solid_png_jpeg(256, 256, marble_fn)
    floor_b = SimpleMeshBucket()
    floor_b.add_box(-14.5, 14.5, -1.6, 0.0, -11.5, 13.5, uv_scale=0.16)
    # Approach veranda step up toward palace hall
    floor_b.add_box(-8.5, 8.5, 0.0, 0.45, -12.5, -9.8, uv_scale=0.22)
    floor_b.add_box(-7.5, 7.5, 0.45, 0.85, -15.5, -11.5, uv_scale=0.22)
    append_bucket_to_gltf(
        gltf, bin_data, "palace_courtyard", floor_b,
        {"name": "ImperialMarble", "pbrMetallicRoughness": {"baseColorTexture": {"index": "$TEX0"}, "metallicFactor": 0.08, "roughnessFactor": 0.42}},
        [(marble_img, marble_mime)],
        node_name="ImperialCourtyard",
    )

    # Crimson & Gold Perimeter Railings + Corner Pillars + Glow Lanterns
    def lacquer_fn(u, v):
        stripe = 1.0 if abs(v - 0.85) < 0.08 else 0.0
        return (0.75 + stripe * 0.2, 0.14 + stripe * 0.62, 0.12 + stripe * 0.12)
    lacq_img, lacq_mime = make_solid_png_jpeg(64, 64, lacquer_fn)
    pillars_b = SimpleMeshBucket()
    # West/East/South perimeter curbs & corner columns
    pillars_b.add_box(-14.5, -13.9, 0.0, 0.85, -11.5, 13.5, uv_scale=0.5)
    pillars_b.add_box(13.9, 14.5, 0.0, 0.85, -11.5, 13.5, uv_scale=0.5)
    pillars_b.add_box(-14.5, 14.5, 0.0, 0.65, 13.0, 13.5, uv_scale=0.5)
    for px, pz in [(-9.5, -9.0), (9.5, -9.0), (-9.5, 9.0), (9.5, 9.0)]:
        pillars_b.add_cylinder(px, pz, 0.0, 3.6, 0.46, segs=12)
        pillars_b.add_box(px-0.65, px+0.65, 3.6, 4.1, pz-0.65, pz+0.65)
    append_bucket_to_gltf(
        gltf, bin_data, "palace_pillars", pillars_b,
        {"name": "CrimsonLacquer", "pbrMetallicRoughness": {"baseColorTexture": {"index": "$TEX0"}, "metallicFactor": 0.22, "roughnessFactor": 0.36}},
        [(lacq_img, lacq_mime)],
        node_name="PalaceColumns",
    )

    lantern_b = SimpleMeshBucket()
    for px, pz in [(-9.5, -9.0), (9.5, -9.0), (-9.5, 9.0), (9.5, 9.0)]:
        lantern_b.add_box(px-0.42, px+0.42, 2.55, 3.35, pz-0.42, pz+0.42)
    lant_img, lant_mime = make_solid_png_jpeg(32, 32, lambda u, v: (1.0, 0.72, 0.28))
    append_bucket_to_gltf(
        gltf, bin_data, "palace_lanterns", lantern_b,
        {"name": "PalaceLanternGlow", "pbrMetallicRoughness": {"baseColorTexture": {"index": "$TEX0"}, "metallicFactor": 0.0, "roughnessFactor": 0.5}, "emissiveFactor": [0.95, 0.58, 0.16]},
        [(lant_img, lant_mime)],
        node_name="PalaceLanterns",
    )

    # Golden Sunset SkyDome
    sky_img, sky_mime = make_solid_png_jpeg(64, 128, lambda u, v: (
        max(0.0, min(1.0, 0.12 + 0.78 * (1.0 - v)**1.8)),
        max(0.0, min(1.0, 0.14 + 0.42 * (1.0 - v)**2.0)),
        max(0.0, min(1.0, 0.32 + 0.26 * (1.0 - v))),
    ))
    sky_b = SimpleMeshBucket()
    sky_b.add_dome(radius=92.0, rings=10, segs=20)
    append_bucket_to_gltf(
        gltf, bin_data, "palace_sky", sky_b,
        {"name": "ImperialSkyMat", "pbrMetallicRoughness": {"baseColorTexture": {"index": "$TEX0"}, "metallicFactor": 0.0, "roughnessFactor": 1.0}, "doubleSided": True, "extensions": {"KHR_materials_unlit": {}}},
        [(sky_img, sky_mime)],
        node_name="SkyDome",
    )

    gltf["buffers"][0]["byteLength"] = len(bin_data)
    write_glb(gltf, bin_data, out_path)
    print(f"Wrote Chinese Palace Arena: {out_path} ({os.path.getsize(out_path):,} bytes)")


# ==============================================================================
# FBX Parser for Demo Scene/Anime Buildings.fbx -> MeshBucket
# ==============================================================================

def parse_fbx_buildings() -> list[dict]:
    """Parses B3 & B4 geometry + materials + Lcl transform from Demo Scene/Anime Buildings.fbx."""
    with zipfile.ZipFile(src_path(SRC_DEMO_ZIP)) as z:
        fbx = z.read("Demo Scene/Anime Buildings.fbx")

    def parse_props(buf, off, num_props):
        props = []
        for _ in range(num_props):
            tc = chr(buf[off]); off += 1
            if tc == "Y": props.append(struct.unpack("<h", buf[off:off+2])[0]); off += 2
            elif tc == "C": props.append(buf[off] != 0); off += 1
            elif tc == "I": props.append(struct.unpack("<i", buf[off:off+4])[0]); off += 4
            elif tc == "F": props.append(struct.unpack("<f", buf[off:off+4])[0]); off += 4
            elif tc == "D": props.append(struct.unpack("<d", buf[off:off+8])[0]); off += 8
            elif tc == "L": props.append(struct.unpack("<q", buf[off:off+8])[0]); off += 8
            elif tc in ("S", "R"):
                l = struct.unpack("<I", buf[off:off+4])[0]; off += 4
                val = buf[off:off+l]
                props.append(val.decode("utf-8", errors="replace") if tc == "S" else val)
                off += l
            elif tc in ("f", "d", "l", "i", "b"):
                arr_len, enc, comp_len = struct.unpack("<III", buf[off:off+12]); off += 12
                raw = buf[off:off+comp_len]; off += comp_len
                if enc == 1: raw = zlib.decompress(raw)
                fmt = {"f": "f", "d": "d", "l": "q", "i": "i", "b": "B"}[tc]
                props.append(list(struct.unpack(f"<{arr_len}{fmt}", raw)))
        return props, off

    def parse_node(buf, off):
        end_off, num_props, prop_list_len, name_len = struct.unpack("<IIIB", buf[off:off+13])
        if end_off == 0:
            return None, off + 13
        name = buf[off+13:off+13+name_len].decode("utf-8", errors="replace")
        props, p_end = parse_props(buf, off+13+name_len, num_props)
        children = []
        cur = p_end
        while cur < end_off - 13:
            ch, cur = parse_node(buf, cur)
            if ch is None:
                break
            children.append(ch)
        return {"name": name, "props": props, "children": children}, end_off

    cur = 27
    geoms = {}
    models = {}
    mats = {}
    conns = []
    while cur < len(fbx) - 20:
        n, cur = parse_node(fbx, cur)
        if n is None:
            break
        if n["name"] == "Objects":
            for ch in n["children"]:
                if ch["name"] == "Geometry":
                    geoms[ch["props"][0]] = ch
                elif ch["name"] == "Model":
                    models[ch["props"][0]] = ch
                elif ch["name"] == "Material":
                    mats[ch["props"][0]] = ch["props"][1].split("\x00")[0]
        elif n["name"] == "Connections":
            for c in n["children"]:
                conns.append(c["props"])

    # Map model -> geometry and ordered materials
    buildings = []
    for mid, mnode in models.items():
        mname = mnode["props"][1].split("\x00")[0]
        geom_id = [c[1] for c in conns if c[0] == "OO" and c[2] == mid and c[1] in geoms][0]
        mat_names = [mats[c[1]] for c in conns if c[0] == "OO" and c[2] == mid and c[1] in mats]
        g = geoms[geom_id]
        verts = [c["props"][0] for c in g["children"] if c["name"] == "Vertices"][0]
        pvi = [c["props"][0] for c in g["children"] if c["name"] == "PolygonVertexIndex"][0]
        nrm_node = [c["children"] for c in g["children"] if c["name"] == "LayerElementNormal"][0]
        nrms = [c["props"][0] for c in nrm_node if c["name"] == "Normals"][0]
        uv_node = [c["children"] for c in g["children"] if c["name"] == "LayerElementUV"][0]
        uv_vals = [c["props"][0] for c in uv_node if c["name"] == "UV"][0]
        uv_idx = [c["props"][0] for c in uv_node if c["name"] == "UVIndex"][0]
        mat_node = [c["children"] for c in g["children"] if c["name"] == "LayerElementMaterial"][0]
        poly_mats = [c["props"][0] for c in mat_node if c["name"] == "Materials"][0]

        # Convert Blender Z-up geometry (-90 deg X rotation: x'=x, y'=z, z'=-y) & center X/Z base Y=0
        buckets_by_mat = {mn: SimpleMeshBucket() for mn in mat_names}
        poly_i = 0
        corner_i = 0
        poly_verts = []
        raw_pts = []
        for idx in pvi:
            vi = (~idx) if idx < 0 else idx
            vx, vy, vz = verts[vi*3], verts[vi*3+1], verts[vi*3+2]
            # -90 deg X rotate: (x, z, -y)
            rx, ry, rz = vx, vz, -vy
            raw_pts.append((rx, ry, rz, corner_i))
            corner_i += 1
            if idx < 0:
                mat_slot = poly_mats[poly_i] if poly_i < len(poly_mats) else 0
                mat_key = mat_names[mat_slot] if mat_slot < len(mat_names) else mat_names[0]
                b = buckets_by_mat[mat_key]
                # Triangulate fan (0, k, k+1)
                def emit_corner(pt):
                    px, py, pz, ci = pt
                    nx, ny, nz = nrms[ci*3], nrms[ci*3+2], -nrms[ci*3+1]
                    ui = uv_idx[ci] if ci < len(uv_idx) else 0
                    u, v = uv_vals[ui*2], 1.0 - uv_vals[ui*2+1]
                    base = len(b.pos) // 3
                    b.pos.extend([px, py, pz])
                    b.nrm.extend([nx, ny, nz])
                    b.uv.extend([u, v])
                    return base
                c0 = emit_corner(raw_pts[0])
                c_prev = emit_corner(raw_pts[1])
                for k in range(2, len(raw_pts)):
                    ck = emit_corner(raw_pts[k])
                    b.idx.extend([c0, c_prev, ck])
                    c_prev = ck
                raw_pts = []
                poly_i += 1

        # Normalize building so minY = 0 and centered around XZ=0, scaled cleanly ~ 18m width, ~36m height
        all_y = [y for b in buckets_by_mat.values() for y in b.pos[1::3]]
        all_x = [x for b in buckets_by_mat.values() for x in b.pos[0::3]]
        all_z = [z for b in buckets_by_mat.values() for z in b.pos[2::3]]
        cx = (min(all_x) + max(all_x)) * 0.5
        cz = (min(all_z) + max(all_z)) * 0.5
        miny = min(all_y)
        height = max(1e-3, max(all_y) - miny)
        scale = 1.0 / height # normalize height to 1.0 so placement controls exact meters!
        for b in buckets_by_mat.values():
            for vi in range(len(b.pos) // 3):
                b.pos[vi*3] = (b.pos[vi*3] - cx) * scale
                b.pos[vi*3+1] = (b.pos[vi*3+1] - miny) * scale
                b.pos[vi*3+2] = (b.pos[vi*3+2] - cz) * scale
        buildings.append({"name": mname, "buckets": buckets_by_mat})
    return buildings


def build_metro_skyline_arena(out_path: str):
    """
    Combines realistic-city-building.glb + B3 & B4 skyscrapers from Demo Scene/Anime Buildings.fbx
    + all 5 glowing window facade textures from Window Textures.zip around a cyber rooftop arena deck!
    """
    tmp_city = out_path + ".tmp.glb"
    repack_glb_with_resized_images(src_path(SRC_CITY_BLDG), tmp_city, max_dim=1024, force_jpeg_rgb=True, jpeg_quality=86)
    gltf, bin_data = read_glb(tmp_city)
    os.remove(tmp_city)

    gltf.setdefault("samplers", [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}])
    gltf.setdefault("extensionsUsed", [])
    if "KHR_materials_unlit" not in gltf["extensionsUsed"]:
        gltf["extensionsUsed"].append("KHR_materials_unlit")

    # Place hero realistic-city-building behind arena north/northwest as tall landmark skyscraper (~34m tall)
    # minY = -0.932; scale 18 => height ~ 33.8m, bottom at -0.932*18 = -16.77 -> translate y=+14.5 so plaza overlooks city!
    city_node = gltf["nodes"][0]
    city_node["name"] = "RealisticCityTower_North"
    city_node["scale"] = [18.0, 18.0, 18.0]
    city_node["translation"] = [-11.5, 11.8, -24.0]
    # Add second rotated instance reusing same mesh on northeast flank
    city_node_2_idx = len(gltf["nodes"])
    gltf["nodes"].append({
        "name": "RealisticCityTower_East",
        "mesh": 0,
        "scale": [16.5, 16.5, 16.5],
        "rotation": [0.0, 0.7071068, 0.0, 0.7071068],
        "translation": [23.5, 10.5, -16.0],
    })
    gltf["scenes"][0]["nodes"].append(city_node_2_idx)

    # Load all 5 Window Textures (resized to crisp 512x512 JPEG ~55KB each so all 5 stay ultra-compact)
    win_imgs = {}
    with zipfile.ZipFile(src_path(SRC_WINDOW_ZIP)) as z:
        for info in z.infolist():
            if info.is_dir():
                continue
            bname = os.path.basename(info.filename)
            raw = z.read(info.filename)
            resized, mime = resize_image_bytes(raw, "image/jpeg", max_dim=512, to_jpeg=True, quality=84)
            win_imgs[bname] = (resized, mime)
            print(f"  Embedded window tex {bname}: {len(resized):,} bytes")

    # Add parsed FBX buildings B3 and B4 around the arena perimeter using ALL 5 window facade textures
    fbx_buildings = parse_fbx_buildings()
    # Map each of the 5 facade textures onto skyscraper instances flanking all sides of the rooftop arena
    placements = [
        # (fbx_idx, tx, ty, tz, scaleXZ, scaleY, tex_filename, tint)
        (0,  12.0, -5.0, -25.0, 19.0, 38.0, "Yellowish_Realisitc.jpg",     [1.0, 0.90, 0.65]),
        (1, -24.0, -5.0, -14.0, 18.0, 36.0, "Blueish_Dense_Realisitc.jpg", [0.45, 0.85, 1.0]),
        (0,  24.0, -5.0,   9.0, 18.0, 34.0, "Blueish_Realisitc.jpg",       [0.55, 0.88, 1.0]),
        (1, -23.0, -5.0,  14.0, 18.0, 32.0, "Colorful_Abstract.jpg",       [0.95, 0.65, 1.0]),
        (0,   0.0, -6.0,  27.0, 20.0, 35.0, "DeepBlue_Geometric.jpg",      [0.40, 0.78, 1.0]),
    ]
    dark_wall_img, dark_wall_mime = make_solid_png_jpeg(32, 32, lambda u, v: (0.08, 0.10, 0.15))

    # Build shared mesh per FBX template + window material variant cleanly
    for idx_p, (fbx_i, tx, ty, tz, sxz, sy, tex_name, emit_tint) in enumerate(placements):
        tmpl = fbx_buildings[fbx_i]
        mesh_idx = len(gltf["meshes"])
        gltf["meshes"].append({"name": f"AnimeTower_{idx_p}_{tmpl['name']}", "primitives": []})
        tex_bytes, tex_mime = win_imgs[tex_name]
        for mat_key, bucket in tmpl["buckets"].items():
            is_base = "Base" in mat_key
            if is_base:
                mat_def = {
                    "name": f"TowerConcrete_{idx_p}",
                    "pbrMetallicRoughness": {"baseColorTexture": {"index": "$TEX0"}, "metallicFactor": 0.25, "roughnessFactor": 0.68},
                }
                tlist = [(dark_wall_img, dark_wall_mime)]
            else:
                mat_def = {
                    "name": f"WindowGlow_{tex_name}",
                    "pbrMetallicRoughness": {"baseColorTexture": {"index": "$TEX0"}, "metallicFactor": 0.1, "roughnessFactor": 0.25},
                    "emissiveTexture": {"index": "$TEX0"},
                    "emissiveFactor": emit_tint,
                }
                tlist = [(tex_bytes, tex_mime)]
            append_bucket_to_gltf(gltf, bin_data, f"tower_{idx_p}_{mat_key}", bucket, mat_def, tlist, parent_mesh_idx=mesh_idx)
        ni = len(gltf["nodes"])
        gltf["nodes"].append({
            "name": f"AnimeTowerNode_{idx_p}",
            "mesh": mesh_idx,
            "scale": [sxz, sy, sxz],
            "translation": [tx, ty, tz],
        })
        gltf["scenes"][0]["nodes"].append(ni)

    # Rooftop Combat Helipad Deck at y = 0.0 (walkable X: -11..11, Z: -11..11)
    def deck_fn(u, v):
        dx, dy = u - 0.5, v - 0.5
        rad = math.sqrt(dx*dx + dy*dy)
        tu, tv = (u * 8.0) % 1.0, (v * 8.0) % 1.0
        seam = 0.08 if min(tu, 1-tu, tv, 1-tv) < 0.03 else 0.0
        ring = 1.0 if 0.31 < rad < 0.335 or 0.17 < rad < 0.185 else 0.0
        cross = 1.0 if (abs(dx) < 0.015 or abs(dy) < 0.015) and rad < 0.31 else 0.0
        if ring > 0:
            return (0.12, 0.85, 0.96)
        if cross > 0:
            return (0.95, 0.74, 0.22)
        return (0.15 - seam, 0.17 - seam, 0.22 - seam)
    deck_img, deck_mime = make_solid_png_jpeg(256, 256, deck_fn)
    deck_b = SimpleMeshBucket()
    deck_b.add_box(-12.0, 12.0, -2.5, 0.0, -12.0, 12.0, uv_scale=1.0/24.0)
    append_bucket_to_gltf(
        gltf, bin_data, "metro_deck", deck_b,
        {"name": "RooftopHelipadMat", "pbrMetallicRoughness": {"baseColorTexture": {"index": "$TEX0"}, "metallicFactor": 0.22, "roughnessFactor": 0.48}},
        [(deck_img, deck_mime)],
        node_name="MetroCombatDeck",
    )

    # Luminous Neon Edge Rails + 4 Rooftop Energy Beacons at corners
    rail_b = SimpleMeshBucket()
    rail_b.add_box(-12.0, 12.0, 0.0, 0.55, -12.0, -11.55)
    rail_b.add_box(-12.0, 12.0, 0.0, 0.55, 11.55, 12.0)
    rail_b.add_box(-12.0, -11.55, 0.0, 0.55, -11.55, 11.55)
    rail_b.add_box(11.55, 12.0, 0.0, 0.55, -11.55, 11.55)
    for px, pz in [(-9.5, -9.5), (9.5, -9.5), (-9.5, 9.5), (9.5, 9.5)]:
        rail_b.add_box(px-0.55, px+0.55, 0.0, 1.85, pz-0.55, pz+0.55)
    neon_img, neon_mime = make_solid_png_jpeg(32, 32, lambda u, v: (0.14, 0.88, 1.0))
    append_bucket_to_gltf(
        gltf, bin_data, "metro_neon", rail_b,
        {"name": "MetroNeonRail", "pbrMetallicRoughness": {"baseColorTexture": {"index": "$TEX0"}, "metallicFactor": 0.4, "roughnessFactor": 0.25}, "emissiveFactor": [0.16, 0.72, 0.96]},
        [(neon_img, neon_mime)],
        node_name="MetroNeonBarriers",
    )

    # Night Synthwave Twilight SkyDome
    sky_img, sky_mime = make_solid_png_jpeg(64, 128, lambda u, v: (
        max(0.0, min(1.0, 0.05 + 0.14 * (1.0 - v)**1.8)),
        max(0.0, min(1.0, 0.06 + 0.18 * (1.0 - v)**2.0)),
        max(0.0, min(1.0, 0.16 + 0.34 * (1.0 - v))),
    ))
    sky_b = SimpleMeshBucket()
    sky_b.add_dome(radius=94.0, rings=10, segs=20)
    append_bucket_to_gltf(
        gltf, bin_data, "metro_sky", sky_b,
        {"name": "MetroNightSky", "pbrMetallicRoughness": {"baseColorTexture": {"index": "$TEX0"}, "metallicFactor": 0.0, "roughnessFactor": 1.0}, "doubleSided": True, "extensions": {"KHR_materials_unlit": {}}},
        [(sky_img, sky_mime)],
        node_name="SkyDome",
    )

    gltf["buffers"][0]["byteLength"] = len(bin_data)
    write_glb(gltf, bin_data, out_path)
    print(f"Wrote Metro Skyline Arena: {out_path} ({os.path.getsize(out_path):,} bytes)")


def archive_originals():
    os.makedirs(ARCHIVE_DIR, exist_ok=True)
    for fn in [SRC_HINA, SRC_HARUKA, SRC_AIKO, SRC_PALACE, SRC_CITY_BLDG, SRC_DEMO_ZIP, SRC_WINDOW_ZIP]:
        p_root = os.path.join(ROOT, fn)
        p_dest = os.path.join(ARCHIVE_DIR, fn)
        if os.path.exists(p_root):
            shutil.move(p_root, p_dest)
            print(f"Archived {fn} -> imported_assets/{fn}")


def main():
    os.makedirs(MODELS_DIR, exist_ok=True)
    os.makedirs(ENVS_DIR, exist_ok=True)

    # 1. Three playable anime fighter GLBs
    repack_glb_with_resized_images(
        src_path(SRC_HINA),
        os.path.join(MODELS_DIR, "hina_sakura_blade.glb"),
        max_dim=1024,
        force_jpeg_rgb=True,
        jpeg_quality=88,
    )
    extract_haruka_mech(
        src_path(SRC_HARUKA),
        os.path.join(MODELS_DIR, "haruka_mecha_valkyrie.glb"),
    )
    repack_glb_with_resized_images(
        src_path(SRC_AIKO),
        os.path.join(MODELS_DIR, "aiko_school_striker.glb"),
        max_dim=1024,
        force_jpeg_rgb=True,
        jpeg_quality=88,
    )

    # 2. Two playable 3D battle arena maps from uploaded palace, city building, FBX & Window Textures
    build_chinese_palace_arena(os.path.join(ENVS_DIR, "chinese_palace_hall.glb"))
    build_metro_skyline_arena(os.path.join(ENVS_DIR, "anime_metro_skyline.glb"))

    # 3. Archive raw submitted source files cleanly out of project root
    archive_originals()


if __name__ == "__main__":
    main()

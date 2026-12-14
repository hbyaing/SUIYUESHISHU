"""Check the release mesh stream, all referenced textures and authored analysis paths."""
import gzip
import hashlib
import json
import math
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/starcrowndoll"


def check_mesh(name):
    data = memoryview(gzip.decompress((ASSETS / f"models/fate/{name}.mesh.gz").read_bytes()))
    offset = 0

    def unpack(fmt):
        nonlocal offset
        result = struct.unpack_from(fmt, data, offset)
        offset += struct.calcsize(fmt)
        return result

    def utf():
        nonlocal offset
        size, = unpack(">H")
        value = bytes(data[offset:offset + size]).decode("utf-8")
        offset += size
        return value

    magic, count = unpack(">II")
    assert magic == 0x46415431 and 1 <= count <= 32
    total = 0
    for _ in range(count):
        texture, glow = utf(), utf()
        for path in (texture, glow):
            if path:
                assert (ASSETS / path).is_file(), path
        vertices, = unpack(">I")
        assert 0 < vertices <= 600_000 and vertices % 3 == 0
        for _ in range(vertices):
            x, y, z, nx, ny, nz, u, v = unpack(">8f")
            assert all(math.isfinite(a) for a in (x, y, z, nx, ny, nz, u, v))
            assert abs(nx * nx + ny * ny + nz * nz - 1) < .01
            assert -.001 <= u <= 1.001 and -.001 <= v <= 1.001
        total += vertices // 3
    assert offset == len(data), "Unexpected trailing mesh bytes"
    return {"parts": count, "triangles": total}


def check_excalibur_display():
    models = ASSETS / "models/item"

    def read(name):
        return json.loads((models / f"{name}.json").read_text(encoding="utf-8"))

    sword = read("excalibur_mesh")["display"]
    concealed = read("excalibur_concealed")["perspectives"]
    pressure = read("excalibur_wind_pressure")
    assert pressure["parent"] == "starcrowndoll:item/excalibur_mesh"
    assert not pressure.get("display"), "Wind must inherit the visible sword's hand transforms"
    sheath_models = [read(name)["display"] for name in ("avalon", "avalon_sheathed")]
    for view in ("firstperson", "thirdperson"):
        assert sword[f"{view}_righthand"]["scale"] == sword[f"{view}_lefthand"]["scale"], view
        for hand in ("righthand", "lefthand"):
            context = f"{view}_{hand}"
            assert concealed[context]["parent"] == "starcrowndoll:item/excalibur_wind_pressure", context
            scale = sword[context]["scale"]
            assert all(math.isclose(axis, scale[0]) for axis in scale), (context, scale)
            assert all(display[context]["scale"] == scale for display in sheath_models), context
            if view == "firstperson":
                assert math.isclose(scale[0], .855), "First-person winding and skin hand scales must agree"
                assert sword[context]["rotation"] == [0, 0, 0] and sword[context]["translation"] == [0, 0, 0], (
                    f"{context}: the first-person grip supplies the hilt position and blade rotation"
                )
                for model_display in sheath_models:
                    pitch, _, roll = model_display[context]["rotation"]
                    assert abs(pitch) < .001 and abs(roll) < .001, f"{context}: scabbard tilts from vertical"
            else:
                assert math.isclose(scale[0], 1.28), "First-person tuning changed the calibrated third-person sword"
    return {view: sword[f"{view}_righthand"]["scale"][0] for view in ("firstperson", "thirdperson")}


def check_wind():
    models = ASSETS / "models/item"
    pressure = json.loads((models / "excalibur_wind_pressure.json").read_text(encoding="utf-8"))
    assert pressure["model"] == "starcrowndoll:models/item/excalibur.obj"
    assert pressure["visibility"] == {"part_1": False, "part_6": False}, "Only the blade and its inlay are concealed"
    rule = json.loads((models / "excalibur.json").read_text(encoding="utf-8"))["overrides"]
    assert rule == [{"predicate": {"starcrowndoll:concealed": 1}, "model": "starcrowndoll:item/excalibur_concealed"}]
    for old in ("excalibur_wind_pressure.obj", "excalibur_wind_pressure.mtl",
                "excalibur_concealed_swing.json", "excalibur_wind_swing.json"):
        assert not (models / old).exists(), old
    for ext in ("png", "png.mcmeta"):
        assert not (ASSETS / f"textures/item/excalibur_wind_pressure.{ext}").exists()
    image = (ASSETS / "textures/effect/excalibur_wind.png").read_bytes()
    assert image[:8] == bytes.fromhex("89504e470d0a1a0a")
    assert struct.unpack_from(">IIBB", image, 16) == (1024, 512, 8, 6)
    for name in ("invisible_air_refraction", "excalibur_wind"):
        shaders = ASSETS / "shaders/core"
        definition = json.loads((shaders / (name + ".json")).read_text(encoding="utf-8"))
        assert definition["fragment"] == "starcrowndoll:" + name
        fragment = (shaders / (name + ".fsh")).read_text(encoding="utf-8")
        declared = {v["name"] for v in definition["uniforms"] + definition["samplers"]}
        for line in fragment.splitlines():
            if line.startswith("uniform "):
                assert line.split()[2].rstrip(";") in declared, (name, line)
    return {"masks": 8, "sha256": hashlib.sha256(image).hexdigest()}


def check_excalibur_audio(name, expected, expected_rate, expected_samples):
    audio = (ASSETS / f"sounds/excalibur/{name}.ogg").read_bytes()
    assert hashlib.sha256(audio).hexdigest() == expected, f"Unexpected Excalibur {name} mix"
    assert audio.startswith(b"OggS"), "Missing Ogg header"
    header = 27 + audio[26]
    assert audio[header:header + 7] == b"\x01vorbis", "Missing Vorbis identification header"
    channels, rate = struct.unpack_from("<BI", audio, header + 11)
    assert (channels, rate) == (1, expected_rate), f"Expected mono {expected_rate} Hz Vorbis"
    last_page = audio.rfind(b"OggS")
    assert audio[last_page+5] & 4, "Missing end-of-stream page"
    samples, = struct.unpack_from("<Q", audio, last_page+6)
    assert samples == expected_samples, f"Unexpected {name} duration"
    return {"sample_rate": rate, "samples": samples, "sha256": expected}


def check_solid_impact():
    sounds = json.loads((ASSETS / "sounds.json").read_text(encoding="utf-8"))
    for stale in ("charge", "resonance", "beam", "impact"):
        assert "excalibur_" + stale not in sounds, stale
        assert not (ASSETS / f"sounds/excalibur/{stale}.ogg").exists(), stale
    event = sounds["excalibur_solid_impact"]
    assert event["sounds"] == [{"name": "starcrowndoll:excalibur/solid_impact", "preload": True, "attenuation_distance": 88}]
    for lang in ("en_us", "zh_cn"):
        subtitles = json.loads((ASSETS / f"lang/{lang}.json").read_text(encoding="utf-8"))
        assert subtitles[event["subtitle"]]
    return check_excalibur_audio("solid_impact",
        "be8343170c4aa3b8f89a55c043fcb49b1c1648fba22ad6ea93f8af6f2bc8dd5d", 44100, 123480)


if __name__ == "__main__":
    report = {name: check_mesh(name) for name in ("bab_ilu", "ea")}
    paths = json.loads((ASSETS / "models/fate/analysis.json").read_text(encoding="utf-8"))["paths"]
    for path in paths:
        assert path["radius"] > 0 and len(path["points"]) >= 2
        assert all(len(p) == 3 and all(math.isfinite(v) for v in p) for p in path["points"])
    report["analysis_paths"] = len(paths)
    report["excalibur_hand_scales"] = check_excalibur_display()
    report["wind"] = check_wind()
    report["excalibur_chant"] = check_excalibur_audio("chant",
        "582c788d81d070c3539684998b1ea6d03e22af197be11360cc9456e799fc8821", 48000, 583369)
    report["excalibur_solid_impact"] = check_solid_impact()
    print(json.dumps(report, indent=2))

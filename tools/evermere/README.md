# Evermere structure source

`evermere.nbt` is the original 125 × 49 × 125 Java 1.20.1 template. `bank.bin.gz` stores the original shore profile, with one fade byte for each X/Z column and a signed ground height when the column is included (fade < 255). `compile_evermere.py` combines those inputs into `src/main/resources/data/starcrowndoll/evermere/shore.lake`. From the repository root, run `python tools/evermere/compile_evermere.py` with Python 3 and nbtlib 2.0.4. Pass a destination filename to build a separate copy. The compiled asset is checked in, so players and ordinary Gradle builds do not need Python.

Before rotation, the compiler clears two hanging azalea leaf blocks at (76, 15–16, 51) for headroom in the waterfall arch. It replaces the three markers below. The origin for rotation is the central water block at (62, 13, 62).

| Template XYZ | Input | Registered block |
|---|---|---|
| 62 14 62 | gold_block | starcrowndoll:evermere_heart |
| 42 10 67 | sea_lantern | starcrowndoll:evermere_tide |
| 80 15 35 | sea_lantern | starcrowndoll:evermere_spring |

`Sanctuary` samples surface relief and picks an orientation. `Shore` saves that rotation and the water level in the structure piece, reads the compact template once, places only the current chunk, and blends the outer bank with the generated world. The central block state holds both activation bits. Phase 0 is locked, 1 and 2 are partial, 3 is ready and 4 is spent. The server checks the current phase and a free inventory slot before giving the item. The sword above an awakened altar is a client-only item render.

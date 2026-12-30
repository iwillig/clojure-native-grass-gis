# Clojure-native GRASS GIS with jank

## Purpose

This repository provides a native [jank](https://jank-lang.org/) library for
calling [GRASS GIS](https://grass.osgeo.org/) from jank, so spatial analysis can
be written in jank. It uses GRASS's C API directly through jank's C++ interop —
it does **not** launch the `grass` executable, run GRASS modules, or use any
subprocess.

jank is an alpha-quality Clojure dialect with C++ interop. It uses a
Leiningen-based project workflow.

## Current status

The native library binding works end-to-end and is verified in the `jank`
distrobox (Ubuntu 24.04, jank `0.1-alpha`, Leiningen `2.10.0`, GRASS GIS
`8.3.2` with development headers):

- Library info: `init!`, `version`, `config-path`
- Sessions: create/open a GRASS gisdbase + location + mapset fully natively
  (`G_make_location`, `G_make_mapset`, a generated GISRC file, `G_init_all`)
- Region: `set-region!`, `region-info`
- Raster maps: `write-raster!`, `read-raster`, `raster-info`, `raster-exists?`
  (double precision, null cells read back as NaN)
- Vector maps: `write-points!`, `read-vector`, `vector-exists?` (points/lines,
  categories)

The host also has GRASS GIS `8.5.0`. The examples use the distrobox
installation.

## Install the tools

The existing `jank` distrobox can install GRASS and its development files plus
the GDAL/Postgres headers that `grass/vector.h` includes:

```bash
distrobox enter jank -- bash -lc \
  'sudo apt-get install -y --no-install-recommends grass grass-dev libgdal-dev libpq-dev'
```

## Project layout

```text
project.clj                 Leiningen project (lein-jank plugin)
jank-build.bb               detected/configured native paths for the jank build
src/
  grass_jank/
    grass.jank              the reusable native jank library
    main.jank               end-to-end example (spatial analysis in jank)
    example.jank            terrain-analysis walkthrough (DEM, slope, classes,
                            point sampling) — see "Example" below
    test_grass.jank         assertion-based test suite
```

- `grass.jank` is the reusable jank library.
- `main.jank` is a runnable example: it creates a session, writes a raster
  computed in pure jank, reads it back, computes statistics in jank, writes a
  derived raster, and verifies the roundtrip; then writes/reads a point vector.
- `test_grass.jank` is the test suite.

## Native library setup

`grass.jank` includes the GRASS C headers inside `extern "C"` (the headers
lack C++ guards, so without this the linker looks for mangled C++ symbols).
C++ wrapper functions live in one `cpp/raw` block and take/return
`std::string` / `std::vector<double>`, which jank converts to and from jank
strings and vectors automatically.

The build script detects one consistent set of native paths by default:

```text
GRASS base:          grass --config path
GRASS includes:      <GRASS base>/include
GRASS libraries:     <GRASS base>/lib
GDAL includes:       pkg-config --variable=includedir gdal
PostgreSQL includes: pkg-config --variable=includedir libpq
Libraries:           grass_gis grass_raster grass_vector
```

GRASS uses `grass --config path` rather than its pkg-config cflags, which are
not reliable on every system. In the existing distrobox, detection selects
`/usr/lib/grass83`, `/usr/include/gdal`, and `/usr/include/postgresql`.

Each detected path can be overridden independently with an absolute path in
the environment:

- `GRASS_BASE`: the GRASS installation prefix containing `include` and `lib`.
  This one value selects the GRASS include directory, library directory, and
  runtime base together.
- `GDAL_INCLUDE_DIR`: the directory containing GDAL headers such as
  `ogr_api.h`.
- `POSTGRESQL_INCLUDE_DIR`: the directory containing `libpq-fe.h`.

For example:

```bash
GRASS_BASE=/opt/grass83 \
GDAL_INCLUDE_DIR=/opt/gdal/include \
POSTGRESQL_INCLUDE_DIR=/opt/postgresql/include \
lein run
```

Unset variables use the detection commands above. If detection fails, the
build stops and names the variable that can be set explicitly. The build
tracks these overrides and `PATH` (lein-jank also tracks `PKG_CONFIG_PATH`),
so changing the configuration triggers recompilation.

The selected GRASS base is compiled into the binding as `JANK_GRASS_BASE`.
Both session creation and session opening set the process `GISBASE` to that
exact value, replacing any pre-existing value. A stale environment setting
therefore cannot silently make the runtime use a different GRASS installation
from the one selected at build time.

## Run the example and the tests

```bash
distrobox enter jank -- bash -lc \
  'cd /var/home/iwillig/development/clojure-native-grass-gis && lein run'

distrobox enter jank -- bash -lc \
  'cd /var/home/iwillig/development/clojure-native-grass-gis && lein run -m grass-jank.test-grass'
```

## Example: terrain analysis in jank

`src/grass_jank/example.jank` is a commented walkthrough of a small but real
spatial-analysis pipeline written entirely in jank:

```bash
distrobox enter jank -- bash -lc \
  'cd /var/home/iwillig/development/clojure-native-grass-gis && lein run -m grass-jank.example'
```

It creates a native session, sets a 20x20 region, builds a synthetic DEM hill
in pure jank and writes it with `write-raster!`, reads it back with
`read-raster`, computes Euclidean gradient magnitude using centered interior
and one-sided boundary finite differences, classifies it into low/medium/high
and builds a histogram in jank, then writes 25 sample
points with `write-points!` and extracts the DEM value at each point
(`raster-at`, like `v.what.rast` but in jank). `raster-at` returns `nil` outside
the region; west and north edges are included, while east and south edges are
excluded. Output:

```text
GRASS 8.3.2 (2024)
session: /tmp/jank-grass-example terrain user1
region: {:rows 20, :cols 20, :north 100.0, :south 0.0, :east 100.0, :west 0.0, :ns-res 5.0, :ew-res 5.0}
wrote raster: dem {:rows 20, :cols 20, ...}
slope min/max: 0.28284271247461906 5.091168824543142
slope_class histogram {1=low 2=med 3=high}: {3.0 76, 2.0 244, 1.0 80}
sample_sites: 25 points
  site [42.5 57.5] -> dem = 95.5
  ...
done
```

The `lein run` example prints the GRASS version, session, region, raster
statistics, a roundtrip verification, and the vector features. For example:

```text
GRASS version: 8.3.2 (2024)
GRASS config path: /var/home/iwillig/.grass8
Session: {:gisdbase "/tmp/jank-grass-demo", :location "demo", :mapset "user1"}
Region: {:rows 10, :cols 10, :north 100.0, :south 0.0, :east 100.0, :west 0.0, :ns-res 10.0, :ew-res 10.0}
cells: 100 min: 0.0 max: 99.18 mean: 49.58999999999999
relief roundtrip max error: 0.0 PASS
vector features: 3
  type: 1 cat: 1 points: [[10.0 20.0]]
  ...
done
```

## API overview (`grass-jank.grass`)

Sessions (all native, no CLI):

```clojure
(grass/init!)                                     ; G__no_gisinit
(grass/version)                                  ; "8.3.2 (2024)"
(grass/config-path)                               ; "~/.grass8"
(grass/create-session! gisdbase location mapset gisrc
                      north south east west rows cols)
;; creates gisdbase/location(PERMANENT + mapset) if missing, writes the
;; GISRC file, activates the in-process session (G_init_all)
(grass/open-session! gisdbase location mapset gisrc) ; existing session
(grass/current-gisdbase) (grass/current-location) (grass/current-mapset)
```

Region:

```clojure
(grass/set-region! north south east west rows cols)
(grass/region-info)   ; {:rows :cols :north :south :east :west :ns-res :ew-res}
```

Raster maps (double precision):

```clojure
(grass/write-raster! "elevation" [[1.0 2.0] [3.0 4.0]])  ; rows of row-vectors
(grass/read-raster "elevation")   ; {:info {...} :data [[...] ...]} (nulls = NaN)
(grass/raster-info "elevation")   ; cell header map, or nil
(grass/raster-exists? "elevation")
;; low level (no existing-map checks): open-raster-new! open-raster-old!
;;            close-raster! put-raster-row! (get-raster-row! fd row)
```

`write-raster!` requires a rectangular matrix whose row and column counts exactly
match the active region. Invalid dimensions raise an exception before a native
map is opened. The low-level `put-raster-row!` returns zero on success and a
nonzero status if the row width does not match the active region.

`read-raster` reads in the map's native region and restores the caller's active
region before returning. The low-level `get-raster-row!` reads one row using the
active region's dimensions, so its buffer size is never supplied by the caller.

Vector maps:

```clojure
(grass/write-points! "sites" [x1 x2 ...] [y1 y2 ...] cat)
(grass/read-vector "sites")  ; [{:type 1 :cat 7 :points [[x y] ...]} ...]
(grass/vector-exists? "sites")
```

`write-points!` creates 2D maps from x/y coordinates only; it does not accept or
write z values. Any future 3D support would need an explicit API that preserves
z values when reading.

### Overwrite protection

`write-raster!` and `write-points!` are safe by default: writing to a name
that already exists throws a catchable `ex-info` exception (with `{:name ...}`
as the exception data) **before** any native map is created or deleted, and
the existing map is left untouched. The original arities
(`[name rows]` and `[name xs ys cat]`) keep this no-overwrite behavior.
Raster dimensions are validated before the existing-map guard or native open.

Replacing an existing map requires the explicit options arity:

```clojure
(grass/write-raster! "elevation" rows {:overwrite? true})
(grass/write-points! "sites" xs ys cat {:overwrite? true})
```

With `{:overwrite? true}` the native GRASS open calls replace the existing
destination (GRASS itself warns when a vector map is replaced). Any other
option value, or no options map, keeps the safe default. The low-level
`open-raster-new!` / native write wrappers perform no existing-map checks;
use the high-level write functions to get overwrite protection. Examples and
fixed-name tests that deliberately replace earlier runs pass
`{:overwrite? true}`; overwrite regression tests use fresh map names.

Native statuses checked by these functions are propagated as jank exceptions
instead of being treated as successful EOF or writes. Raster and vector handles
are closed on exceptional exits as well as normal completion. In the vector API,
`-2` is GRASS's EOF status and `-1` is a read error; only EOF returns the
accumulated features. GRASS fatal errors still terminate the process.

## Notes and pitfalls

- GRASS C headers must be included inside `extern "C" { ... }` in `cpp/raw`.
- After `G__no_gisinit`, the gisrc variable mode must be switched to
  `G_GISRC_MODE_MEMORY` before `G_setenv*`/`G_gisdbase` are used to build a
  new location; afterwards a GISRC file is written, `GISRC` is set in the
  process environment, mode is switched back to `G_GISRC_MODE_FILE`, and
  `G__read_gisrc_env()` + `G_init_all()` activate the session. `GISBASE` is
  overwritten with the compiled `JANK_GRASS_BASE` on every create/open so it
  always matches the selected build installation.
- A `struct Cell_head` must have its 3D fields filled (`rows3`, `cols3`,
  `depths`, `ew_res3`, `ns_res3`, `tb_res`, `top`, `bottom`) or GRASS fatals
  with "Invalid 3D cols field".
- `G_find_raster`'s first argument is the (modifiable) name, not the output
  mapset — use `G_find_raster2(name, "")` instead.
- GRASS fatal errors terminate the process; a custom error routine is
  installed so messages still reach stderr.
- jank runs inside the `jank` distrobox; GRASS 8.3.2 there is used for the
  native binding (the host's 8.5.0 is not visible inside the container).

## Next steps

1. More raster types (CELL/FCELL) and null-bitmap handling helpers.
2. Richer vector API: lines/polygons write, attributes (dbmi), spatial index.
3. Projection support for real-world locations (EPSG via `G_make_location_epsg`).
4. Higher-level analysis helpers in jank (zonal stats, neighborhood ops).
5. REPL workflow documentation.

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
- Overwrite protection: `write-raster!` and `write-points!` refuse to replace
  an existing map by default and require an explicit `{:overwrite? true}`
  option to do so (see "Overwrite protection" below)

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
jank-build.bb               native include/link flags for the jank build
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

The build script uses these Ubuntu paths:

```text
Include directories: /usr/lib/grass83/include
                     /usr/include/gdal          (ogr_api.h for vector.h)
                     /usr/include/postgresql    (libpq-fe.h for vector.h)
Library directory:   /usr/lib/grass83/lib
Libraries:           grass_gis grass_raster grass_vector
```

Adjust these paths for another GRASS installation. The Ubuntu `grass.pc`
file points to `/usr/lib/grass8.3`, which does not exist on this system, so
the build script uses the actual `/usr/lib/grass83` paths.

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
`read-raster`, computes a slope raster by finite differences, classifies it
into low/medium/high and builds a histogram in jank, then writes 25 sample
points with `write-points!` and extracts the DEM value at each point
(`raster-at`, like `v.what.rast` but in jank). Output:

```text
GRASS 8.3.2 (2024)
session: /tmp/jank-grass-example terrain user1
region: {:rows 20, :cols 20, :north 100.0, :south 0.0, :east 100.0, :west 0.0, :ns-res 5.0, :ew-res 5.0}
wrote raster: dem {:rows 20, :cols 20, ...}
slope min/max: 0.4 6.8
slope_class histogram {1=low 2=med 3=high}: {2.0 184, 3.0 176, 1.0 40}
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
(grass/write-raster! "elevation" rows {:overwrite? true}) ; deliberate replace
(grass/read-raster "elevation")   ; {:info {...} :data [[...] ...]} (nulls = NaN)
(grass/raster-info "elevation")   ; cell header map, or nil
(grass/raster-exists? "elevation")
;; low level (no existing-map checks): open-raster-new! open-raster-old!
;;            close-raster! put-raster-row! get-raster-row!
```

Vector maps:

```clojure
(grass/write-points! "sites" [x1 x2 ...] [y1 y2 ...] cat)
(grass/write-points! "sites" xs ys cat {:overwrite? true}) ; deliberate replace
(grass/read-vector "sites")  ; [{:type 1 :cat 7 :points [[x y] ...]} ...]
(grass/vector-exists? "sites")
```

### Overwrite protection

`write-raster!` and `write-points!` are safe by default: writing to a name
that already exists throws a catchable `ex-info` exception (with `{:name ...}`
as the exception data) **before** any native map is created or deleted, and
the existing map is left untouched. The original arities
(`[name rows]` and `[name xs ys cat]`) keep this no-overwrite behavior.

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
tests that reuse fixed map names across runs pass `{:overwrite? true}`
deliberately, while the test suite otherwise writes to freshly named maps so
repeated runs stay isolated.

## Notes and pitfalls

- GRASS C headers must be included inside `extern "C" { ... }` in `cpp/raw`.
- After `G__no_gisinit`, the gisrc variable mode must be switched to
  `G_GISRC_MODE_MEMORY` before `G_setenv*`/`G_gisdbase` are used to build a
  new location; afterwards a GISRC file is written, `GISRC` is set in the
  process environment, mode is switched back to `G_GISRC_MODE_FILE`, and
  `G__read_gisrc_env()` + `G_init_all()` activate the session. `GISBASE` must
  also point at the GRASS installation (`/usr/lib/grass83` here).
- A `struct Cell_head` must have its 3D fields filled (`rows3`, `cols3`,
  `depths`, `ew_res3`, `ns_res3`, `tb_res`, `top`, `bottom`) or GRASS fatals
  with "Invalid 3D cols field".
- `G_find_raster`'s first argument is the (modifiable) name, not the output
  mapset — use `G_find_raster2(name, "")` instead.
- GRASS fatal errors terminate the process; a custom error routine is
  installed so messages still reach stderr.
- `write-raster!` and `write-points!` reject an existing destination map by
  default (catchable exception, before any native creation); pass
  `{:overwrite? true}` to replace a map deliberately — see "Overwrite
  protection" above.
- jank runs inside the `jank` distrobox; GRASS 8.3.2 there is used for the
  native binding (the host's 8.5.0 is not visible inside the container).

## Next steps

1. More raster types (CELL/FCELL) and null-bitmap handling helpers.
2. Richer vector API: lines/polygons write, attributes (dbmi), spatial index.
3. Projection support for real-world locations (EPSG via `G_make_location_epsg`).
4. Higher-level analysis helpers in jank (zonal stats, neighborhood ops).
5. REPL workflow documentation.

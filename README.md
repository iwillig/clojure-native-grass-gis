# Clojure-native GRASS GIS with jank

## Purpose

This repository is intended to provide a native [jank](https://jank-lang.org/)
project for writing [GRASS GIS](https://grass.osgeo.org/) scripts. The planned
interface is a small Clojure/jank wrapper around GRASS modules, with examples and
tests for common geospatial workflows.

jank is an alpha-quality Clojure dialect with C++ interop. It uses a
Leiningen-based project workflow rather than the JVM Clojure toolchain.

## Current status

The environment has been inspected and a sample GRASS project has been created,
but the jank project itself has not been scaffolded yet.

Verified on the host:

- GRASS GIS **8.5.0** is installed.
- GRASS binaries are under `/usr/lib64/grass85/bin`.
- The GRASS launcher is `/usr/bin/grass`.
- A sample project/location exists at
  `/var/home/iwillig/grassdata/jank_demo`, with a `PERMANENT` mapset.
- Running a module through an existing mapset works:

  ```bash
  grass /var/home/iwillig/grassdata/jank_demo/PERMANENT --exec g.region -p
  ```

Verified in the `jank` distrobox:

- The distrobox is named `jank` and is based on Ubuntu 24.04.
- jank is installed at `/usr/local/bin/jank` and reports `jank-0.1-alpha`.
- Leiningen **2.10.0** is installed.
- `jank check-health` reports a healthy jank runtime and bundled Clang.
- The distrobox can see the host home directory, including this repository and
  `/var/home/iwillig/grassdata`.

### Important integration limitation

GRASS is installed on the **host**, not in the `jank` distrobox. Inside
`distrobox enter jank`, these paths are not available:

```text
/usr/bin/grass
/usr/lib64/grass85/bin/g.region
```

Therefore, the current setup does **not** yet provide an end-to-end
`jank -> GRASS` invocation. Before implementing the wrapper, choose one of these
approaches:

1. Install a compatible GRASS package in the `jank` distrobox. This gives the
   most self-contained jank development environment.
2. Recreate/configure the distrobox with an appropriate bind mount for a
   compatible GRASS installation and its runtime libraries.
3. Keep GRASS on the host and invoke it through a separately verified bridge;
   this is more complicated and should not be assumed to work merely because the
   home directory is shared.

After choosing an approach, verify inside the box:

```bash
distrobox enter jank -- bash -lc 'command -v grass && grass --version'
```

## GRASS project and session commands

Create a new GRASS project/location with a path that does not already exist:

```bash
grass -c EPSG:32633 "$HOME/grassdata/my_project" --exec g.region -p
```

`EPSG:32633` is just an example (WGS 84 / UTM zone 33N). Use the projection
appropriate for the data.

Run a command in an existing mapset:

```bash
grass "$HOME/grassdata/jank_demo/PERMANENT" --exec g.region -p
```

GRASS modules can also be invoked directly when a session file (`GISRC`) is
provided. This is useful for a long-running script that calls many modules. On
the host, the following session file describes the sample project:

```text
GISDBASE: /var/home/iwillig/grassdata
LOCATION_NAME: jank_demo
MAPSET: PERMANENT
```

For example:

```bash
cat > /tmp/jank_gisrc <<'EOF'
GISDBASE: /var/home/iwillig/grassdata
LOCATION_NAME: jank_demo
MAPSET: PERMANENT
EOF

export GISRC=/tmp/jank_gisrc
export GISBASE=/usr/lib64/grass85
export PATH="$GISBASE/bin:$PATH"

g.region -p
```

The direct-module approach was verified on the host. It requires the GRASS
installation to be visible in whatever environment runs the jank process.

## jank/Leiningen project layout

The jank documentation recommends the `org.jank-lang/jank` Leiningen template.
For a fresh directory, the template command is:

```bash
distrobox enter jank -- bash -lc \
  'cd ~/development && lein new org.jank-lang/jank your_project_name'
```

This repository directory already exists, so the intended layout can also be
added manually:

```text
project.clj
src/
  grass_jank/
    main.jank
    grass.jank
test/
  grass_jank/
    grass_test.jank
```

A starting `project.clj`, using the lein-jank plugin version known to be present
in another working jank project on this machine, is:

```clojure
(defproject clojure-native-grass-gis "0.1.0-SNAPSHOT"
  :description "GRASS GIS scripting in jank."
  :dependencies []
  :plugins [[org.jank-lang/lein-jank "2026.11-1"]]
  :middleware [leiningen.jank/middleware]
  :main grass-jank.main
  :profiles {:base {:jank {:target-dir "target/debug"
                           :optimization-level 0}}
             :release {:jank {:target-dir "target/release"
                              :optimization-level 3}}})
```

Here `grass-jank.main` corresponds to `src/grass_jank/main.jank`. The
`grass.jank` namespace is intended to contain the reusable GRASS command wrapper;
`main.jank` should contain the `-main` entry point and script examples.

## Wrapper design

The jank standard library includes `jank.shell`, whose `sh` function launches a
subprocess and returns a map containing:

- `:exit` — the subprocess exit code;
- `:out` — standard output;
- `:err` — standard error.

The wrapper should build GRASS command lines using the usual GRASS conventions:

- flags are passed as arguments such as `-p`;
- options are passed as `name=value` arguments;
- values should be converted to strings before being passed to the subprocess;
- non-zero exit codes should produce a useful error rather than being silently
  ignored.

For a script that executes several modules, prefer one GRASS session and direct
module invocation over starting a new `grass --exec` process for every module.
The Python `grass.script` API can be used as a reference for command-line
conventions, but it should not be a runtime dependency of the jank wrapper.

## Commands once the project exists

Run the application:

```bash
distrobox enter jank -- bash -lc \
  'cd /var/home/iwillig/development/clojure-native-grass-gis && lein run'
```

Run tests:

```bash
distrobox enter jank -- bash -lc \
  'cd /var/home/iwillig/development/clojure-native-grass-gis && lein test'
```

AOT-compile the project:

```bash
distrobox enter jank -- bash -lc \
  'cd /var/home/iwillig/development/clojure-native-grass-gis && lein compile'
```

The debug executable is written below `target/debug/` using the project name.

## Next steps

1. Resolve GRASS availability inside the jank distrobox.
2. Add the Leiningen/jank project files and source layout.
3. Implement the GRASS command wrapper with exit-code and error handling.
4. Add tests that use an isolated temporary GRASS project.
5. Add example `.jank` scripts and document how to run them from both a REPL and
   the compiled executable.

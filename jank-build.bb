(require '[babashka.process :as process]
         '[clojure.string :as string])

(defn env-value [name]
  (let [value (System/getenv name)]
    (when (and value (not (string/blank? value)))
      (string/trim value))))

(defn detect [env-name command]
  ;; The grass launcher may create ~/.grass8 even for --config; use the
  ;; writable build tmpdir because the build sandbox does not expose HOME.
  (let [{:keys [exit out err]}
        (try
          (apply process/sh
                 {:extra-env {"HOME" (or (System/getenv "TMPDIR") "/tmp")}}
                 command)
          (catch Exception e
            {:exit 1 :out "" :err (.getMessage e)}))
        value (string/trim out)]
    (if (and (zero? exit) (seq value))
      value
      (throw (ex-info (str "Could not detect path with " (string/join " " command)
                           "; set " env-name " explicitly")
                      {:command command :exit exit :error (string/trim err)})))))

(defn locate [env-name command]
  (or (env-value env-name)
      (detect env-name command)))

(doseq [name ["GRASS_BASE" "GDAL_INCLUDE_DIR" "POSTGRESQL_INCLUDE_DIR" "PATH"]]
  (println (str "jank-build::rerun-if-env-changed=" name)))

(def grass-base
  (locate "GRASS_BASE" ["grass" "--config" "path"]))
(def gdal-include
  (locate "GDAL_INCLUDE_DIR" ["pkg-config" "--variable=includedir" "gdal"]))
(def postgresql-include
  (locate "POSTGRESQL_INCLUDE_DIR" ["pkg-config" "--variable=includedir" "libpq"]))

(println (str "jank-build::define=JANK_GRASS_BASE=" (pr-str grass-base)))
(println (str "jank-build::include-dir=" grass-base "/include"))
(println (str "jank-build::include-dir=" gdal-include))
(println (str "jank-build::include-dir=" postgresql-include))
(println (str "jank-build::link-dir=" grass-base "/lib"))
(println "jank-build::link-library=grass_gis")
(println "jank-build::link-library=grass_raster")
(println "jank-build::link-library=grass_vector")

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

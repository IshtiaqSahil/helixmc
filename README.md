# HelixMC plugins

Custom Paper plugins for the HelixMC Minecraft server. This repository holds plugin code only; the server, worlds and resource packs are not included.

## HelixCore (in development)

`Server/v2/core-src`: the core of a clan territory season, split into two Gradle modules.

- `api`: the interfaces, data records and events that other server modules build on (clans, cores, territory, shards, raids). Some of these are not implemented yet.
- `core`: the plugin itself. So far it has a validated, reloadable config (`/helixcore reload`), SQLite storage on a background thread, the season and raid-window clock, and unit tests.

Built for Paper 26.3 with Java 25.

```bash
cd Server/v2/core-src
./gradlew build     # compile and run the tests
./gradlew deploy    # build HelixCore.jar into ../plugins
```

## HelixSpawn (earlier plugin)

`Server/plugin-src/helixspawn/HelixSpawn.java`: the spawn hub from the previous version of the server, including a scripted camera intro, a join menu built on Paper dialogs, and a small built-in web server that serves the resource packs. The intro is tied to that hub's layout and is off by default.

Only the source file is kept here, without a build script.

# Launch spec

How the test engine starts the games of one topology. Whatever configures a test run — the Gradle plugin, the
command-line runner — writes one file per topology, `<topology>.json`, into a directory, and passes that directory to
the test JVM as `-Dstagewright.launches=<directory>`. A scene's declaration names its topology; the engine reads the
matching file when it starts that scene. Why the engine does not ask Gradle is in
[the test engine's design](../design/test-engine.md).

## The file

```json
{
  "topology": "dedicatedServerWithClient",
  "gameDirectory": "/abs/run-stagewright-with-client",
  "cleanWorld": true,
  "timeoutMinutes": 20,
  "stallMinutes": 5,
  "leaks": "fail",
  "primary": {
    "java": "/usr/lib/jvm/java-21-openjdk/bin/java",
    "jvmArgs": ["-Xmx2g", "-Dstagewright.awaitPlayer=true", "@/abs/argfile"],
    "mainClass": "net.fabricmc.devlaunchinjector.Main",
    "args": ["--nogui", "--port", "25601"],
    "workingDirectory": "/abs/run-stagewright-with-client",
    "environment": {}
  },
  "companion": { "...": "the same fields, for the client that joins" }
}
```

| Field | Meaning |
|---|---|
| `topology` | the name, as the scene declaration spells it |
| `gameDirectory` | the primary game's directory. No game runs in it: each scene's runs in a copy, `<gameDirectory>/stagewright/runs/<scene>/`, and so does each working directory below; see [Scene directories](#scene-directories) |
| `worldDirectory` | the world the primary plays in, relative to `gameDirectory`; default `world`. The command-line runner points a pack's server at `stagewright/world` |
| `cleanWorld` | each scene starts on a new world; default true. `false` links the topology's world (or a client's `saves`) into every scene's directory, so a scene opens what the scene before left, and such scenes run one at a time |
| `timeoutMinutes` | the longest a scene's game may run; default 20 |
| `stallMinutes` | how long the game may go without changing phase, ticks or loaded classes before it is ended; 0 turns this off; default 5 |
| `leaks` | what a game the supervision agent had to force down after its run does to its scene: `fail` (the default) fails it, `report` leaves the verdict to its tests. Either way the held-up threads go into a `forcedDown` report entry and the game's log ([supervision](../design/supervision.md#the-supervisor)); any other value refuses the spec |
| `server` | the primary is a dedicated server: before each scene the engine accepts the EULA in its working directory and puts `online-mode=false`, `level-seed=5471`, `sync-chunk-writes=false` and `pause-when-empty-seconds=0` into its `server.properties` (the scene's own world keys are written after, so a declared seed wins), so a directory nothing else prepared starts; default false |
| `primary` | the game the tests run in |
| `companion` | optional: a second game started with it and ended after it, such as the client that joins a dedicated server |

A file may instead say only that this run cannot launch the topology, and why:

```json
{"topology": "integratedServer", "unavailable": "the run was given no --client, so there is no client to start"}
```

A scene of such a topology is reported skipped with that reason, its tests with it, and does not fail the run; nor
does a test that only such a scene could have run count as one that ran nowhere. The command-line runner writes this
for the two client topologies when it is not given `--client`. A topology with no file at all is a mistake in the run's
configuration and fails its scenes, unless the test JVM has `-Dstagewright.launches.missing=skip`, which the
command-line runner sets: then it is skipped the same way.

A process is `java jvmArgs… mainClass args…` run in `workingDirectory` with `environment` added to the engine's own.
`mainClass` may be left out when an argument file in `jvmArgs` names it, as a NeoForge server's `unix_args.txt` does.
`jvmArgs` holds everything before the main class, class path included, in the order the run would have used.

An argument of the primary that is exactly `{stagewright.freePort}` is replaced by a port nothing listens on as each
scene starts; in an `@file` argument, as ModDevGradle passes a run's program arguments, the engine starts the server
with a copy of the file that has the port in its place, and the companion gets `-Dstagewright.client.port=<that port>`, which StageWright's client dials instead
of the port in its connect address. The Gradle plugin writes it as the server's `--port` when a suite sets no
`serverPort`.

## What the engine adds

To the primary only, placed after the run's own system properties and before the first `-cp` or argument file, so
that a `-D` here overrides the run's and the JVM rather than a launcher reads it:

| Argument | Why |
|---|---|
| `-javaagent:<agent jar>=…` | the supervision agent, which also carries the test events back ([protocol](supervision-protocol.md)) |
| `-Dstagewright.junit.classes=<classes>` | the scene's test classes, comma-separated: the game runs these and only these |
| `-Dstagewright.junit.scripts=<resources>` | the scene's script test files, comma-separated class-path resources such as `stagewright/tests/x.js` |
| `-Dstagewright.junit.scene=<name>` | the scene itself: a script file registers its tests for every scene, and the game keeps this one's |
| `-Dstagewright.junit.round=<n>` | which round of the scene this game runs, from 0: the tests that run after the game has restarted on the same world are in later rounds ([test engine](../design/test-engine.md#tests-after-a-restart)) |
| `-Dstagewright.junit.exitWhenDone=true` | the game ends itself once its run is over |
| `-Dstagewright.scene.world=<json>` | the part of the scene's world set once it has loaded ([scene file](scene-file.md)) |
| `-Dstagewright.companion.dir=<dir>` | only with a companion: its working directory, where its WorldDriver writes `worlddriver-rpc.port`, so a test's `Client` can reach it, and `worlddriver.token`, which StageWright sends as `Authorization: Bearer <token>` when it connects; a WorldDriver that writes no token file is connected to without one |

Before starting the primary, the engine also writes the scene's creation settings into `server.properties` in its
working directory, the scene's own copy.

The companion gets these added:

| Argument | Why |
|---|---|
| `-javaagent:<agent jar>=…` | the supervision agent, which reports the client's ticks and its end |
| `-Dstagewright.client.port=<port>` | only when the primary asks for a free port: the one the engine gave its server, which the client dials instead of its connect address's |
| `-Dsun.net.client.defaultConnectTimeout=15000`, `-Dsun.net.client.defaultReadTimeout=15000` | each unless the launch sets it, on its command line or in `JAVA_TOOL_OPTIONS` or `JDK_JAVA_OPTIONS`: vanilla fetches Mojang's blocked server list on the first dial with no timeout, and without one a request Mojang never answers holds the dial. They hold for every URL connection in that JVM that sets none, a mod's too |

Its output and the primary's go to
`<gameDirectory>/stagewright/runs/<scene>/stagewright/logs/`.

## Scene directories

Every directory a spec names — `gameDirectory` and each process's `workingDirectory` — is the template for a
directory per scene, `<directory>/stagewright/runs/<scene>/`, made afresh as the scene starts:

- copied: the files at its top level but jars, and `config/` and `defaultconfigs/` (followed through a link);
- left out: the world (`worldDirectory`'s first name), `world/`, `saves/`, `logs/`, `crash-reports/` and
  `stagewright/`, unless `cleanWorld` is false, which links the world and `saves/` instead;
- linked: everything else, one level down — each directory, `mods/` and `libraries/` among them, is a real one whose
  entries link to the template's, so a relative path in the launch, such as `@libraries/…/unix_args.txt`, still
  resolves, and a walk that starts at the directory without following links still sees its entries. NeoForge's FML
  lists `mods/` for its launch plugins that way.

The directory is under `runs/`, not `scenes/`, where a pack keeps its scene files, so that replacing those does not
remove the runs.

Each game starts with that directory as its working directory, and a `--gameDir` naming the template is rewritten
to name it. The scene's `files` and `clientFiles` are written there; one under a linked directory turns the
directories on its way into real ones first, so nothing is written through a link. When the scene ends with every
test passed, all but its `stagewright/`, `logs/` and `crash-reports/` is deleted, and of `stagewright/` its world, set-aside worlds and rewritten launch
files; otherwise the directory is kept as it is until the scene next runs. The scene's `directory` report entry
names it.

When the scene next runs, before its directory is made afresh, what the run before logged — `stagewright/logs/`
(each game's output), `logs/latest.log` and `crash-reports/` — is moved to
`<directory>/stagewright/history/<scene>/<when it ended>/`, and the newest five such runs are kept. A failed test's
message ends with a line naming the game's log and where its crash reports go, and the joined client's log when
there is one.

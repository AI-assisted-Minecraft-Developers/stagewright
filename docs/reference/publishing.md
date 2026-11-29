# Publishing and artifacts

What StageWright publishes, which coordinate a consumer depends on for which job, and why picking the wrong one
produces a link error rather than a version conflict.

## The build layout

StageWright is one Gradle build, and each module is in the directory of the same name without the `stagewright-`
prefix:

| Modules | Minecraft on the classpath | Plugins |
|---|---|---|
| `:stagewright-api`, `:stagewright-common`, `:stagewright-fabric`, `:stagewright-neoforge` | yes | Fabric Loom (`fabric`) or ModDevGradle (the other three), then `stagewright.mod` |
| `:stagewright-engine`, `:stagewright-agent`, `:stagewright-testengine`, `:stagewright-gradle-plugin`, `:stagewright-cli` | never | `stagewright.module` alone |

Loom and ModDevGradle are declared once in the root build with `apply false`, and only the four Minecraft-side modules
apply them, so the plain-JVM modules never see a Minecraft classpath; the `ArchitectureTest` of the engine, the plugin
and the CLI checks that. Their classes reach a consumer's buildscript classpath through the Gradle plugin, or a pack
author's JVM through the CLI.

`:stagewright-api`, the test API and the capability layer, depends on nothing of StageWright's, only on WorldDriver's
`:api`, so WorldDriver's tests can compile against it without a version cycle:

```
worlddriver :api  <-  stagewright-api  <-  worlddriver :common testmod
                           ^
                           `-- stagewright-common, -fabric, -neoforge  (+ worlddriver)
```

It owns its packages outright: a package split across two modules is a `ResolutionException` under NeoForge.

### The command-line jar

`stagewright.jar` is one executable jar with every library merged into it, because its audience downloads one file and
runs it with the JVM they already have; a launcher that needed a class path beside it would be worse than the Gradle
plugin it replaces for them.

- **It carries the two loader jars** as resources (`/mods/mc_stagewright-<loader>.jar`, the version left out of the name
  so an upgrade is a rebuild, not an edit), taken from the sibling modules. Building it builds them, so the mods and the
  jar cannot be out of step, and a pack author never fetches a matching loader build, the step that fails looking
  exactly like the mod not working.
- **It carries WorldDriver too**, for the same reason: the build `worlddriver_version` names, its plain artifact per
  loader, as `/mods/worlddriver-<loader>.jar`. It is loaded only when neither the pack's `mods/` nor `--mod` has a
  WorldDriver, so a pack shipping its own, or a run testing another build, never gets two. On Fabric it needs Fabric
  API, and a pack with no jar that is Fabric API by id is warned before the game starts.
- **Merging a library conveys it.** Each one needs its entry in `cli/src/main/resources/META-INF/THIRD-PARTY-NOTICES`
  and its license text beside it; `scripts/check_packaging.py` fails a jar holding classes it cannot place.
- **Rhino's own mod metadata is left out**, so a copy dropped into `mods/` by mistake does not load as a second `rhino`
  mod, and so are the libraries' `module-info` classes, which describe them alone.
- **`--version` prints what it was built from**: each StageWright part with its file time and hash, and no build time,
  so CI's later Gradle runs find the file up to date and publish the jar it tested.
- **Its POM declares no dependencies**: everything it needs is inside it.

### How the loader jars are made

The plugin versions are WorldDriver's: Fabric Loom 1.19 and ModDevGradle 2.0. Minecraft 26.1 ships unobfuscated, in
Mojang names, so nothing is remapped on either loader.

- `:stagewright-api` and `:stagewright-common` compile against vanilla Minecraft, the NeoForm build NeoForge
  `neoforge_version` is made from (`neoform_version` in `gradle.properties`). Their own jars are both the plain and the
  `dev` artifacts.
- Each loader puts those two jars, and a relocated SnakeYAML, into its own jar with Shadow, merging the
  `META-INF/services` files. On Fabric, Loom nests the JUnit Platform jars (`META-INF/jars/`); the Mixins need no refmap.
  On NeoForge the JUnit Platform jars are nested with `jarJar` (`META-INF/jarjar/`).

## Where builds are published

CI (`.github/workflows/ci.yml`) builds and tests every pull request and every push to `master` or to a Minecraft
version's branch, such as `26.1`, and publishes such a push to the Nexus at
`https://nexus.gardel.top/repository/maven-releases`, which anyone can read, once its build passes. `master` builds for
Minecraft 1.21.1 and each version branch for its own Minecraft, so the two are told apart by the `+<minecraft>` at the
end of the version; the alpha number is the run's, counted across every branch. A run still queued when a newer push
to its branch arrives is cancelled, so that push is never published under a number of its own. A consumer adds the Nexus to both its `repositories` and its `pluginManagement { repositories }`,
limited to this project's groups so that Gradle does not look there for anything else:

```groovy
maven {
    url 'https://nexus.gardel.top/repository/maven-releases'
    content { includeGroupByRegex 'net\\.magicterra(\\..*)?' }
}
```

The pattern covers `net.magicterra` and `net.magicterra.stagewright`, the group Gradle looks up the plugin under. Every
build also publishes to `mavenLocal()` for local development; until a build of the version you need is on the Nexus,
that is where a consumer finds it, with `mavenLocal()` listed first in both blocks.

## Versions

One version, for every artifact: `<base>-alpha.<n>+<minecraft>`, such as
`0.1.0-alpha.42+26.1.2`.

- `<base>` is `mod_base_version` from `gradle.properties`.
- `<n>` is the CI run number, taken from `BUILD_NUMBER`. Run numbers start at 1, which leaves `0` to the builds
  published by hand (see below). A value that is not a whole number without leading zeros stops the build.
- `<minecraft>` is `minecraft_version` from `gradle.properties`.

A build without `BUILD_NUMBER` is `0.1.0-snapshot+26.1.2`, which the Nexus publishing tasks refuse. The engine, the
Gradle plugin and the command-line runner carry the Minecraft version too, although nothing in them depends on it:
builds of the three are only ever used together.

A version is compared three ways: by Gradle when it resolves dependencies, by Fabric Loader as SemVer, and by NeoForge
as Maven does. `alpha.<n>` and lowercase `snapshot` are the pre-release forms all three order alike: numbered builds by
their numbers, then the snapshot, then `<base>` itself. Others are not: Maven puts an unknown qualifier such as `build`
after the release, Fabric puts an uppercase `SNAPSHOT` before every numbered build, and Gradle and Maven order
`<base>-0` at or above the release. A version range over StageWright or WorldDriver builds therefore ends its bounds in
`-alpha.0`; the Minecraft and loader ranges, over releases, do not.

The WorldDriver range both loaders declare starts at the build `worlddriver_version` names, not at `<base>-alpha.0`:
StageWright is compiled against what that build added (the typed method registry its `mc.test.*` methods publish into,
for one), so an older WorldDriver of the same line is refused by the loader rather than failing to link at server
start. Moving `worlddriver_version` to a newer build raises the floor with it. Only a `snapshot` keeps the
`<base>-alpha.0` floor, since it carries no build number.

## The artifacts

Group is `net.magicterra` throughout.

| Coordinate | What it is | Classifiers | POM dependencies |
|---|---|---|---|
| `mc_stagewright-api` | The test API (`net.magicterra.stagewright.test`: `Game`, `Plot`, `Bot`, `Scene`, …) and the capability layer (`net.magicterra.stagewright.capability`). What a test author compiles against. | plain, `sources`, `dev` | `worlddriver-api:dev`, compile scope |
| `mc_stagewright-common` | The runtime: the in-game JUnit run, the script and YAML tests, the `mc.test.*` methods. Not consumed directly. | plain, `sources`, `dev` | none |
| `mc_stagewright-fabric` | The loader mod jar, bundling api and common, and nesting the JUnit Platform the game runs. `dev` is this module's own classes; `dev-shadow`, the same file as the plain jar, since nothing is remapped. | plain, `sources`, `dev`, `dev-shadow` | none |
| `mc_stagewright-neoforge` | The same for NeoForge. Nothing is remapped, so `dev-shadow` is the plain jar again. | plain, `sources`, `dev`, `dev-shadow` | none |
| `stagewright-engine` | Run-directory rules, display checks and the supervisor, shared by the plugin, the test engine and the CLI. No Minecraft, no Gradle API, no third-party dependencies. | plain, `sources` | none |
| `stagewright-agent` | The `-javaagent` a supervised game is started with. JDK only. See [the protocol](supervision-protocol.md). | plain, `sources` | none |
| `stagewright-testengine` | The JUnit Platform engine `stagewright` a `stagewrightTest<Name>` task runs ([design](../design/test-engine.md)). Carries the agent and a relocated Rhino. | plain, `sources` | `stagewright-engine`, `junit-platform-engine`, ASM, SnakeYAML |
| `stagewright-gradle-plugin` plus its plugin marker | The `net.magicterra.stagewright` plugin. | plain | `stagewright-engine`, declared `api` |
| `stagewright-cli` | The command-line runner: one executable jar with its dependencies inside it, because its audience downloads one file and runs it. | plain | none |

Every jar above, `sources` and `dev` included, and the CLI's `stagewright.jar` carry `META-INF/COPYING` and
`META-INF/COPYING.LESSER`, and every POM, the plugin marker's included, declares `LGPL-3.0-only` with its URL, plus the
project and SCM URL. Every module takes both from the `stagewright.license` plugin; `scripts/check_packaging.py`
checks the built jars and POMs.

The build logic is in `build-logic/`, a build the root includes in its `pluginManagement`. Each file `build-logic/src/main/groovy/<id>.gradle` is the plugin
with that id: `stagewright.version` (the version every artifact carries), `stagewright.license` (the terms above),
`stagewright.nexus` (the repository CI publishes to) and `stagewright.lint` (formatting and static checks). Every
module applies `stagewright.module` (version, license, lint, Nexus), and the four Minecraft-side ones also
`stagewright.mod` after their loader plugin (archive names, repositories, Java 25 and the publication described below).

### Why the Minecraft-facing POMs declare (almost) nothing

A mod jar nests its runtime dependencies through Jar-in-Jar and is self-contained. A POM that re-declared them would
hand a consumer a second copy of classes the jar already carries, so every module of the root
build publishes a POM stripped of its `<dependency>` entries, and Gradle module metadata is disabled for them as well —
a Gradle consumer prefers `.module` over the POM, and its `runtimeElements` variant would leak exactly what the POM
strips.

The one exception is `mc_stagewright-api`, whose public types name WorldDriver's API (`Game.registry()` answers
WorldDriver's `ApiRegistry`): its POM keeps `net.magicterra:worlddriver-api:<version>:dev` in compile scope, at the
build StageWright was built against, so compiling against the api jar brings it. A module lists what it keeps in
`ext.pomKeeps`. Minecraft, Gson and Fabric Loader, which its types also name, come with the consumer's own loader setup
and stay stripped; so does opentest4j, which it only throws. A build that wants WorldDriver's api in other mappings, or
its own WorldDriver (WorldDriver's build itself), excludes `worlddriver-api` from the dependency or declares it
non-transitive. The Gradle plugin's `stagewrightTestCompile` defaults take the api jar non-transitively and add
WorldDriver's api on their own, as `includeWorldDriver` and `worldDriverVersion` say.

The engine, the agent, the test engine and the plugin are plain-JVM libraries, so their POMs declare what a consumer's
build tool has to resolve.

## The plain artifact and the development-mappings artifact

Every Minecraft-facing module publishes the plain artifact and the same module with the `dev` classifier. On Minecraft
26.1, which ships unobfuscated, both are in Mojang names and nothing is remapped, so either serves for compiling and for
running. The `dev` classifier stays published because builds written for the 1.21.1 line, where the plain Fabric jar is
remapped to intermediary names, ask for it by that name: `mc_stagewright-api:dev` for compiling tests, and the plain
`mc_stagewright-<loader>` for a development run, which the Gradle plugin puts in its own `modStagewrightTestRuntime`
configuration so that the framework reaches the test runs and no other run.

## Depending on WorldDriver, and WorldDriver depending on StageWright

StageWright and WorldDriver depend on each other, in opposite directions and at different points. Each depends on one
exact version of the other: `worlddriver_version` here, `stagewright_version` in WorldDriver's `gradle.properties`.
Moving to a newer version is a commit that changes that line. To build against your own local build of the other side
instead, publish it to `mavenLocal` and pass its version on the command line, as in
`-Pworlddriver_version=0.1.0-snapshot+26.1.2`. `mavenLocal` is searched before the Nexus.

## Publishing when neither side has published yet

Once both sides have versions in a repository, neither build needs the other's source. This sequence is only needed
when that is not yet true — the very first versions, a new `<base>` that neither side has published, or a fresh
machine building both from source. `scripts/build_driver_pair.sh <worlddriver checkout>` runs it into `mavenLocal`, as
`…-snapshot+26.1.2` with `BUILD_NUMBER` unset, and logs each step under `build/driver-pair-logs`:

1. **StageWright** — the engine, agent, test engine and Gradle plugin (`./gradlew :stagewright-engine:publishToMavenLocal`
   and the same task of the other three). WorldDriver's root build *applies* the plugin, so nothing there configures
   until the plugin is in a repository, and the plugin declares the engine as an `api` dependency. None of the four
   needs WorldDriver, so they publish before any WorldDriver artifact exists.
2. **WorldDriver** — `:api` and `:api-processor`, with `-PworlddriverBootstrap`, which declares no StageWright test
   suite, so nothing asks for StageWright's loader jars, which do not exist yet.
3. **StageWright** — `:stagewright-api`, which compiles against WorldDriver's API and runs its annotation processor.
4. **WorldDriver** — `:api`, `:common` and the two loaders, still with `-PworlddriverBootstrap`. StageWright's common
   module compiles against the development-mappings artifact of `:common`, and the CLI carries the loaders' jars.
5. **StageWright** — the rest of the build.
6. **WorldDriver** — its whole build, whose tests compile against `mc_stagewright-api:dev`.

Each side names the other's version on every step: `-Pworlddriver_version=<v>` on StageWright's builds,
`-Pstagewright_version=<v>` on WorldDriver's, which also selects the Gradle plugin version.

To publish the sequence to the Nexus instead, each module is published once, with `BUILD_NUMBER=0` on both sides and
`publishAllPublicationsToGardelNexusRepository` in place of `publishToMavenLocal`, `MAVEN_USERNAME` and `MAVEN_PASSWORD`
set. CI numbers its runs from 1, so no CI build takes 0. Do not rehearse with `BUILD_NUMBER=0` locally: `mavenLocal` is
searched before the Nexus on both sides, so a rehearsed `alpha.0` would stand in for the published one on that machine
from then on.

Publishing one version to `mavenLocal` more than once is what every build without `BUILD_NUMBER` does. On the 1.21.1
line, where loom remaps, its remapping cache is keyed on coordinates rather than on bytes, and the Gradle plugin deletes
stale remapped jars as it is applied ([details](../guide/gradle-plugin.md#test-suites-tests--)); on 26.1 nothing is
remapped, so there is no such cache.

## Support matrix

| | |
|---|---|
| Minecraft | 26.1.2 (range `[26.1.2,26.2)`) |
| Loaders | Fabric and NeoForge; neither needs the Architectury API |
| Fabric Loader | the version in `gradle.properties`, range `[0.20,)` |
| NeoForge | the version in `gradle.properties`, range `[26.1,)` |
| Java | 25 |
| WorldDriver | required; from the build `worlddriver_version` names up to the next breaking release |

Both loaders' jar metadata takes the mod id, name, authors, licence, description and every range above from
`gradle.properties` when the jar is built; `fabric.mod.json` gets the Maven ranges rewritten into Fabric's predicate
form (`[26.1.2,26.2)` becomes `>=26.1.2 <26.2`).

WorldDriver's range is that build up to its next breaking one, which is the next minor while it is `0.x`. Both loaders
refuse to start without WorldDriver or with a version outside the range: Fabric declares it in `depends`, NeoForge
declares a `required` dependency. The Gradle plugin refuses a `worldDriverVersion` outside it when resolving
dependencies.

The Minecraft platform versions must stay in step with WorldDriver's `gradle.properties`. StageWright compiles against
WorldDriver's modules built against those exact versions, and a difference surfaces as link errors on Minecraft
signatures rather than as a helpful version conflict.

The mod id is `mc_testkit`, which predates the rename. A consumer's mod list and every log line still carry it; the
artifact coordinates do not.

## Compatibility

Every build is a `0.1.0` pre-release, and no surface carries a compatibility promise yet. The agreements two separately
built programs rely on are written down under `docs/reference/`: the [scene file](scene-file.md), the
[launch spec](launch-spec.md) and the [supervision protocol](supervision-protocol.md).

Every artifact carries the one version described under [Versions](#versions); there is no
independent scheme for any of them.

## Checking a pair of candidates

`scripts/build_driver_pair.sh /path/to/worlddriver` runs the sequence above into `mavenLocal`, builds and tests both
sides, builds the CLI, and checks architecture and packaging. Both repositories use the same `BUILD_NUMBER`, or
`snapshot` when it is unset.

That checks the builds, not the two together in a game. For that, run WorldDriver's test suites against the candidate,
from the WorldDriver checkout: `./gradlew stagewrightTestFabric stagewrightTestNeoforge
-Pstagewright_version=<candidate>`, each with its whole output redirected to a file. The client topologies need a
display.

### Paired pull requests

Give related changes in both repositories the same branch name. On a pull request, CI checks whether the companion
repository has that branch and uses its current commit. When it exists, CI runs `build_driver_pair.sh` against both
candidate sources, and WorldDriver's CI runs `stagewrightTestNeoforge` against the candidate StageWright. When no
companion branch exists, CI uses the published dependency. These builds publish only to the runner's local Maven
repository.

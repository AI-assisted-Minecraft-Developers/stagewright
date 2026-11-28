# TODO

Open work. Why a change was made lives in `CHANGELOG.md`; why code is shaped a given way lives in a
comment next to it. This file is only for what is *not done*.

---

## The game still forces a JVM down when no agent is attached

`JupiterRun.halt` arms an exit watchdog for a dedicated server started without the agent, by hand or
through a run task the plugin cannot put an argument on. It goes if and when neither is supported.

## A server that hangs after its run, with a joined client, is waited for twice

`SceneRun.awaitClientStop` waits for the server to go before it gives the client its notice, and `awaitExit` then
waits for it again before killing it: about twice the agent's grace, when the agent fails to end it.

## A `--tests` pattern naming a method still runs the whole class in the game

`SceneRun` passes the game class names only (`-Dstagewright.junit.classes`); a method the Gradle filter dropped runs
anyway, unreported.

## Fabric Loom 1.19 has not run a suite

Loom 1.19 needs Gradle 9.8. The plugin runs on Gradle 9 now; a suite on Loom 1.19 has not been run.

## What the third-party consumers found

Moving six consumers to this path (2026-10-29) left this open: scene-level report entries (`world`, `mods`) reach
no XML.

A game the stall watch ends while its main thread is in `glfwCreateWindow` is reported as a plain stall; the report
should say the display could not make a window, which is the environment's, not the scene's.

A game with no test scripts still writes `stagewright/junit/TEST-stagewright-script.xml`, holding nothing but the
system properties.

Under ModDevGradle a suite's run of a project depending on another mod project finds that mod twice, its classes
directory and its jar on `-cp` (FML keeps one). Whether the build's own run does the same is unchecked.

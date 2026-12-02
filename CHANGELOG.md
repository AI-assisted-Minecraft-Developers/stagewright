# CHANGELOG

Why StageWright's behaviour changed. What each piece of code is shaped like and why lives in a
comment next to it; what is still open lives in `TODO.md`; this file is for changes a consumer would
notice.

Every entry says how far it was verified: **compiled** · **green in the self-test suite**
(worlddriver's `cap.*` / `wd.*`) · **green against a third party** (a mod or modpack this project
does not control, which is the only level that proves a claim about such code).

---

## 2026-12-03

### The CLI's scene line counts a file that did not load

A test file that failed on its own, such as a script Rhino refused to load, was counted as a failure in the JUnit XML
and in the exit code, but the CLI's line for its scene counted only the tests that ran, so it still read `passed` and
the file's tests were not mentioned. That file now counts as one failed test of its scene, and the CLI prints a line
naming it with the first line of its error (`scene mms: stagewright/tests/b.js failed: TypeError: …`). The Gradle
plugin's line already counted it. **Compiled**, with the CLI's tests.

## 2026-12-02

### The connection to a joined client or a peer sends WorldDriver's token

WorldDriver is to ask every RPC connection for the token it writes to `worlddriver.token` beside its port files, and
to refuse the upgrade of one that sends none. A test's `Client`, on a dedicated server with a client joined, and
`t.peer(name)` now read that file from the directory they read `worlddriver-rpc.port` from and send its content as
`Authorization: Bearer <token>` on the handshake. Where there is no token file, as with a WorldDriver older than the
token, they connect without one, as before. A peer that refuses the token it wrote, or whose token file this process
may not read, fails `t.peer(name)` at once rather than being waited for as one not yet up. **Green in the self-test
suite**: WorldDriver's full suites, with a WorldDriver that asks for the token, on both loaders.

## 2026-11-29

### StageWright runs on Minecraft 26.1.2

The mods are built for Minecraft 26.1.2 on Java 25, and nothing is remapped any more: the plain and `dev` artifacts of
api and common are the same jar, and the Fabric mod nests the JUnit Platform after Shadow writes it. Where a consumer
sees a difference:

- `Game.override` takes a 26.1 `GameRule<T>` and its value, one method where there were a boolean and an integer
  overload; a call such as `game.override(GameRules.KEEP_INVENTORY, true)` compiles unchanged once the rule is named
  by its 26.1 constant.
- A scene's `gamerules` and a script's rule overrides name rules by their 26.1 ids, `keep_inventory` or
  `minecraft:keep_inventory`; the camel-case names such as `keepInventory` are refused as unknown. `time.frozen`,
  `weather.frozen` and `mobSpawning` set `advance_time`, `advance_weather` and `spawn_mobs`.
- The time of day is the overworld clock's, and weather is the server's, which 26.1 keeps for every dimension.
- A plot's chunks are held by one ticket type the plot does not save; 26.1 merges tickets of one type and level, and
  no two plots share a chunk, so no plot's lease reads another's.
- A recipe's ingredients are items without components, read from its placement information, and an ingredient whose
  tag is empty is an empty cell rather than a barrier.
- On NeoForge, a block's energy `canReceive` and `canExtract` try one unit without committing, since 26.1's energy
  handlers have no such query. They answer whether the block would take or give energy now, not whether it is an
  input or an output: a full block cannot receive and an empty one cannot extract.

**Compiled**, and the JUnit suites of every module pass; no scene has run on 26.1 yet.

### A Loom 1.19 run starts from its own classpath and run directory

Loom 1.19 writes a run's classpath into an argument file only as its run task executes, and holds the run directory as
an absolute directory. A launch read that file as the classpath, so it started whatever game an earlier run of the same
task had left there, or failed where none had run; and it put the project directory in front of the run directory, so
the game started in a directory that did not exist. The launch now leaves that argument file out and writes the run's
classpath itself, and takes an absolute run directory as it is. **Green in the self-test suite**: WorldDriver's
validation scripts start on Fabric 26.1.2 with a 1.21.1 argument file left in place.

### A dedicated server keeps ticking with no player online

26.1's server pauses a minute after its last player leaves, by its `pause-when-empty-seconds` default, and a suite runs
long stretches of scenes with no bot joined: the server logged "Server empty for 60 seconds, pausing" and the next
scene never started. Provisioning now puts `pause-when-empty-seconds=0` into `server.properties` beside the other forced
keys; a server without the setting ignores it. **Green in the engine's tests**; found in WorldDriver's NeoForge suite.

### The agent outlives a game's recorder listener at shutdown

On Java 25 a flight recorder listener's `Error` reaches whoever changes a recording's state. When the agent closed its
thread recorder after NeoForge had closed the game's module loader, Minecraft's listener threw `NoClassDefFoundError`
and ended the agent's thread, so it sent no more heartbeats and no longer ended a game that outstayed its grace period.
The agent now closes the recorder past such an error. **Green in the agent's tests**, against a listener that throws as
Minecraft's does.

### The CLI bundles the Fabric mod jar

On 26.1 the Fabric module's `runtimeElements` is its own classes, as NeoForge's is, and the CLI took that for the mod;
it takes the Shadow jar for both loaders now. **Green in the CLI's tests.**

### The test engine reads Java 25 test classes

It found tests by reading their class files with ASM 9.7.1, which refuses Java 25's, so a suite built for Minecraft
26.1 failed in discovery with an `IllegalArgumentException` from `ClassReader`. It uses ASM 9.11.1 now. **Green in the
self-test suite**: WorldDriver's validation scripts on NeoForge 26.1.2.

### The plugin works with Loom for a Minecraft without obfuscation

Loom's remap-free plugin, the one for Minecraft 26.1 and later, refuses remap configurations, so applying the
StageWright plugin beside it stopped the build with "Cannot get remap configurations in a non-obfuscated environment".
Under that Loom the mods a suite's runs get are now plain jars in `stagewrightTestRuntime`, under the run source set's
runtime classpath, as under ModDevGradle. A Loom that remaps is unchanged. **Compiled**: WorldDriver's build on
Minecraft 26.1.2 with Loom 1.19.6 configures with it; no suite has run on 26.1 yet.

### A multi-loader build writes its launch specs on Gradle 9

On Gradle 9, a build with its suites on the root and its runs in loader projects stopped writing the launch specs with
"Resolution of the configuration ':fabric:testmodRuntimeClasspath' was attempted without an exclusive lock": reading a
run's launch resolves its project's configurations, and Gradle 9 lets only that project's tasks do so. Each launch is
now read by a task of its own in the run's project, `stagewrightLaunch<Suite><Topology>Primary` or `…Companion`, which
writes it to that project's `build/stagewright/launch/`, and `stagewrightLaunchSpecs<Suite>` puts the specs together
from those files. The classpath argument file moved there too, from `build/stagewright/launches/<suite>/classpath/`. A
suite set up wrongly still fails only when it is run. **Green in the self-test suite**: on Gradle 9.9.2, with the
change below, `wd.jupiterSmoke`, a dedicated server with a client joined to it, passed on Fabric and on NeoForge in
WorldDriver's build; the functional tests run on Gradle 8.14 and 9.9.2, one of them with its run in another project.

### A suite on the root gives its loader project the default mods on Gradle 9

On Gradle 9, a build with its suites on the root and its runs in a loader project, as with `loaderProject = ':fabric'`,
started its games without StageWright's mod, so a joining client sat on the title screen until the stall watch ended it,
and the tests compiled without the default JUnit Jupiter. The plugin found the suite of a loader project by comparing
project objects, and Gradle 9 hands each project its own view of another, so none matched. It compares them by path
now. **Compiled**: the functional tests run on Gradle 8.14 and 9.9.2, and the suite-on-the-root case fails on 9.9.2
without the path comparison.

## 2026-11-28

### A joining client no longer waits forever on Mojang before it dials

On its first dial, vanilla fetches Mojang's list of blocked servers, and it sets no timeout. When Mojang's services
stopped answering, a scene's client sat on the connect screen and sent the server nothing until the director gave up
after 6000 ticks with "client never reached a world". The engine now starts a joining client with 15-second default
timeouts for URL connections (`sun.net.client.defaultConnectTimeout` and `defaultReadTimeout`), unless its launch
sets them itself, on its command line or in `JAVA_TOOL_OPTIONS` or `JDK_JAVA_OPTIONS`. They hold for every URL
connection in that JVM that sets no timeout of its own, a mod's download too, so one that waits more than 15 seconds
for a byte now fails. When the fetch is given up on, the list is skipped and the dial goes on. **Green in the self-test
suite**: with Mojang's requests sent to a proxy that never answers, a WorldDriver client scene's client stayed on the
connect screen for 6000 ticks before this change, and with it joined 16 seconds after its dial; a launch that set a
45-second read timeout kept it. Unit tests cover which launches get the timeouts.

### A dial stuck on the connect screen says where it waits

A dial stuck before its handshake logged nothing until the director's 6000-tick limit. One still on the connect
screen after 30 seconds now logs a warning with the stack of vanilla's connector thread, marking threads an earlier
dial left, or says that this dial's thread has ended, which means the login was sent and the server has not finished
it. A warning rather than an error, because a large pack's login can hold the screen that long and still succeed.
For scale, a real client of a 228-mod pack reached a test server's world 6.4 seconds after its dial. **Green in the
self-test suite**: with Mojang's requests sent to a proxy that never answers, a WorldDriver client scene logged the
warning after 600 ticks with the stack down to `MojangBlockListSupplier`, then joined once the request timed out.

## 2026-11-24

### A plot waits for its chunks while any plot's keep coming

A plot's lease waited a fixed 1200 ticks for its chunks. Every plot leased at once shares the server's chunk workers,
so when a suite starts all its classes together the last plots in the queue wait behind the others, and one run
failed 85 tests at once with "the chunks of Plot[…] to load did not hold within 1200 ticks" while generation went on.
The wait now gives up only when no waiting plot has had a chunk become ready for 1200 ticks, or after 6000 ticks in
all, and the failure says how many of the plot's chunks were ready and which of the two it was. **Compiled**, with
unit tests of the rule.

### A NeoForge scene client starts without FML's early window

FML's early loading window crashed a scene's client once in its loading overlay, before the client reached the world
(`BootstrapMethodError: FileSystemNotFoundException` in `RenderElement.memoryInfo`), failing the whole scene. Nobody
watches that window in a scene, and FML reads its switch only from `config/fml.toml` in the game directory, so the
engine now sets `earlyWindowControl = false` in the scene's own copy of that file, keeping its other lines, for a
client launched with a `forgeclient` target. A scene whose `clientFiles` write `config/fml.toml` itself is left as it
says. **Compiled**, with unit tests of the detection and the file edit.

## 2026-11-07

### A method a mod registers on the client alone can be called on a joined client

Where a client joined a dedicated server, the test's `Client` forwards the server's methods to it, built from the
server's registry when the test first connects. A method a mod registers on the client side alone was not among them,
so `t.client().call` answered `unknown method` from the server without asking the client. A name the forwarding lacks,
outside `mc.*`, now goes to the client as given and comes back as the client answers, its errors included, a dropped
connection or a timeout as the same error a forwarded method gives. Java tests get the same
through the new `Client.call(method, params)`; `client.registry()` still offers only what the server has too, since the
server cannot type a method it has no class for.

### A process still exiting is given 15 seconds, and a scene's report reaches the CLI's XML

A process found in a scene's directories once its games ended now gets 15 seconds to exit before it is reported,
instead of three. A pack's crash watcher that saw the client stop cleanly checks its licence over the network before
it goes, which took longer than three seconds, so it was reported as something the game left behind. The wait is spent
only while such a process is alive, and the configuration parameter `stagewright.leftovers.settleSeconds` sets another
(a system property works too), from 0 to 3600; a value that is not one is warned about and the 15 seconds kept,
rather than stopping the run. The report now says the process is still running that long after the games ended,
rather than calling it left behind, and cuts each command line at 300 characters. The CLI's JUnit XML dropped every
entry a scene itself reported, the `leftover` one included, since only a test's entries were written; a scene's
entries now go into the `<properties>` of its own `<testsuite>`, after the ones there. That includes its `directory`,
`serverPort` and `mods` entries. Characters XML 1.0 cannot hold become `?`. The CLI now deletes the `TEST-*.xml` an
earlier run left in its reports directory before it runs, as Gradle does: splitting by scene took an old
`TEST-<scene>.xml` for a new one and kept it as `TEST-<scene>-scene.xml`. Unit tests only; not yet run against the pack
that showed it.

### A test can read the custom payloads mods send a bot

`Bot` gains `payloads(Class)` and `clearPayloads()`. A test could read what the server said to a bot, but not an update
a mod pushed to it, such as a fresh snapshot sent to a player whose rank changed. `bot.payloads(MyPayload.class)` is
each such payload of that type since the bot connected, configuration included, in the order sent, the object the mod
sent: nothing encodes it for a bot. The last 256 on each channel are kept; a respawn keeps them and a reconnect
starts afresh. WorldDriver keeps payloads only once a test run has started, so a game no test run started keeps none.
A mod that checks first whether the player has its channel (NeoForge's `hasChannel`, Fabric's `canSend`) sends a bot
nothing, as a bot negotiates none. Java tests only; scripts do
not have it. Needs WorldDriver with `Inbox.payloads(Class)`.

### What a game leaves running is reported

Once a round's games have ended, any process still running in their directories, or naming them on its command line,
is reported: as a `leftover` report entry, as a warning, and in the game's log. Such a process is reported, not ended.
Ending a game already ends what it started while it ran. This catches what it starts as it goes down, such as a crash
watcher's own JVM, which is no longer below the game once the game is gone. A process found gets three seconds (15 since the entry above) to exit
first, so one still going down with its game is not reported. Only processes started after the round's game count:
a scene's directories are made again on each run, so what an earlier run or round left there would name them too. On Linux the scan also reads each process's working
directory; elsewhere it has only command lines, and on Windows, where the system shows a process's executable but not
its arguments, it finds nothing.

Verified: in unit tests.

### The joined client stops itself before it is killed

When its server is gone, a client that joined a dedicated server now gets the time to stop on its own, through
Minecraft's stop, before it is killed. Until now the runner killed it as soon as the server's run was over, so
Minecraft's stop never ran. A pack's crash watcher, such as CrashAssistant, took that for a crash and opened its
window on the desktop. It also left its own JVM running after the run.
- Once the server has finished its run and gone, the client has 10 s to say it is done, which it says only when it is
  about to stop.
- A client that said so gets the agent's grace plus 10 s to exit. After that it is killed.
- A client that does not say so is killed: one still loading, one kept open with
  `stagewright.client.exitWhenDone=false`, or one that stalled.
- After a round that failed, both games are killed at once, as before.
- What the client started while it ran is still ended with it.
- A peer server is ended at once, as before.

Verified: green in the self-test suite. In worlddriver's `wd.jupiterSmoke` on NeoForge and on Fabric, 70/70 passed, and
the client stopped itself ("Stopping!" in its log). Not run with CrashAssistant itself.

### A test can disconnect the real client and connect it again

`Client` gains `disconnect()` and `reconnect()`; in a script they are `t.client().disconnect()` and
`t.client().reconnect()`. They do for the real client what `Bot.disconnect()` and `Bot.reconnect()` do for a bot,
which has no client and so gets no mod's packets. This makes it possible to test what a player is sent on joining:
change something on the server while the client is away, then reconnect it.
- `disconnect()` leaves the server the way the pause menu's Disconnect does, and returns once the server has taken the
  player off its list.
- `reconnect()` joins the same server under the same account, and returns once the client is in the world, past the
  loading screen.
- Both work only where a client joins a dedicated server. On an integrated server they throw, because there the client
  hosts the game.
- A test that ends with the client disconnected has it reconnected before it releases its locks. Only that test does
  this, whether it is a Java or a script test, and if the reconnect fails, the test's soft checks and bot handovers
  still run first.
- If the run ends with the client still disconnected, for example after a crash, the stopping server tells the client,
  and the client closes as it does when the server stops under it. If the client never hears, it closes on its own
  after 5 minutes.
- A reconnect that fails stops dialling and leaves the client disconnected, so a later reconnect can try again. It
  does not shut the client down.
- A script test that uses `t.player()` or `t.client()` without `locks: ['client']` can now find the player missing,
  because it may run while another test has the client off the server. Two of worlddriver's own script tests were
  missing the lock and failed this way until they declared it.

Green in the self-test suite on both loaders: worlddriver's `wd.jupiterSmoke`, every Java class plus
`jupiter-handles.js`, 70 of 70. That includes a test checking that a line the server sends at login reaches the
client that joined again, and that the player came back from its save with what it was given before leaving. It
also includes one Java test and one script test that end with the client disconnected, each followed by a test that
finds it back. Not run in a game: the run ending with the client disconnected, and a reconnect that fails.

## 2026-11-06

### Two tests that take the client no longer run at once

Tests run concurrently by default, and two in one class that both took the `Client` drove the same screens: a third
party's test closed a screen and opened the main menu while the other was clicking in it, which failed only under load.
A test method taking a `Client` or a `Player` parameter now holds the new `Locks.CLIENT` without declaring it, so such
tests run one after another. A script test can't be read for its use of the client ahead of running, so it names the
lock in `locks`; one that calls `t.client()` or `t.player()` without it while script tests run concurrently logs a
warning, once per test. **Green in the unit tests**: which tests take the lock, and when the warning is given; in a
game, see below.

### A test may change on a peer what its locks let it change in its game

A session on a peer was checked against no locks at all, so every `override`, `overrideTime`, `overrideWeather`,
`overrideTickRate` and `freezeTicks` a test called there was refused, with advice to add a lock that the test already
had. The game now sends what the test holds when it opens the session, and the session is checked against that; the
locks themselves stay held in the game, which keeps its other tests off the peer too. A peer the test reaches without
those locks still refuses, naming the lock. **Green in the unit tests**; in-game result below.

### A peer's failures arrive as what they were, and a refused session leaks nothing

A soft check that failed on a peer reached the game as an error: ending the session there wrapped it in an
`IllegalStateException`, and giving the session back here wrapped it again. Both now keep an assertion one, and the test
fails rather than errs. A session the peer refused left its connection open, one more for each `t.peer(name)` a script
retried; and one whose answer was lost could stay open on the peer. The connection is now closed, after asking the peer
to end the session in case it holds one. A `NaN` or an infinity sent to a peer failed inside the JSON layer with a
message about something else; it is refused now, saying JSON has no such number, while a big integer past a double's
range is sent as it is. **Green in the unit tests**.

### Tests waiting on ticks give up once the game has crashed

After `game.crashNow()`, a test running beside the crashing one and waiting on ticks waited out its whole budget, up to
twenty minutes for a long wait, before the run could halt the game: a crashed server runs no ticks, and the wait never
asked. It now stops waiting at once and is left to the next game, as a test the crash kept from starting is, rather
than reported skipped. **Compiled** only: the crash scene's test runs alone, so no test of this suite waits beside it.

### A condition that loads a chunk is no longer called parked

An await condition that loaded or generated a chunk on the server thread, which a pack's worldgen can take seconds to
do, failed as one that kept the server thread waiting: there the thread parks a tenth of a millisecond at a time between
the tasks it runs, so it read as waiting on every sample. A thread whose innermost wait is the loop's own,
`BlockableEventLoop.managedBlock`, is doing the work it waits for, and is now let be. Only the innermost counts: a
future's `get` waits in `ForkJoinPool.managedBlock`, and one a task run inside the loop's wait waits on is still caught.
**Green in the unit tests**: a condition that waits that way for three seconds passes, and one waiting on a future,
on its own or inside the loop's wait, still fails.

### `mc.test.logs` hears loggers that keep their events from the root

The capture listened on the root logger only, so a logger a pack's log4j2.xml sets `additivity="false"` on was never
heard, and neither was anything after a mod loaded a configuration of its own: a test asserting no error from a mod
passed while the log showed one. It now also listens on each logger that keeps its events from the root, which hears
each event once, and again on any configuration loaded later, started again if the old configuration stopped it.
**Green in the unit tests**, through log4j itself.

### A deactivated condition no longer skips a scene's tests outside the game

A scene whose tests were all disabled by a condition read outside the game started no game. With
`junit.jupiter.conditions.deactivate` naming that condition's evaluator, which tells Jupiter not to run it, that skipped
tests the game would have run. Its patterns are now read as Jupiter reads them, from this engine's configuration and
from the game's `-D`, on its command line or in `JAVA_TOOL_OPTIONS` or `JDK_JAVA_OPTIONS`, and a condition they name
disables nothing outside the game either. **Green in the unit tests**.

### Two tests that take the client run one after the other in a game

The client lock above, in a game on NeoForge with its client: WorldDriver's client scenes ran under it, one test at a
time, and one of them, which read the client's chunks around the player at its start, failed every time. Run
concurrently it had always come early; run in turn, it came right after a test that moved the player, before the client
had the chunks there. That test now waits for them. The lock is **green in the self-test suite**; the results are below.

## 2026-11-05

### Excluding a mod no longer excludes the mods that depend on it

`mods.exclude: [luckperms]` also left out every jar whose `neoforge.mods.toml` listed luckperms as a dependency,
optional or not, and said nothing: a dependency's table names the mod it depends on as `modId`, the same key as the
jar's own, and every `modId` in the file was read as one of the jar's ids. A third party's pack lost two such jars from
two scenes. A jar's ids are now only those under `[[mods]]`, and the engine's output says what each scene's
`mods.exclude` left out, which before only a scene report entry the command-line runner does not record said.
**Green in the unit tests**: a jar declaring an optional dependency on the excluded mod is kept.

### A bot message's key is found under the empty component a command's failure wraps it in

`Bot.Message.key()` read only the line's own component, so a refusal sent with `sendFailure`, which wraps the message
in an empty red component, had no key: a third party's test asserting which refusal a command gave failed on it. The
key is now the first translatable part's, the line itself first and then what is appended to it in order. **Green
against a third party**: the test that failed on it reads the key from `key()` directly and its suite passed on the
republished snapshot.

### A test can read what the server said to a bot

A mod that answers a player with a message, a refusal on the action bar for one, could be tested for what it did
but not for what it said: a bot's connection threw every packet away, and a fake player drops messages too.
`bot.messages()` now gives the chat, system and action bar lines the bot's client would have shown since it joined,
each with its kind and, for a translatable line, its key; `bot.clearMessages()` forgets them, and a script's bot handle
has both. Needs WorldDriver's bot inbox from the same day. **Green in the self-test suite** on both loaders:
worlddriver's `JupiterBotMessagesTest` reads an action bar key, a system line, `/say` as chat and the lines kept
through a respawn, and `jupiter-handles.js` reads what `/title … actionbar` and `/tellraw` sent (NeoForge). **Green
against a third party**: a mod's 297-test gate, whose tests assert by key which refusal a bot was shown on the action
bar, passed on the republished snapshot.

### A game that died says its exit code, and the signal that ended it

A game, or a scene's peer or joined client, that died before its run was over failed the scene with `PROCESS_DIED`
alone, which could not tell a game that exited by itself from one that something on the machine ended: a third
party's peer vanished once with nothing in its log and nothing in the system's, and that was all there was to go on.
The failure now gives the exit code, and the signal a code above 128 stands for: 143 is SIGTERM, which lets the JVM
run its shutdown hooks and so leaves a log that just stops, and 137 is SIGKILL. **Green in a local run of the
command-line runner**: a peer sent SIGTERM during a test failed the scene with `its exit code was 143 (SIGTERM,
128 + 15)`, its log ending as the third party's had.

### A scene can run a second dedicated server, and its script tests reach it

A pack whose servers share an economy through a hub could test a listing made on one server and bought on another
only by hand: two scenes could run at once but not see each other, and a test reached one game. A scene now declares
`peers: {b: {files: …}}`, and the engine starts peer `b` beside its game from the same topology, with the same mods,
in a scene directory, world, port and log of its own and with its own files. The peer runs no tests. It loads the
scene's script files for the steps they register, and serves them over its WorldDriver: `t.peer('b')` in a game's test
answers the peer's own `t`, with `step(name, args)`, `waitUntil(step, args, options)` and handles (`bot`, `plot`,
`capability`, …) whose methods run there, all as JSON. A function cannot be sent, since the script engine keeps no
source of one, so what runs on the peer is a named step, which the peer has too. A failure there is thrown in the game
with the peer's message, stack and log; a peer that dies or stops before the run is over fails the scene, naming its
log, and each failure names the peer's log beside the game's. What a test leased on the peer is given back with the
test. A script's bots and player also now carry the name and UUID the server has for them, and `bot.disconnect()` and
`bot.reconnect()` log a bot out and in the vanilla way, so the same name is the same player on both servers and its
save is read back. One peer, beside a dedicated server alone, for now. **Green in the self-test suite**: on both
loaders, `wd.peers` runs a step and a waitUntil on the peer, uses its bot and plot handles, sees a bot logged out of the
game join the peer as the same UUID with the peer's own save, has a bot the peer leased gone after its test, and has a
failure on the peer reported with its log; on NeoForge, killing the peer during a test failed the scene naming it.

### An await condition that waits on the server thread fails at once, saying so

An `await()` condition runs on the server thread after each tick. One that waited there for a future the server
thread completes, as a mod's service does in a server task, held the only thread that could complete it: the wait
ran out at its own timeout, and the test failed with that timeout, which read as the service not answering. The wait
now watches its condition, and once the condition has kept the server thread waiting for two seconds the test fails
with an assertion that names the condition, says why such a wait cannot end, and carries the server thread's stack.
A condition that is only slow, still working, is left to its budget. **Green in the self-test suite**: on both
loaders, a `wd.jupiterSmoke` test whose condition waits for a task it queued on the server thread fails with that
assertion, its stack the server thread's, before the condition's own wait would have ended.

### A variable an earlier build had no longer reaches the game of a build without it

A run task's environment starts as a copy of the whole environment it was configured in, and the configuration cache
keeps that copy. The launch spec compared it with the environment at execution to keep only what the run sets, so
under the cache a variable an earlier invocation had, and the current one never set, read as the run's own: it was
written into the launch spec and reached the game, which on a third party entered a branch the build had not asked
for and held the scene until it timed out. What the run sets is now told apart where it is configured, so only
that is written; each variable is then an input of the configuration cache, and a changed one configures anew.
**Green against a third party**: with the variable unset after builds that had set it, no launch spec carried it
and the game did not take its branch, and set to empty after a build with it set, the same held. One the
environment has and the run does not set is inherited where the task executes, not where it was configured. The
plugin's functional tests reproduce it under `--configuration-cache` and keep what the run task sets itself.

### A test that did not run says why in Gradle's JUnit XML

Gradle writes a skipped test's `<skipped>` element with a message only for a test that was aborted, an assumption that
failed; the reason given with a skip it drops. So every test the engine reported skipped, for an unmet `@Requires`, a
condition in the game, a disabled scene or a topology the run could not launch, read as a bare `<skipped/>` in CI,
which a third party noticed. Each such test is now reported aborted with the reason, which Gradle, the command-line
runner's report and the IDEs all still count as skipped; a container is started and finished around its tests. **Green
in the self-test suite**: on NeoForge, the three `DrownRiseTest` tests a dedicated server cannot run read
`<skipped message="@Requires: this game has no CLIENT" type="org.opentest4j.TestAbortedException">` in Gradle's
XML, still counted skipped, and the same tests pass in the scene with a client. A class a mod's own
`ExecutionCondition` disables, as a third party reported, gives each of its tests the condition's reason the same way:
checked on NeoForge with a throwaway class against the snapshot (2026-11-06).

### A scene whose tests are all disabled starts no game

Jupiter's conditions were judged only inside the game, so a scene whose every test was disabled by an environment
variable that was not set still started its game, about 50 s on a third party's pack, only to skip them all. The
engine now reads `@Disabled`, `@EnabledIfEnvironmentVariable` and `@DisabledIfEnvironmentVariable` from the class
files and judges them with the environment the game would get; when they disable every test of a scene, each is
reported skipped with its reason and no game starts. A scene with a test that any other condition guards starts as
before. **Green in the unit tests**: class-level and method-level conditions skip without a game, and a test left
enabled, or enabled only by the topology's environment, still starts it.

## 2026-11-04

### Stopping the runner stops the games it started

A scene ended its games in a `finally`, which a SIGTERM to the command-line runner or to a Gradle test worker skips, so
the server and the joined client of a third party's run were left behind holding their port and world, a client hung
in `glfwCreateWindow` among them. The engine now ends every game it started that is still running when its JVM exits:
each is asked to end, and after 10 s it and what it started are killed. A SIGKILL still leaves them. **Green against a
third party**: with its client hung in `glfwCreateWindow`, a `dedicatedServerWithClient` run's runner, server and
client were all gone within 2 s of a SIGTERM to the runner, which exited 143.

### A failed test says where its game logged, and a run's logs outlive the next run

A scene's directory was made afresh as the scene started, so a crash report or `latest.log` from a run that had
failed was gone as soon as anyone reran it, and a failure message gave no hint where to look before then. The next run
of a scene now moves the run before's `stagewright/logs/`, `logs/latest.log` and `crash-reports/` to
`stagewright/history/<scene>/<when it ended>/`, keeping the newest five, and every failed test's message ends with a
line naming the game's log, its crash-report directory, and the joined client's log when there is one. **Green in the
unit tests**.

### A test can assert what the server or the client logged

`mc.test.logs` lists the warnings and errors a JVM of the game logged after a mark, by level and by logger prefix, each
with its thread, formatted message and exception; asked through `game` it reads the server's log, through `client` the
client's. `Logs.of(registry)` wraps it for a Java test, and throws rather than answer empty when lines that may match
are no longer kept. A test could only read `latest.log` after the run until now. **Green in the self-test suite** on
both loaders: a warning the dedicated server logs and an error the joined client logs are each read from their own
side's log, with the error's exception.

### A download that stops halfway is retried instead of waited for

The command-line runner's downloads had a time limit only until a response's headers arrived, so a mirror that sent
part of a library and then nothing held a client install for 70 minutes on a third party, with no output and no error.
A request now gives up once nothing has arrived for 30 s, headers or body, and is retried and then fetched from the
next source as any failed one is; when every source fails, the run ends with exit code 3, saying which file. **Green
in the unit tests**: a server that sends half a file and stalls is given up on three times in about two seconds, and
the file comes from the next source.

### A test can disconnect a bot and reconnect it

`bot.disconnect()` closes the bot's connection and returns once the server has taken it off the player list, through
the path a client's departure takes, so each loader's logout event fires and the player is saved. `bot.reconnect()`
joins it again under its name, the same player from that save, with the login event fired and nothing reset, where a
bot joining for a test starts with an empty inventory. Until now a bot only left with its test, or across a restart.
**Green in the self-test suite** on both loaders: a bot left in the nether with diamonds logs out once with them, and
logs in again as the same UUID, in the nether, where it stood, with them.

### The tests a quit or a crash kept from starting run in the next game

A test that called `game.quitNow()` or `game.crashNow()` left the round's tests it had not started skipped, and the
build passed with them never run: 24 tests of a third party's scene. They now run in the next game, on the same save,
and every later round moves one game on, so a test restarting after the one that quit or crashed runs after them. A
test that is still not run when the scene ends fails. **Green in the self-test suite** on both loaders: a test waiting
on the crash test runs in the game after the crash, and the crash test's dependent in the one after that. **Green
against a third party**: a scene whose classes the crash kept from starting ran all 39 of its tests over three games.

### A test can crash its game and check what the next round comes back with

`game.crashNow()` ends the game as a killed process ends, for a mod whose data must survive one: the server stops at
the end of the tick under way and saves nothing more, not a chunk and not a player's data, a kept bot's included. Once
the round's results are sent the JVM ends with `Runtime.halt`, and a test with `@DependsOn(afterRestart = true)` starts
on the same save with only what had reached the disk. After the call nothing may touch the game: a `game` call fails
and says why, and nothing the test changed is put back. **Green in the self-test suite** on both loaders: a block placed
and diamonds given after a save are gone after the restart, the ones before it are there. **Green against a third
party**: a mod's crash test, transactions at every stage settled once after the restart, in a full suite of 224.

### A test can read the toasts its client shows

`mc.test.toasts` (`TestQueriesBlockingApi.toasts`, through `client.api`) lists the toasts the client shows and the ones
queued behind them: each one's class, and for vanilla's system, tutorial and advancement toasts its title and message
as plain text. A mod's own toast class is named only, its text being wherever that class keeps it. A dedicated server
answers `capability_unavailable`. **Green in the self-test suite**: on both loaders, an advancement the server grants
shows its toast on the joined client.

### A joined client answers `mc.test.*` from its first call

A client joining a dedicated server registered StageWright's methods on the first tick it spent in the world. The server
starts its tests once the player has joined, which can be before that tick, so a test's first `mc.test.*` call to the
client could be answered `unknown method`. The client now registers them as soon as WorldDriver's API is up, before it
joins. **Green in the self-test suite**: the toast test above, whose first call is to the client, failed this way on
both loaders before.

### A game that ends while chunks are generating stops instead of hanging

A run that ended with chunks still generating hung in vanilla's stop until it was forced down 30 s later, an
execution error after every test had passed: 12 runs of 17 on a third party. Its bots had joined and left while
the chunks around them loaded, so generations were cancelled after their last step had been queued for the main
thread; each keeps its claim on its chunks until that step runs, at about twenty chunks a second, and the stop
unloads with an always-true deadline, so a claimed chunk's unload requeues itself forever and the step never runs.
The stop's loop is now given what it needs to finish. Each level's chunk tick has a 2 ms deadline, so it returns.
Each round then leaves the main thread's queued tasks 10 ms, measured from the wait itself: vanilla sets the round's
millisecond before the chunk ticks, so they use it up and the queued tasks never run. With the deadline alone, a stop
still hung 6 runs of 10. The run halts the server as soon as the tests are done, with no wait. **Green against the third
party**: 10 runs of 10, each stopping 1.2 to 2.4 s after `Stopping server`, and each whole build about 20 s quicker
than with the minute's wait for the chunks to settle that this replaces.

### A ModDevGradle dedicated server opens no window

The generated server runs passed no `--nogui` under ModDevGradle (Loom adds it), so on a machine with a display
the server opened its window, whose AWT threads outlived the game. **Green against a third party.**

### A passed scene keeps the game's `latest.log` alone

Of the game's `logs/`, a scene that passed now keeps `latest.log` and drops `debug.log` and the rotated logs,
tens of megabytes a scene in a dev run. Its crash reports are kept as before. **Green in the unit tests.**

## 2026-11-03

### Every project that applies the plugin gets its suite's dependencies

In a build where two projects each applied the plugin and declared a suite, the second project's
`stagewrightTestCompile` and `stagewrightTestRuntime` came up empty, so its tests could not compile against
StageWright, WorldDriver or JUnit. The first project to apply the plugin made those configurations in every project,
with defaults only for its own suites, and the second found them already made and added nothing. Each project
applying the plugin now adds the defaults of its own suites to configurations whichever made them. **Green against a
third party**: a ModDevGradle build of a core mod and an addon, each with its own suite.

### A bot is hurt, dies and respawns, and a parked one is moved only by its steps

WorldDriver's bot could not be hurt, so a test of damage or death needed the real client's player and a topology with
a client. Its player now takes damage and dies as any player does, and `Bot.respawn()` (`bot.respawn()` in a
script) brings it back, the handle then driving the player that replaced it; game mode and `abilities.invulnerable`
make it invulnerable. With the same change a bot no driver steps is updated by the server every tick, so `park()`, and
`@Bot.Parked`, now take a bot off that update as well as the tick list: a parked bot still moves only by the
ticks and steps it is given. **Green in WorldDriver's full suites on NeoForge and Fabric.**

## 2026-11-02

### A scene that passed keeps the game's own logs

A scene whose tests all passed kept only `stagewright/`, whose logs are the game's standard output at INFO. The game's
`logs/` (`debug.log`, with the loaders' DEBUG and TRACE lines) and `crash-reports/` were deleted, so a scene that
passed while something it did not assert went wrong left nothing to look into; the loader's judgement that had a
modpack's client skip its launch plugins was in `debug.log` alone. Both are now kept beside `stagewright/` until the
scene next runs. **Green in the test engine's unit tests.**

### The command-line runner carries WorldDriver

StageWright requires WorldDriver, and the runner carried only StageWright, so every pack fetched a WorldDriver build
whose version had to fall in StageWright's range — the step that fails looking like the mod not working — and passed
it with `--mod`. The runner now carries the build it was built against, for each loader, and loads it when the pack's
`mods/` and `--mod` have none. A pack shipping its own WorldDriver still gets that one, refused as before when it is
out of range; `--mod` now only replaces the carried one with another build. On Fabric the carried WorldDriver needs
Fabric API; a pack with no jar that is Fabric API by id is warned before the game starts, not refused, since a mod
that provides or nests it satisfies the loader. Which of StageWright and WorldDriver to load is decided once, from the
mods that actually load: a `--mod` jar is skipped when `mods/` has a file of its name, and that skipped jar no longer
counts as the pack having a WorldDriver.
**Green in the CLI's unit tests and the packaging check.**

### A scene's `mods/` is a real directory, and the scenes run under `stagewright/runs/`

A scene's directory linked the topology's `mods/` as a whole. NeoForge's FML lists `mods/` for its launch plugins
(`ITransformationService`, `IDependencyLocator`) with a walk that does not follow a link it starts at, so on NeoForge
every such jar was skipped without a word while the ordinary mods still loaded; in a modpack whose client depends on
one, the client crashed four seconds in on a Mixin configuration that plugin was to provide. Every linked directory,
`mods/` and `libraries/` among them, is now a real directory whose entries are links, so no other directory a mod lists
the same way can lose its contents alike. A file the game creates at such a directory's top level is now the scene's
own rather than the topology's.

A directory a scene ran in under the old location is not packed with the tests by the command-line runner, which
would have followed its links into the pack's mods and libraries (one such directory made a 159 MB tests jar); the
runner names it in a warning, to be deleted.

The scenes' directories also moved from `stagewright/scenes/<scene>/` to `stagewright/runs/<scene>/`.
`stagewright/scenes/` is where a pack keeps its scene files, so a consumer that put fresh ones there before the next
suite deleted the last suite's logs and `store.json` along with them. Anything that reads a scene's logs, JUnit XML
or `store.json` by path reads it under `runs/` now. **Green in the test engine's unit tests**; not yet run by the
modpack that found both.

## 2026-11-01

### A plot is handed over once its chunks tick entities, and an entity it cannot remove is named

A plot waited only for its chunks to be loaded, but a chunk reaches the entity-ticking level its ticket asks for some
ticks later — hundreds, with several games sharing the processor — and a mob placed meanwhile stood still, failing
timing-sensitive tests of a third-party mod. The lease now waits for entity ticking too. And a mod that refuses an
entity's removal left it in the world when the plot was emptied or put back, to turn up unexplained in a later test's
plot at the same place; each such entity is now named in a warning in the game's log. **Green in the self-test
suite**: WorldDriver's whole suite with three scenes at once, NeoForge all passing, Fabric failing only
`ClientDigTest` and `ClientWaterTest`, known to fail under load. Not yet run by that mod.

### Each scene runs in a directory of its own, and several scenes can run at once

A suite with several scenes ran them one after another, each mostly waiting for its game to start, and could not do
otherwise: every scene of a topology wrote into the topology's one directory — deleting its world, rewriting
`server.properties` and `files`, putting them back after — so two at once would have wrecked each other.

Each scene's games now run in `<topology directory>/stagewright/scenes/<scene>/`, made as the scene starts: settings
(`config/`, the top-level files) copied, the world and logs left out, the rest (`mods/`, libraries, caches) linked.
Nothing is put back any more; the topology's directory is never written. **This moves every artifact**: a scene's
logs, `store.json` and the game's JUnit XML are now under `stagewright/scenes/<scene>/stagewright/` rather than
`stagewright/`, and no longer replaced by the next scene's. A scene whose tests all passed keeps only those; one with
a failure keeps its whole directory, world included, until it next runs. What a game writes into its config is no
longer seen by the next scene. A topology with `cleanWorld = false` still hands its world on, through a link.

On top of that, a suite's `maxParallelScenes` (Gradle property `stagewright.parallel.scenes`; the CLI's
`--parallel-scenes`) runs that many scenes at once, of which `maxParallelClients` (default 1) may start a client,
since clients share a display and Minecraft slows the window without the focus. Both default to 1, as before. A fixed
`serverPort` with more than one scene at once fails the task. The command-line runner's server now listens on a free
port too, rather than the pack's, so its scenes can run at once and a pack server already up does not stop them.

**Green in the self-test suite**: WorldDriver's whole suite on both loaders, one scene at a time (NeoForge 847 s,
Fabric 871 s) and three at once (478 s, 506 s). The failures across the four runs were all in tests already known to
fail under load: `ClientDigTest` and `ClientWaterTest`, 12/12 passing on both loaders run alone; a bot-handover test
that asserts a bot left in mid-air has not yet fallen; and one game whose world save outlasted the 30 s grace once.

### Each scene's server gets a free port unless the suite fixes one

Two builds running their suites on one machine both started their dedicated servers on 25621, so the second one's
scenes all failed as "Failed to initialize server", with the bind error only in the game's log. With `serverPort`
unset the engine now picks a free port as each scene starts and tells the joining client; a fixed `serverPort`
behaves as before. A server that cannot bind its port fails its scene saying so, with the cause from its log. The
generated server run now carries `--port {stagewright.freePort}`, so starting it by hand needs `serverPort` set.
**Green in the self-test suite**: WorldDriver's whole suite on both loaders on free ports, run while the third
party's own suite held its fixed port on the same machine; four client-movement scenes that failed under that load
passed again run alone.

Found while a third-party mod moved its tests onto StageWright. All **green in the self-test suite** (WorldDriver's
whole suite on both loaders, with a test for each); not yet green against that mod.

### A system property or `junit-platform.properties` can turn parallel execution off

The in-game run handed JUnit its defaults (parallel on, among others) as the launcher's parent configuration, which
JUnit reads before system properties and `junit-platform.properties`, so neither could change them. A default is now
left out when either sets that key.

### `@ParameterizedTest` runs in the game, and a `@TestFactory`'s dynamic tests can make soft checks

Both loader jars carry `junit-jupiter-params`, and a suite compiles against it by default. A dynamic test runs on
whichever thread JUnit gives it, where `game.check` used to refuse it as not the test's own thread; each dynamic test
now has its own checks, reported as it ends, under its factory's locks and overrides.

### A scene can write files for the game client: `clientFiles`

The same as `files`, into the joining client's directory on `dedicatedServerWithClient` and the game's own on
`integratedServer`; a scene declaring them on a topology with no client fails.

### Tests can change worlds

- `@DependsOn(afterRestart = true, world = "name")`, `worldFrom` for a save to start a new one from: the round after
  the restart runs on that save, new or as an earlier round left it; `DependsOn.FIRST_WORLD` is the scene's own. A
  round whose tests disagree on its world fails the run before any test starts.
- `game.quitNow()`: the game ends as soon as the calling test returns, with the world as it is; the round's tests not
  yet started are skipped.
- `game.leaveWorld()` and `game.openWorld(name)`, on an integrated server: the client quits to the title screen and
  opens another save while the test goes on, so a test sees what one client keeps from one world to the next. The world
  the test started on is opened again when it ends.

---

## 2026-10-31

### The build uses Fabric Loom and ModDevGradle instead of Architectury's Gradle plugin · green in the self-test suite (WorldDriver's whole suite on NeoForge, a part of it on Fabric)

`:stagewright-fabric` builds with Fabric Loom 1.13 and the other modules with ModDevGradle 2.0, the versions WorldDriver
uses. What gets installed is the same mod on both loaders, with the same metadata and the same classes, and every
coordinate and classifier is still published. The visible differences in the jars:

- Neither loader jar carries a mixin refmap file any more: on Fabric the newer Loom writes the remapped names into the
  mixin classes, and NeoForge runs in Mojang names and never needed one. The Fabric jar's mixin config no longer names
  a refmap.
- The classes Architectury's plugin added to every jar it transformed (`architectury_inject_…/PlatformMethods` and
  `architectury.common.marker`) are gone; nothing called them.
- The NeoForge jar nests the JUnit Platform under `META-INF/jarjar/` instead of `META-INF/jars/`, listed in
  `META-INF/jarjar/metadata.json` as before.
- NeoForge's `dev` jar, this module's own classes, now carries those nested jars too, and its `dev-shadow` artifact is
  the same file as the plain jar, since nothing is remapped there.
- The POM of `mc_stagewright-common` no longer imports the JUnit BOM, which constrained nothing as it lists no
  dependencies.

A consumer no longer needs `maven.architectury.dev` among its repositories: neither StageWright nor WorldDriver needs
the Architectury API. The Gradle plugin still supports a consumer built with Architectury Loom; it no longer moves an
Architectury API that WorldDriver's POM brings to the project's version, since no WorldDriver build on the Nexus brings
one. See `docs/reference/publishing.md`, "How the loader jars are made".

## 2026-10-30

### `--client-dir` no longer deletes a real directory in the client's place · green in the CLI's own tests

The runner links every entry of `--client-dir` into its client directory, `<server-dir>/stagewright/client`, and
deleted whatever stood where a link was to go. On a server pack whose script had copied `config/` and `kubejs/` there
before, the run silently deleted both copies and linked the pack's in their place. The runner now replaces only the
links it made itself: a real file or directory in the way stops the run before anything changes, with an error naming
each one and saying to move or delete it. Otherwise `--client-dir` has now been through a client run on that pack (223
mods, all 37 tests of the scenes with a client passing): the log said `the client reads 2 entries of …/run/client through links` and `loads the 223
mods in …/run/client/mods`, and the client wrote about 1200 files into the linked `config/`, which is what linking is
for.

### A kept bot survives a restart · compiled, the file carry-over covered by JVM tests

`@Bot.Keep` / `t.bot({keep: true})` handed a bot to a later test in the same game only: a test after a restart
(`@DependsOn(afterRestart = true)`) that asked for it as `@Bot.Kept` failed, since the shelf of kept bots lived in the
game's memory and the next game's join put a bot at the world spawn with nothing. WorldDriver now gives a named bot a
stable identity and saves its player data when it leaves, as a disconnect does. So when a later round follows, the
kept bots no test took leave the world and their names and keepers go to `stagewright/handovers.json`; a test of the
next round taking one of those names joins it with no position, and it comes back from its save where it stood, in
that dimension, with its inventory, health and game mode. A bot that is not kept still joins at the world spawn,
emptied and healed. The engine deletes the file before a scene's first game.

### A script's call waits for a busy server instead of giving up after 8 seconds · green in the self-test suite

WorldDriver withdraws a task the server thread has not started within 8 seconds and answers `not_executed`. Under a
heavy pack, with several tests leasing plots at once, a merely busy server made `t.call` (and `t.client().call` and a
YAML test's calls) fail that way, and a Java test's generated callers too. `game.registry()` is now a view of
WorldDriver's registry (`ApiRegistry.withThreadWait`) whose every call may wait up to WorldDriver's longest call wait,
ten minutes, for the game thread to take it; `game.api(...)`, the generated callers built on it, `t.call`, YAML calls
and the script tests' own engine (built over the same view, so `Driver.*` too) all go through it. A client on the wire
and `t.client().call` keep the client's own limit. A stopped server is still caught by the engine's watchdog;
`game.onServer` never had a limit. Green in worlddriver's full suite on both loaders; a really busy server has not
been reproduced.

### A mob inside a leased plot no longer despawns · green in the self-test suite on both loaders

Plots are at z = −200000, so no player is ever within 128 blocks of one, and the game discards a mob that is not
persistent on its first tick there: a zombie a test summoned into its plot was gone before the test could look at it.
A mob that enters a server level inside a plot leased at that moment is now made persistent, on both loaders. Mobs a
test spawns with `game.npc` / `t.npc` were persistent already. A zombie summoned into a plot is still there 40 ticks
later, in WorldDriver's script suite on both loaders.

### `game.check` works inside `game.onServer`, and `game.onServerHolds` answers a plain boolean · green in the self-test suite on both loaders

A soft check belongs to the test that makes it, which was found from the test's thread only, so `game.check` inside
`game.onServer` work (or an `await` condition) failed with "only from a test's own thread". The work now runs as part
of the test that started it: a check there counts for that test, and a capability's facet is that test's. What the test
must undo or give back — an override, `game.afterTest`, `game.npc` — is still refused there with the same message.
`game.onServerHolds(condition)` is new: `assertTrue(game.onServer(s -> …))` does not compile, because JUnit's
`BooleanSupplier` overload leaves the result type open, and it needed `game.<Boolean>onServer(…)`. Both are covered by
a Java case in WorldDriver's suite, green on both loaders.

### A script can make several calls in one tick with `t.onServer` · green in the self-test suite on both loaders

A script runs on a test thread, so each `t.call` hopped to the server thread on its own and two of them could land in
different ticks; a pack test that needed a setup and its check in the same tick had no way to say so. `t.onServer(fn)`
runs `fn` on the server thread as one task, as `game.onServer` does in Java, and answers its result; `t.call`,
`t.step` and `t.check` inside it run in place. `t.wait`, `t.waitUntil`, `t.settle`, `t.plot`, `t.bot` and `t.perf`,
which would wait for the server from its own thread, are refused there with a message naming the function. A script
case in WorldDriver's suite reads the same tick count before and after two commands inside it, on both loaders.

### A test can freeze the world and step it tick by tick · the script form green in the self-test suite on both loaders

`game.freezeTicks()` / `t.freezeTicks()` freezes the server's ticks for the rest of the test and thaws them when it
ends, passed or failed, under `Locks.TICK_RATE` as `overrideTickRate` is. While frozen, `game.ticks(n)` / `t.wait(n)`
step the world exactly `n` ticks, and an await steps it until its condition holds. A pack test used to send
`tick freeze` itself, which leaked into every later test when a failed expectation ended it first, and
`overrideTickRate` cannot go below one tick a second. `t.freezeTicks()` then `t.wait(3)` moves the game time by exactly 3
in WorldDriver's script suite on both loaders; `game.freezeTicks()` has only its unit test.

### Scripts can ask what the game has · green in the self-test suite on both loaders

The old scene API answered how many mods, recipes, loot tables, advancements and structures a pack had, whether a
class was there and which capabilities were offered; the test path did not, so a pack test ported to a script lost
those checks. New: `mc.test.mods` (`list` with versions, `has` for one id); a `list` op, with an optional namespace,
on `mc.test.loot`, `mc.test.advancements` and `mc.test.structures`; a `count` op on `mc.test.recipes`, and the
`audit` reply's totals (`total`, `succeeded`, `failuresBySerializer`; the `AuditReport` record gains those three
components). Scripts get `t.capabilities()` (`has`, `registered`, `available`, without aborting) and
`t.hasClass(name)`. Each is called once in WorldDriver's script suite, green on both loaders.

### Excluding a mod the game does not have no longer fails the scene · green in the engine's unit tests

`mods.exclude` refused a name that matched no mod of a game, so a scene with a server and a client could not exclude
a mod (LuckPerms) that only the server had. Such a name is now passed over: the scene's `mods` report entry says which
names matched nothing (per game, `server:` and `client:`, when there are two), and the engine prints a line saying so.

### The command-line runner's results say which scene they came from · green against a third party

The runner wrote all results into one `TEST-stagewright.xml` suite named `StageWright`, where a test that runs in two
scenes appeared twice, and a run that passed printed nothing about what it ran. It now writes one `TEST-<scene>.xml`
per scene, its `testsuite` named for the scene; each testcase's `classname` is what the engine reports, `<scene>/<file>`
or `<scene>/<class>`, as in Gradle's XML. Only tests that lie in no scene, such as one reported as having run in none,
stay in `TEST-stagewright.xml`, which is not written when there are none. The console has a line as each scene ends
(`scene mms passed: 31 tests, 29 passed, 2 skipped, in 312.4 s`), and one for a scene that was skipped, with its reason.
Run against the magic-server-modpack pack with the engine from before it named classes by scene, it wrote
`TEST-mms.xml` (31 tests, 1 skipped) and `TEST-mms-client.xml` (31 skipped); the engine's `<scene>/<file>` class names
have not yet been through a CLI run.

### Gradle's results say which scene each test ran in · green in the self-test suite on both loaders

A test class that runs in three scenes came out of `stagewrightTest<Name>` as `TEST-<class>-1.xml` to `-3.xml`, with
nothing in them naming the scene, and a passing run printed nothing at all. Gradle files its XML by the class the test
engine reports, and the engine reported the plain class. It now reports a class or script file as
`<scene>/<class>` (`testsuite` and `classname` `survival/com.example.FurnaceTest`, filed as
`TEST-survival#2fcom.example.FurnaceTest.xml`, Gradle's spelling of the slash), and each scene under its own name;
`--tests` still matches the real class and method. The plugin prints `[stagewright] <scene>: N passed, M skipped` (and
how many failed, when any did) as each scene finishes. An IDE running the suite through Gradle can no longer jump from a
result to its class. The command-line runner's JUnit XML takes its `classname` from the same place, so a test there now
reads `survival/com.example.FurnaceTest` as well. Seen in WorldDriver's full suites on both loaders: one file per scene
and class, and a summary line per scene.

### `-Pstagewright.jvmArgs` adds JVM arguments to every game the plugin starts · green in the plugin's tests

Arguments that belong to one machine, such as a heap size, a temporary directory or a patched GLFW, had no place in the
plugin: every one of four third-party builds added the same few lines reading a property of its own into the suite's
`jvmArgs`, and those reached only the runs the plugin generates. The Gradle property `stagewright.jvmArgs`, split on
whitespace, now goes last onto both games of every launch spec, generated or mapped, so a `-D` in it wins over the
same one in the run. No game has been started with it yet.

### The command-line runner takes the tests and the client's files from where the pack keeps them · `--tests` green against a third party, `--client-dir` green in the unit tests

`--tests <dir>` names the directory holding `tests/`, `scenes/` and `worlds/`, so a pack's tests no longer have to sit
inside its server directory, linked in file by file or copied there before each run. `--client-dir <dir>` names a client
game directory: everything in it except `mods/`, `saves/`, `logs/` and `crash-reports/` is linked into the client the
runner starts, so the client reads the pack's `config/`, `kubejs/`, `options.txt` and the rest instead of only its mods,
and `--client-mods` defaults to `<dir>/mods`. Before, a pack had to copy those into `<server-dir>/stagewright/client`
itself. The run's own files stay under `<server-dir>/stagewright/` either way. `--tests` ran the magic-server-modpack
pack's tests from its repository against its server; `--client-dir` acts only with `--client`, and no client run has
used it yet.

## 2026-10-29

### What a test records reaches the reports, an empty value included · green in the self-test suite on both loaders; the CLI's XML green against a third party

`t.record(name, value)` and a Java test's `TestReporter` entries were relayed as JUnit report entries, which Gradle's
test report does not read at all and JUnit's XML keeps only as text in a test's output; a blank value threw "value must
not be null or blank" inside the script, where it could not be caught, and failed the test. A record now travels as a
`record` test event of its own: the game writes it to its log (`record <file>#<test>: <name> = <value>`), the engine
publishes it as the test's report entry (a blank value as `stagewright.blank` naming it) and prints it as a line of
output, which is where Gradle's test report shows it, and the command-line runner adds each test's records to its
`<testcase>` in the JUnit XML as `<property name value>`. A blank value is kept as the empty string. A script's records
no longer appear in the in-game JUnit XML under `stagewright/junit/`; the game's log has them. WorldDriver's suite
records a blank value on both loaders. In the command-line runner's XML it was confirmed on 2026-10-30 against the
magic-server-modpack pack's dedicated-server scene: 27 of its 30 passing tests carried their records as `<property>`.

### A script test can register cleanup with `t.afterTest` · green in the self-test suite on both loaders

`t.afterTest(fn)` runs `fn` when the test ends, passed or not, as `game.afterTest` does for a Java test: on the test
thread, before the test's plots and bots are given back, several of them last first. One that throws fails the test
(beside the body's own failure, if it had one) and the others still run. A script had no way to undo what it changed
through commands, such as a `tick freeze`, once a failed `t.expect` had ended it, so the change leaked into every later
test. WorldDriver's script suite checks the order the hooks run in, on both loaders.

### A script test can catch what `t.call` and the handles refuse · green in the self-test suite on both loaders

A refused `t.call`, or a refusal from `t.plot`, `t.bot`, `t.player`, `t.npc`, `t.client` or a method of what they
return, used to go straight through the script's `try`/`catch`: WorldDriver hands a Java exception to the script engine
as it is, and the engine runs only a script's `finally` for one. So a test could not check that a command is refused,
nor clean up after one. Those functions now reach the script through a small script function that throws an `Error`
with the refusal's `message`, its Java class as `type` and WorldDriver's error code as `code`. One left uncaught fails
the test as before, with the Java exception as its cause. A failed `t.expect`, a wait out of ticks and an abort still
cannot be caught. WorldDriver's script suite catches a refused call on both loaders.

### A scene the command-line runner cannot launch is skipped, not failed · green against a third party

Confirmed on 2026-10-30 with the magic-server-modpack pack run without `--client`: its `mms-client` scene was reported
skipped, all 31 of its tests with the reason, and the run exited 0, where before it failed 31 tests.

Run without `--client`, `stagewright test` failed every test of every `integratedServer` scene with "topology
'integratedServer' has no launch spec", and a test only such a scene could run failed the whole run as one that ran
in no scene. The runner now writes the two client topologies' specs as `unavailable` with the reason, and tells the
engine that a topology with no spec at all is to be skipped too (`-Dstagewright.launches.missing=skip`); such a scene
is reported skipped with the reason, its tests with it, and a test it alone could have run no longer counts against
coverage. Under the Gradle plugin a missing spec still fails its scene, as a build that names a topology it does not
configure is a mistake. A game that starts and then fails is a failure as before.

### The command-line runner names a stale StageWright or WorldDriver jar in `mods/` · green in the CLI's own tests

A StageWright jar in the pack's `mods/` loads in place of the one the runner carries, and an old one (from before
StageWright required WorldDriver) then failed the runner's checks with a message about a missing dependency, not about
a file left behind. The runner now warns as it starts, naming each StageWright jar in `mods/` whose bytes are not its
own with the version it declares, and each WorldDriver jar there when `--mod` names another under a different name;
the error for two WorldDrivers now lists both files. A pack that ships the runner's own StageWright gets no warning.

### The command-line runner follows symbolic links in the tests and scenes · green in the CLI's own tests

`stagewright/tests`, `scenes` and `worlds` under a pack's server directory, and anything inside them, may now be
symbolic links: the runner copies the files they point to into the mod it builds. A linked directory used to copy as
an empty one, so a pack whose tests were linked in from a repository of their own ran no test and said nothing. The
runner now also logs how many files it took from each directory.

### The command-line runner takes `--leaks` · green in the CLI's own tests

`stagewright test <server-dir> --leaks report` writes `leaks: report` into the launch specs it generates, as `leaks =
'report'` does on a plugin topology: a game that had to be forced down after its run no longer fails its scene, and the
`forcedDown` report entry and the line in the game's log are written as before. The default stays `fail`. A pack with
a mod whose idle pool thread outlives the grace period (moonlight's cached pool, night-config on older NeoForge) failed
every scene, with no way to say otherwise short of editing the mod's configuration in a scene file.

### The launch specs come out the same under the configuration cache · green against worlddriver

`stagewrightLaunchSpecsFabric` and `…Neoforge` on worlddriver's Fabric Loom 1.13 and ModDevGradle 2.0.141 build,
written plain, then with `--configuration-cache` stored, then reused, are byte-identical. The adapters that find the
loaders' late-bound run members had until now only been exercised against stand-ins.

### The tests join the project's own `main` mod under ModDevGradle · green against a third party

The plugin picked the mod the tests join as the first mod, by name, holding a source set *named* `main`. A mod may
hold another project's source set, and every project's main is named that, so on a build whose library module sorted
first (Twilight Forest's `tf-asm`) the tests joined that module and every test failed with `module main does not read
module mc_testkit`. The mod is now the one holding the project's own `main`, by identity.

### The test engine brings the JUnit Platform launcher · compiled

Gradle 9 no longer puts `junit-platform-launcher` on a `Test` task's runtime by itself, so `stagewrightTest<Name>`
there failed with "Failed to load JUnit Platform". The `stagewrightTestEngine` configuration now carries the launcher
at the engine's JUnit version. The plugin itself is not yet usable on Gradle 9 (see `TODO.md`).

### A run's `dependsOn` given as a provider is qualified to the run's project · compiled

Newer Fabric Loom (1.19) makes its run tasks depend on a provider of the `configureLaunch` task name rather than the
name itself; the launch-specs task re-declared it as a bare name of its own, root, project and failed with "Task with
name 'configureLaunch' not found in root project". A provider is now mapped the same way a plain name was.

### A topology can report leaked threads instead of failing on them · green in the engine's and the plugin's own tests

`leaks = 'report'` on a topology in `topologies { }`, or on a suite for its generated topologies, keeps a game the
agent had to force down after its run from failing its scene; the `forcedDown` report entry and the line in the game's
log are written as before. The default, `'fail'`, is unchanged. An Architectury development run never ends by itself,
because the transformer's own thread pools never shut down, so every scene there failed on threads that were neither
the game's nor a mod's.

### The joined client of `dedicatedServerWithClient` is watched too · green in the engine's own tests

The client joined to a dedicated server used to run without the supervision agent, so a client that crashed, hung or
quit went unnoticed and the server waited for its player until the scene timed out. The client now starts with the
agent, reporting to a supervisor of its own, and any of those while the server's run is going fails the scene at once:
the server is ended, and the scene and its unfinished tests fail with `the joined client ended (<how>) …` and the
client's log, also published as a `companion` report entry and appended to that log. A client saying it is done before
the run is over counts as leaving. When the server ends within two seconds of its client, the server's ending is the
one reported. The server's own supervision is unchanged.

### `--tests` selects script tests too · green in the engine's and the plugin's own tests

A Gradle `--tests` filter used to leave every script test in, so a run meant for one Java class still started every
scene with script tests and ran them. A script test is now reported, and matched, as the method `<name>` of a class
named for its file's path under the test root: `--tests '*JupiterBodyTest'` runs no script test, `--tests '*42_combat*'`
or `--tests 'stagewright/tests/validation/42_combat.js'` runs that file's, and a scene left with nothing to run starts
no game. In Gradle's test report a script test's class is now its file's path, where Gradle had none to give it; an IDE can
no longer open the file from the test. Without a filter, nothing changes.

### A test can hand its bot to the test that depends on it · compiled

`@Bot.Keep` on a named `Bot` parameter leaves the bot in the world when the test ends, parked with what it has and
where it stands, and `@Bot.Kept` under the same name on a test that `@DependsOn` it takes the same player over. A
failed test removes its bot after all, a kept bot standing in the test's plot fails the test, and a kept bot no test
takes is removed when the run's tests are over. Scripts say `t.bot({name, keep: true})` and `t.bot({name, kept: true})`.
A survival run that plays one body through many steps can now be a chain of tests; before, every test got a fresh
bot and nothing could carry one across.

### The agent's hold event and the capability-directory property are gone · compiled

`Control.resultsComplete()`, the `results` event it sent and the supervisor's `RESULTS` ending were for a game held
open after its run, which nothing has started since the results file went; the supervisor now ignores a `results`
line as it does any event it does not know. `-Dstagewright.scenesDir` is no longer read: a pack's capability
descriptors come from `config/stagewright/capabilities/` only. Nothing in StageWright set either.

### `mc_stagewright-api`'s POM names WorldDriver's api · compiled

The api's public types name WorldDriver's (`Game.registry()` answers its `ApiRegistry`), yet its POM declared nothing,
so a build compiling tests against the api without the Gradle plugin had to know to add `worlddriver-api:dev` too. The
POM now declares it in compile scope, at the build StageWright was built against; every other dependency is still
stripped, as for the loader jars. A build that compiles against its own WorldDriver, or one in other mappings, now has
to take the api jar non-transitively or exclude `worlddriver-api`; WorldDriver's own build is one of them. The plugin's
`stagewrightTestCompile` defaults already do.

### A game that has to be forced down fails its scene, and a stall says where it is stuck · green in the engine's own tests

A game whose JVM was still up thirty seconds after its run, and which the agent therefore halted, used to pass: the
threads the agent named were collected and never shown. Its scene now fails, even when every test passed, and the
failure, a `forcedDown` report entry and a line appended to the game's log name each thread that held the JVM up, with
its top frames, its jars and the code that started it. A game that outlives the agent's halt as well is killed and
fails the same way; before, it was left running. A stalled game's failure now carries the frames of its `main`,
`Render thread` and `Server thread` from the agent's last sample, so it reads without opening the game's log.

---

## 2026-10-28

### Leasing a plot no longer stalls the server · compiled

A plot's chunks used to be forced and read in one server task, which generated every fresh chunk on the server
thread. With a whole suite leasing plots at once the server stopped ticking for 25 to 75 seconds, and any call a test
made in that window gave up after eight seconds. The chunks now load over the following ticks, and the plot is kept
and emptied once they have.

### A test can tick a bot by hand · green in the example projects, Fabric and NeoForge

`Bot` gains `park`, `unpark`, `tick`, `tickUntilIdle`, `step`, `think` and `press`, and `@Bot.Parked` joins a bot
already off the tick list, so a test reads or changes the world between any two of the bot's ticks. This was only
reachable through the hidden `mc.test.bots` method. Scripts get the same verbs, and `t.bot({parked: true})`.

### Soft checks · green in the example projects, Fabric and NeoForge

`game.check(holds, what)`, `game.check(() -> assertion)`, `t.check(...)` and a YAML step's `check:` keep a failure and
let the test go on; every one that failed is reported together when the test ends, and fails it. A test probing many
things used to stop at the first. A `@KnownIssue` test counts its failed checks as its failure.

### Plots of any size, centred, in any dimension, and built from structures · green in the example projects, Fabric and NeoForge

`@Plot.Size(x = 120, y = 8, z = 5)` sizes each axis on its own, up to 256 across and the dimension's full height;
`@Plot.Centered` puts relative `(0, 0, 0)` in the middle; `@Plot.In("minecraft:the_nether")` leases the plot in another
dimension. `plot.structure` places a structure template by id or from a structure file. Plots used to be cubes of at
most 64 in the overworld with their origin at a corner. `Plot.size()` now answers a `Vec3i`.

### Bodies can change dimension · green in the example projects, Fabric and NeoForge

`Body.moveTo(dimension, feet)` and `Body.dimension()`, and `game.translate(pos, from, to)` maps a position between
dimensions as a portal does, so a test can say where a portal or a teleporting item should have put the body.

### A mob can be a body · green in the example projects, Fabric and NeoForge

`game.npc(type, feet)` spawns a mob and hands it to WorldDriver as `mob:<name>` for the rest of the test, with the same
tick verbs as a bot. The world still moves a parked mob; only a bot stands still while parked.

### A test can run after the game restarts on the same world · green in the example projects, Fabric and NeoForge

`afterRestart` on a dependency puts a test in a later round: the scene's game runs what it can, exits, and starts
again on the world it left, with `Game.store()` carrying values across. Restart-survival used to need a hand-written
second scene and a world copied between them. The YAML options also accept `locks` and `isolated` now, which they
refused though scripts in JavaScript took them.

### A scene can run without some of the game's mods · green on production Fabric and NeoForge packs

`mods.exclude` names mods by id or jar name, in `mods/` or on the class path, and the scene's games start without them;
the pack's `mods/` and the build's files stay as they are. A topology no longer has to be made for a mod set.

### A scene can start from a save and write files into the game directory · green on a production Fabric pack, dedicated and integrated

`world.from` names a save under `stagewright/`, zip or directory, which each run of the scene starts from; `files`
writes text into the game's directory and puts it back afterwards. Both used to be refused. A client opening a save no
longer stops at the backup question it asks of a save made with worldgen mods, which left it waiting for a click.

### A Java test can depend on a script test, and the two kinds run side by side · green in the self-test suite

Script tests used to start once every Java test had ended, so only a script could depend on a Java test.
The two now run at once, and `@DependsOn(scripts = "stagewright/tests/x.js#name")` waits for a script
test as a script's `dependsOn` waits for a Java one. Every test also takes its locks in a set both kinds
share, so a Java test holding `Locks.WEATHER` and a script holding `weather` no longer overlap. A kind run
one at a time runs each of its tests alone, scripts included. The supervision protocol sends `planned`
once per kind, and `ended` once after both.

### `stagewright test --client <spec>` runs the scenes with a client too · green on a production Fabric and a production NeoForge pack, all three topologies

A pack's `integratedServer` and `dedicatedServerWithClient` scenes used to be refused for want of a launch spec. With
`--client`, the CLI installs that client and writes both specs; the client runs in `stagewright/client` with the
server's mods, or those `--client-mods` names.

## 2026-10-27

### `stagewright test <server-dir>` runs a pack's script tests without a build · green on a production Fabric and a production NeoForge server

A pack author puts YAML and JavaScript tests in `<server-dir>/stagewright/tests` and scenes in
`stagewright/scenes`; the CLI loads them into the pack's dedicated server as a mod of their own, runs
them as the Gradle plugin would, and writes JUnit XML to `stagewright/reports`. The scenes play in
`stagewright/world`; the pack's own world is not touched. Detection now also starts a Fabric pack
through its launcher when Fabric's vanilla `server.jar` is newer, which used to start a server with no
mods.

### Script tests run concurrently, and an override in one needs its lock · green in the self-test suite

Script tests used to run one at a time, so their overrides needed no lock. They now run side by side as
Java tests do, and a test waits for the script tests it depends on wherever their files are. A test that
overrides shared state names its lock, `locks: ['weather']`, or runs alone with `isolated: true`; an
override without one is refused, as in Java. `stagewright.script.parallel.enabled=false` restores the
old order.

### `perf` reports CPU and client frame rate, and Java tests have it · green in the self-test suite and on fresh Fabric Loom and ModDevGradle projects

Each window now carries `cpu`, in cores, and on `integratedServer` the client's `fps`, with `cpuGrowth`
and `fpsDrop` against the baseline. A Java test measures the same with `game.perf(Perf.phases()…)`.

### Under ModDevGradle the tests stay out of `runClient` · green on a fresh ModDevGradle project, all three topologies

The tests used to join the project's mod, so every run loaded them. The plugin now adds a copy of that
mod, `stagewright_tests`, holding the tests as well, which only the suite's runs load in its place.
A separate mod for the tests alone would not start: tests share packages with the mod they test, and
NeoForge refuses a package split across two modules.

### A test suite gets an integrated-server topology · green on fresh Fabric Loom and ModDevGradle projects

A scene may now name `integratedServer`: a client creates the singleplayer world and opens it, and the
tests run on the server inside it once the player is in. The client now creates that world from the
scene's `world:` declaration, preset, seed, structures, game mode, difficulty and datapacks, which it
used to ignore for its fixed survival default. Datapacks on this topology have not been run yet.

### A republished snapshot reaches loom runs · green on a fresh Fabric Loom project and WorldDriver's build

Loom served the remap of the StageWright build before, under the unchanged snapshot version, with no
error. The Gradle plugin now drops remaps older than their published jar, as WorldDriver's own build did.

### A test suite runs under ModDevGradle with one line too · green on a fresh one-mod ModDevGradle project, Java and YAML tests on both topologies

`stagewright { tests { neoforge { } } }` on a ModDevGradle project now declares the suite's runs in
`neoForge.runs` and brings StageWright and WorldDriver as plain jars, as it already did under loom. The
`testmod` source set joins the project's mod, since NeoForge loads classes only from mods, so unlike under
loom the tests are in `runClient` as well.

### Builds are `0.1.0-alpha.<n>`, a local one `0.1.0-snapshot` · green in unit tests, and on both loaders against a local WorldDriver pair

Every artifact used to be `0.1.0-build.<n>+1.21.1`, and a local build `0.1.0-build.local+1.21.1`. Gradle,
Fabric and NeoForge order those three different ways: NeoForge put every `build.<n>` above the release,
so the WorldDriver range refused WorldDriver `0.1.0` itself, and Gradle put `build.local` below every
numbered build. `alpha.<n>` and lowercase `snapshot` are ordered alike by all three, and the WorldDriver
range is now `[<pin>, <next>-alpha.0)`. The Gradle plugin hands that range to Gradle as a strict
constraint. Nothing published as `build.<n>` matches the new range; pin an `alpha` build.

## 2026-10-24

### A start stuck in GLFW's window call is named · green in unit tests on recorded frames only

A stalled game whose `main` or `Render thread` is inside `glfwCreateWindow` or `glfwShowWindow` is now
reported as that, in the command-line runner and in a Gradle gate, instead of as "spinning at 100%
of a core". The frames come from two earlier hand recordings; the hang itself did not occur when
tried, so nothing here has yet met a real one. The AWT failed-window dialog is still found from the
client's log.

### A crashed game that stays up is ended by its agent, in a Gradle gate too · green in fake-game end to end, not yet in the self-test suite

A Minecraft that crashes often keeps its JVM alive on a mod's thread pool, and only the
command-line runner noticed the report. The agent now watches the game's `crash-reports/` folder and
tells whoever supervises it, so a gate run by Gradle stops waiting on a game that has crashed, ends it,
and names the report instead of waiting out the task's timeout.

### The Gradle plugin's companion client has an agent of its own · green in a fake-game end to end, not yet in the self-test suite

A server-with-client gate started its client with no agent, so a client that stopped moving or
outlived its suite cost the build until the task's timeout, and nothing named what held it. The
companion now gets the same `-javaagent` as the game being judged, from its own supervisor, and a
client that joins a server tells the agent its tick count, which phase it is in, and when it has
finished. A client that holds the JVM up after that is ended after thirty seconds, and the verdict
task prints the threads under `[stagewright:<topology>-client]` beside the game's; `failOnLeak`
counts both. A hold's companion is still unsupervised, and a client that opens its own world still
leaves reporting to the harness in that JVM.

---

## 2026-10-23

### A game is supervised through an agent in its JVM · green in a fake-game end to end, not yet in the self-test suite

The command-line runner used to decide a run was over by reading its results file once a second,
that the game was stuck by whether its log had grown, and that it could not exit by waiting out
`--timeout`. It now starts the dedicated server, the client, and both halves of a server with a
client, with a `-javaagent` that talks to it over a local socket, and the game tells the agent when
it is armed, how many ticks it has delivered, and when its results are complete.

What changes for someone running a pack:

- A JVM that outlives a finished suite is ended by its agent after thirty seconds, and the runner
  prints a warning above the verdict naming each thread that held it and the jars its stack runs
  through. `--fail-on-leak` makes that RED. The verdict is unchanged without it.
- "Stalled" no longer means a log that stopped growing: it means a game whose phase, ticks delivered
  and loaded classes have all stood still for `--stall-timeout`. A quiet but busy game is no longer
  killed, and a JVM that has stopped altogether is found in a minute, not five.
- A game that never reaches its agent in two minutes is ENV, and the message says a `--launch`
  that drops JVM arguments would do it.
- A stalled game's verdict says where its `main`, `Render thread` and `Server thread` were, not only
  that its log went quiet. A client that never joins a server shows as a server that stopped moving,
  and the client joined to a server is watched for being gone or silent but not for standing still.

An `--attached` run still reads files as before, and a game started by hand has no agent and
behaves as it always did. The protocol is in
[the supervision protocol](docs/reference/supervision-protocol.md).

---

### The Gradle plugin's gates are supervised the same way · green in TestKit against a fake game

A gate's run task is a `JavaExec` and waited for its process, so a pack whose mods leave non-daemon
threads behind cost that topology its whole `timeoutMinutes` after the suite had finished. The plugin
now puts the agent on the run task's JVM and ends the process when the agent says the suite is over
(after thirty seconds' grace, by the agent itself) or the game has stopped.

- A thread that held the JVM up is named above the verdict as a warning; `failOnLeak = true` on a
  topology makes it RED. Both the runner and the plugin word it from one place.
- `stallMinutes` (default 5, `0` for off) ends a game whose phase, ticks and loaded classes have all
  stood still, and prints where its threads were. A game whose process ends this way fails the run task.
- A game that never reaches its agent is only warned about, not killed, unlike the runner: the
  argument passes through a run task the plugin does not own, and a launcher that drops it leaves the
  game well and unsupervised. The task's own timeout still applies.
- Holds are not supervised, and neither is the companion client yet.

---

### A leaked thread is traced to whoever started it, and a pool is one line · green against a real agent, and the first real run is what showed the need

The first run against a real NeoForge and a real Fabric server named every thread that held the JVM
up after the suite — and none of them, because a parked worker's stack is all JDK: twenty-four
`pool-2-thread-N` lines, each ending in `Unsafe.park`, no jar. The agent now records who started each
thread (JFR's `jdk.ThreadStart`, which carries the starter's stack) and the warning says
`pool-2-thread-* x24 started at <class.method>  [<jar>]`; threads that differ only in a trailing
number are one line with a count. A JVM without `jdk.jfr` reports as before.

- The stream's reader is not a daemon, which would have kept every game with the agent attached from
  ending by itself. The agent closes it once nothing else is holding the JVM; the unit test for a
  clean game caught this before any pack did.
- Run against the real Fabric pair: `HTTP-Dispatcher` is traced to `McpServer.<init>` in the driver's
  jar, and a pool of two dozen workers to architectury's tiny-remapper in the dev environment. A
  second pool had no origin, having started before the recording did, so the recording now opens in
  `premain` instead of on the agent's thread.

---

### `--attached` is supervised through the agent, and a held game reports its results · green against a real agent and a fake game

A held game never says the run is over, so `--attached` still read the results file once a second and
watched the logs to see whether it was stuck. A held game now reports `results` when its footer is
written: it ends the supervisor's wait, starts no countdown, and leaves the game up for whatever is
attached to it. `--attached` waits on that, with the same stall, crash and lost-heartbeat verdicts as a
plain server, and ends the game itself afterwards as it always did. The file-polling wait and the
log-growth stall check are gone from the runner.

- A `--timeout` too large to count in nanoseconds (`--timeout 999999999`) made a supervised run throw
  on its first poll; it is now treated as no limit.
- The agent's `resultsComplete` is optional on the mod's side: an older agent loses this one report.
- Not run through a real held NeoForge or Fabric server; the runner's wiring is compiled, and the
  event is tested through a real agent and a fake held game.

---

### A topology with a companion keeps the configuration cache · green in TestKit through a store and a reuse

A topology with `companionRunTask` used to declare its run task incompatible with the configuration
cache, because the run read the companion's `JavaExec` while it executed and a task cannot be stored.
The companion's launch is now taken when the task graph is built and held as values: the lazy ones
(the launcher, main class, the classpath and environment a loader binds in its own action, the game
directory) as the property objects, read when the game starts, and the rest as plain data. The
per-loader knowledge of where ModDevGradle and Loom keep those is in one place (`Toolchain`).

- A run task that is neither a plain `JavaExec` nor one of those two loaders' is refused for a
  companion, naming its class and the properties it adds, instead of launched without them.
- The JVM argument providers (the build id among them) are kept as providers and asked when the game
  starts, as before: asked while configuring, they would run git in a phase the cache forbids.
- Not run against a real ModDevGradle or Loom build; the TestKit consumer uses a run task with the
  same members. The gates that exercise it were not run.

---

### The command-line runner is a module of the root build · compiled

`cli/` used to be a Gradle build of its own, so it could not see the loader jars it bundles or the
attached module except as published artifacts in `mavenLocal`, and a runner built before the root
`publishToMavenLocal` quietly carried whatever framework had last been published there. It is now
`:stagewright-cli` in the root build, scoped out of the loom pipeline like `:stagewright-junit` and
`:stagewright-attached`, and takes the two loader jars and the attached module from the sibling
modules. Building it builds them, and a skew between the runner and the mods inside it cannot
exist. The engine reaches it through `includeBuild`, as it reaches the plugin.

There are three builds now, not four. Build the jar with `./gradlew :stagewright-cli:jar`; the
bootstrap sequence loses its separate runner step; the published coordinate
`net.magicterra:stagewright-cli` and the jar's contents are unchanged. `./gradlew build` now
includes the runner's tests.

---

## 2026-10-20

### Attached scenes get a real arena and the whole scene context · green against the self-test server

A scene file run with `--attached` used to be able to read the world and nothing else: `setBlock`,
`origin` and the other verbs that shape a world were refused, because out of process nothing gave
the scene a plot of its own, swept it or checked it for leftovers. They work now, and mean what
they mean in process. The game allocates an arena for each attached scene with the same code the
in-game scheduler uses, holds the scene's real `SceneContext` in it, and the runner calls into
that context by name, so a method added to `SceneContext` exists out of process the same day. When
a scene ends the game runs its cleanups, sweeps the arena, releases the chunks and audits the
world, and the leaks come back in the scene's record.

Scene options are honoured: terrain, dimension and clock are passed to the game, where they were
refused as a failure before. A dimension the runtime lacks is a recorded skip; an arena that never
arrives is a failure whose record says the body never ran.

`mc.test.attached.*` is a new set of seven hidden methods (format in
[the protocol reference](docs/reference/attached-protocol.md)), so a runner and a game built from
different StageWright versions refuse each other at `begin` rather than disagreeing later. An
`--attached` run needs a game with the same StageWright build as the runner.

`--parity` compares, for the scenes that ran in both homes, whether each passed, was skipped or did
not pass, and is RED on a difference. `expect(...).isEqualTo(...)` now compares numbers as numbers,
so `Long` 5 and `Integer` 5 are equal wherever a script meets one.

The global `driver(method, params)` that scene files call now exists out of process too, with the
same parameter and result conversions (one copy of the code now serves both homes), and sends a
`mc.test.*` method through the game's server thread. The `stagewright:superflat` dimension no
longer generates structures: a village in the arena's path made `oak_stairs` the block under a
scene that asked for flat grass, and which scene it hit depended on where its slot fell in the
world.

Run against the same ground, a scene file that ran in both homes ended the same way in 11 of 13
scenes of the self-test server's `pack.js`. The two that did not are the two boundaries below: a
tick-denominated `await`, and a function passed to `s.perf().measure`.

Still refused out of process: `await`, `advance`, `runBody` and `ticks`, and a script function
passed to the game. Reading a field off a held object (`pos.x`) is not supported; call the method.
`flow.js` in the All the Mods 10 attached scenes asserts that `mods()` is refused, which is no
longer true: assert `s.mods().loaded('worlddriver')`.

---

## 2026-10-19

### Scenes hold the settings and the bot ticks through `mc.test.*` · compiled

A scene no longer reaches into WorldDriver's settings classes or its tick list. `mc.test.settings`
pins every setting under a baseline (`test`, `compiled` or `current`) and restores them on `unpin`,
writes and reads keys on the calling thread without saving them, and checks each value as
`mc.bot.setting` does. `mc.test.bots` advances every server-side bot a number of ticks within the
call (optionally until none is busy), counts them, or clears the tick list; it answers
`capability_unavailable` off the server thread. Both answer within the call, so a scene keeps going
in the same tick. Their contracts are WorldDriver's `TestHarnessContracts`; StageWright serves them.

`mc.test.bots` also parks a bot (off the tick list, still addressable) and unparks it, ticks one
named bot alone, or only one half of its tick (`part: body`, the physics; `part: brain`, perceiving,
reflexes and task with no step, so a press can change the input before the body moves), and its `clear` now removes every bot but `self` from
the roster instead of only stopping their ticks. `mc.test.input.press` holds or lets go of a
bot's movement, jump, sneak, sprint, dig and use keys, aims it at a block, puts the right tool in
hand and strikes an entity once through the body's own unchecked attack (`hit`), so a scene that
poses a body and steps it no longer calls the body's methods. It takes self too: that press runs on
the client thread and answers once it has.

StageWright finds the driver through WorldDriver's `api/game/WorldDriver` now, and matches hurt
events by their catalogue entry.

## 2026-10-06

### StageWright speaks WorldDriver's typed API · green in the paired self-test suite

WorldDriver's methods are now typed contracts with strict decoding, and StageWright follows them.
`mc.test.run`, `mc.test.reset`, `mc.test.input.heldKeys` and `mc.test.input.useOnBlock` are one
hidden batch registered under the `stagewright` owner, so their parameters are decoded like every
other method's: an unknown field is refused as `invalid_params` with the field's path, and a
client-only method asked on a dedicated server answers `capability_unavailable` instead of an
error string. `mc.test.input.useOnBlock` takes `{pos:{x,y,z}}`.

A driver error reaches a scene as one readable line built from its code, message and per-field
issues, both over RPC and in-process. Scene files run in-process now get the call's result rather
than the `{"result":…}` envelope around it, and a refused call fails the scene with its code.
Client writes that answer `outcome: refused` throw, and screen trees are read as flat nodes.

The WorldDriver range's floor is the numbered build StageWright was compiled against, so a jar
older than its own API is refused by the loader instead of failing a scene later; an unnumbered
pin keeps the floor at `<base>-0`. The CLI's preflight orders numbered builds the way the loaders
do. Six Fabric/NeoForge runtime topologies and cross-topology coverage passed against paired build
901, with only the two standing optional failures.

`:stagewright-junit` tells a client-less endpoint by the `capability_unavailable` code its
`mc.client.*` probe is refused with, not by the refusal's wording, which the typed API changed: every
face-sensitive test class had errored at its condition instead of running or skipping. The attached
contract tests pass against a dedicated-server hold and an integrated-server hold.

## 2026-10-03

### WorldDriver is required and integration belongs to `common/driver` · compiled and green in the paired self-test suite

StageWright now requires a compatible WorldDriver on both Fabric and NeoForge. Missing or
incompatible drivers fail installation preflight or loader dependency checks instead of dropping
scene-driving capabilities. The CLI checks the effective mod inventory before resetting worlds or
downloading a client, including renamed and explicitly supplied mod jars.

Driver verbs, script bindings, client event probes and endpoint integration live under
`common/driver`. In-process and RPC bindings share JSON conversion, including exact long integers
and native JavaScript result objects. API, attached, engine and Gradle plugin modules do not acquire
a WorldDriver dependency, and loader jars do not bundle its classes, Rhino or Netty.

Client route registration and endpoint publication also work when joining a dedicated server;
they no longer require a local server-start event or an automatic director run. Leaving a world
clears listeners and publication state, and entering another world publishes its current name and
actual ports. Six Fabric/NeoForge runtime topologies, cross-topology scene coverage and 32 live
external contract tests passed against the candidate pair. Internal package aliases and the
optional-driver mode are removed.

PR CI builds a companion repository's same-named branch when available, pinned to its discovered
commit, and otherwise uses the configured published version. `scripts/build_driver_pair.sh`
reproduces the ordered local candidate build and packaging checks.

## 2026-09-29

### A run that may have loaded a change made during its build matches no other run · green in a Gradle TestKit build

The Gradle plugin took the build id once per build, when the first run started, and handed that id
to every later run too. A later run in a long gate that compiled a source edited meanwhile then
recorded the id of code it did not test, and coverage reconciled it with the runs before the edit.
Each run now takes the tree again as it starts. Where it is unchanged, the run takes the build's id.
Where it changed, or git cannot read it, the run is judged by what it loads rather than by the tree:
if nothing on its classpath, or in the class directories `MOD_CLASSES` hands a NeoForge game, was
written since the tree last read as the build's id, before any read found it otherwise, its code was
built from that tree and it takes the build's id, so an edit to a file no build reads, such as a
note or a doc another session saves mid-gate, or git timing out once, costs nothing. Otherwise it
records `changed during build <nonce>: <first> -> <now>`, `<now>` being `unknown` when git could
not read the tree, which no other run in this build or any other matches; the plugin warns, naming
the run and a file written since, and coverage is ENV under `MIXED BUILDS`, advising a re-run of the
whole gate on a tree nobody edits meanwhile. A run and its companion each take the id once, as they
start, however often their command line is asked for.

### An edit to a file git is told to overlook changes the build id · green in unit tests

`git diff` takes a tracked file marked `assume-unchanged` or `skip-worktree` at its index content,
so editing or deleting one left the build id of the unedited tree, and coverage could reconcile runs
of the two as one build. The diff is now taken against a copy of the index with those marks removed,
so a marked file is compared the way every other file is: its content, line endings, executable bit
and symlink target count, and a file committed with CRLF is no edit where `core.autocrlf` is on,
just as `git diff` has it. The repository's own index keeps its marks. A `skip-worktree` file
missing from a sparse checkout keeps its mark too, since leaving it out is what the sparse checkout
is for; missing from a work tree that is not sparse, it counts as deleted.

### One change gets one build id whatever the diff settings a machine has · green in unit tests

The build id's digest is taken over the bytes `git diff` prints, and a machine's diff settings
change those bytes for the same change: `diff.noprefix`, `diff.mnemonicPrefix`, `diff.srcPrefix` and
`diff.dstPrefix`, `diff.context`, `diff.interHunkContext`, `diff.algorithm`, `diff.indentHeuristic`,
`diff.renames`, `diff.orderFile`, `diff.suppressBlankEmpty`, `core.quotePath`, `core.abbrev` and
`core.bigFileThreshold`, above which a text file prints as binary. Two machines with the same
uncommitted change then recorded different builds, and coverage across their runs was ENV under
`MIXED BUILDS`. All of them are now pinned for the project's own files, and so is the algorithm a
diff driver bound by attributes sets for itself. A binary change is named by the hash of its new
content rather than by its patch, which `core.compression` and the zlib git was built with each made
different. A hunk's function-name context is not pinned: a pattern one machine's config gives a diff
driver, or another git version's built-in one, still gives the change a second id, read as ENV.

### A diff larger than the heap no longer runs the Gradle daemon out of memory · green in unit tests

The diff the build id is taken over was read into memory whole before it was hashed, so a work tree
with large changed binaries could run the Gradle daemon out of heap. It is now hashed a chunk at a
time from the temporary file git writes it to, which needs disk for the diff rather than heap.

### A companion whose loader left a JVM argument unset says so · green in unit tests

A `null` among a companion's JVM arguments stopped the gate with a bare `NullPointerException`,
thrown while the plugin looked for a classpath among them, before the check that names the
argument's position could run. The gate now stops with that message.

## 2026-09-28

### Half of a surrogate pair no longer reads as a lost connection · green in unit tests

A string holding half of a surrogate pair, such as a script's `substring` through an emoji, cannot
be sent raw as WebSocket text. The socket failed the send with the same `IOException` as a broken
connection, so `StageWrightRpc` threw `StageWrightTransportException` and the attached runner
stopped as if the connection had been lost. Surrogates are now sent as JSON unicode escapes, which
the driver decodes to the same string the in-process home passes.

### `--attached` reports an in-process suite it could not start instead of exiting without a verdict · green in unit tests

After its attached scenes the CLI asks the held server to run the in-process suite. When that call
failed, because the connection was lost, the driver refused it or it went unanswered, the exception
ended the CLI with exit 3 before either verdict line was printed. The CLI now says the call did not
go through, reports the in-process half as ENV without judging its missing results, points at a
crash report if the game left one or at the run log if not, and prints both verdict lines; the
attached half keeps its own verdict.

### Closing `StageWrightRpc` no longer hangs on a server that stopped reading · green in unit tests

`close()` waited for every send still in flight, and a request queued to a server that had stopped
reading never finished. The CLI closes its client before it stops the game, so it hung there for
good. `close()` now gives the close handshake two seconds and then shuts the client down.

### A send still in progress no longer reads as a lost connection at once · green in unit tests

The socket refuses a send while the one before it is unfinished. `StageWrightRpc` reported that
refusal as a `StageWrightTransportException`, which reads as a lost connection, and the attached
runner stops at one of those. It could happen when a reply arrived before its own request's send had
finished. Each send now waits for the one before it. A call whose request is still unsent when its
time limit runs out, its own or one queued behind it, throws `StageWrightTransportException`: the
server has stopped reading the socket, no later call would reach it either, and waiting out each
one's time limit as a timeout would let the attached runner go on through every scene left. A
request whose call has given up by the time its turn comes is not sent, so it cannot act on a later
scene; one already on its way when its call gave up can still arrive late.

### A call on a closed `StageWrightRpc` fails at once · green in unit tests

`close()` failed the calls already waiting but did not record that the client was closed, so a
call made afterwards was sent and waited out its whole time limit, then read as a wedged server.
It now throws `StageWrightTransportException` at once, as a call on a socket the peer closed does.

### A failed RPC handshake no longer leaves a thread behind · green in unit tests

`StageWrightRpc.connect` kept the `HttpClient` of a handshake that was refused, timed out or was
interrupted, and with it a selector thread that lived until the client was garbage-collected. The
CLI's `--attached` retries the handshake while the pack starts, so a slow boot piled up one per
attempt. A failed handshake now shuts its client down before throwing.

### An attached run stops at a lost driver connection · green in unit tests

Once the RPC socket closed, the attached runner still ran every remaining scene. Each failed on its
first driver call, and each was a FAIL whose body had run, so coverage counted all of them as
executed. The runner now stops at the scene during which the connection was lost, including when
that scene's body caught the failure. That scene fails even if its body went on to pass or skip, and
its reason names the loss. It records every scene after it as a FAIL marked `"bodyRan":false`, whose
reason names that scene, so coverage counts them as holes. The run is RED, even when the scenes
involved are optional, and the results file says so: its done footer carries `cutShort` with the
loss, which the verdict judges RED, so the file read on its own does not come out GREEN.

### A cleanup's failure reads the same in both homes, in its author's words · green in unit tests

Each home built a failed cleanup's reason its own way, and neither read as the author wrote it.
In-process it was the exception's `toString()`, so a `.js` cleanup's `fail` read `cleanup failed:
dev.latvian.mods.rhino.WrappedException: Wrapped net.magicterra.stagewright.contract.SceneFailure:
<reason> (<file>#<line>)`; out of process it was the same without the first class name, and a skip
read like any other failure. Both homes now give the cleanup's own message for `fail` or `expect`,
`skipped mid-teardown: <reason>` for a `skip`, a script's own error in the words a body's would
read in, and `unexpected <exception>: <message>` for anything else, from the exception thrown
rather than its innermost cause. A body's unexpected exception reads by the same rule in both
homes, where in-process it had printed `: null` for an exception with no message. Out of process
each failure is also logged, as it is in-process, so one behind a scene that had already failed is
not lost.

### A plain block set over a block entity is no longer reverted to air · green in unit tests

`setBlock` queues a revert to air for a block entity the body places, and kept it when the body then
set a plain block at the same position, so teardown removed the plain block. The revert is now
dropped, as it already was when a cleanup placed there; a block entity placed there again is
reverted once.

### An `Error` in an attached scene is a failed scene · green in unit tests

The attached runner caught only `RuntimeException`, from a scene body and from its cleanups, where
the in-process harness catches everything. An `Error` from either skipped the cleanups after it and
ended the run before the results file was written, so the CLI reported a crash instead of RED. It
now fails that scene, with `unexpected <Error>:` for a body and `cleanup failed:` for a cleanup, and
the run goes on.

### A cleanup registered by a cleanup no longer runs · green in unit tests

Both homes ran any cleanup registered while the cleanups drained. A restoring helper called from a
cleanup, one that sets a value and registers putting the old one back, then undid the restoration
that cleanup had just made. A helper that registers on every call looped forever: cleanups have no
instruction budget, so in-process the server stopped ticking, and an attached run never ended. A
cleanup registered during teardown is now not run, in either home. The log says how many were
dropped, and so does the scene's line in the results, as `cleanupsNotRun` in its `data`, since one
of them may have been undoing something. That holds when a cleanup drains the cleanups again, too:
its inner drain returning does not let the cleanups after it register more.

### Builds are numbered, tested by CI and published to a public Nexus · the four builds and WorldDriver's run in order against build 0 on this machine

Every artifact of all four builds is now `0.1.0-build.<n>+1.21.1`, where `<n>` is the CI run number,
or 0 for a build published by hand, in place of `0.1.0+1.21.1` for the mod jars and `0.1.0`
for the engine and the Gradle plugin. A build without `BUILD_NUMBER` is `0.1.0-build.local+1.21.1`.
Every pull request and every push to `master` is built and tested. A push to `master` is also
published to `https://nexus.gardel.top/repository/maven-releases`, the command-line runner with it
as `net.magicterra:stagewright-cli`, unless a newer push arrives while its build is queued. Before,
everything was published to `mavenLocal` only, so consuming StageWright meant building it and
WorldDriver from source in a fixed order. Only a numbered build can be published to the Nexus, and a
`BUILD_NUMBER` that is not a whole number without leading zeros stops the build. The command-line
runner's `--version` names its version where it used to say when it was built, so the jar CI tests
is byte for byte the one it publishes.

StageWright now depends on the one WorldDriver version on the Nexus set by `worlddriver_version`. WorldDriver's
version range is written `[0.1.0-0,0.2.0-0)`: every build is a pre-release of `0.1.0`, which Fabric
Loader, following SemVer, orders below `0.1.0` itself — so `[0.1.0,0.2.0)` would have refused every
build of WorldDriver published this way.

### The CLI installs and launches its own offline client; HeadlessMC is gone · green on NeoForge and Fabric clients and a server-with-client pair, run by hand; the launch command's argument order since then in unit tests only

`--headlessmc`, `--display-client`, `--loader`, `--mc-version`, `--online`, `--account` and
`--launcher-jvm` are removed, and so is every online-account path. `--client
neoforge:<mc>:<version> | fabric:<mc>:<loader> | vanilla:<mc>` names one exact client, which the CLI
installs into `--install-dir` — by default the official launcher's `.minecraft`, in its layout — and
launches offline as `--username` (default `StageWright`). HeadlessMC's offline launch stubbed every
graphics call, so a pack mod that read pixels while loading took the launch down, and its only
alternative was a real account a build machine cannot hold. Downloads are checked against their
SHA-1 and shared with HMCL through its `cache/SHA-1` directory; `--mirror bmclapi` tries BMCLAPI
first, and `HTTPS_PROXY` now reaches the downloads. The NeoForge installer runs in a staging
directory, so a failed install leaves the installation as it was.

A client needs `DISPLAY` or `WAYLAND_DISPLAY`; without one the run is ENV before anything starts.
The CLI never starts a display — that is the environment's.

### A run leaves the game directory's own files alone · green on NeoForge and Fabric clients, run by hand, with a mid-run options save restored, and on a fresh game directory; the scenes-directory checks since then in unit tests only

The CLI used to copy the framework and `--mod` jars into `mods/`, the scene files into
`config/stagewright/`, and write four settings into `options.txt`. Pointed at a player's own
`.minecraft`, that left test jars loading in their next game and overwrote their settings. Now:

- Mods are handed to the loader — `-Dfabric.addMods` on Fabric, `--fml.mavenRoots`/`--fml.mods` on
  NeoForge — and a `--mod` whose file name `mods/` already has is skipped rather than refused. Jars a
  previous CLI version installed are swept once.
- The game reads scenes and capability descriptors from the directory named by
  `-Dstagewright.scenesDir`, which the CLI sets to `--scenes`. Without the property the mod still
  reads `config/stagewright/scenes` and `config/stagewright/capabilities`. The results header names
  the directory it read as `scenesDir`, and a `--scenes` run whose header does not — a pack's own,
  older StageWright under `--no-install` — is ENV, not a GREEN run of none of them. A named
  directory that is not there when the suite is assembled is a registry error, for the same reason.
- `pauseOnLostFocus`, `onboardAccessibility`, `narrator` and `enableVsync` are set in memory as the
  options load, and a save during the run writes the file's own lines for them back. Applying them at
  the first tick, as before, was too late for the narrator: a `narrator` setting on a machine without
  a speech library opened a modal dialog that waited for a click forever. They are applied at every
  return of the options load, because a game directory with no `options.txt` returns early.
- Results, the heartbeat, the endpoint descriptor and launch logs moved to `<game dir>/stagewright/`,
  in the mod's defaults as well as the CLI's. `eula.txt` and `server.properties` are written only for
  a dedicated server.

### A dedicated server's existing world needs `--world reset` or `--world keep` · green on a NeoForge server, run by hand; refusal order since then in unit tests only

`--clean-world` deleted the world by default, which is wrong for a pack someone plays. A server whose
world exists is now ENV until `--world` says which is meant. A run refused for another reason — no
loader this CLI carries a StageWright build for, no way to start the server, a `--mod` that is not a
file or comes with `--no-install` — is refused before `--world reset` deletes anything, and a vanilla `--client` before anything
is downloaded. A client runs in a new world, `stagewright-<timestamp>`, deleted after a GREEN run
and kept, with its path printed, otherwise.

### A stalled run ends early, and a mod that failed to construct is named · stall checked on a held NeoForge server, run by hand; the verdict on a part-way stall and the minute checks since then in unit tests only

A run whose logs, results and heartbeat stop growing for `--stall-timeout` minutes (default 5) ends
instead of waiting out `--timeout`, and says whether the game was spinning or asleep. It is ENV if it
had written no results yet; a suite that stalls part-way is judged on what it wrote, which without a
done footer is RED, since the scene holding the server may be the code under test. When
`logs/debug.log` records a mod failing to construct, that line is quoted as the first cause, since
the crash that follows is rarely it. A second game already writing to the same game directory is
warned about. `--timeout` and `--stall-timeout` take whole minutes, at least 1.

### The Gradle plugin no longer starts Xvfb; `virtualDisplay` is replaced by `client` · green on worlddriver's three Fabric topologies, refusal checked on a ModDevGradle fork; a companion's environment in unit tests only

A topology with `virtualDisplay = true` had the plugin probe for a free display, start an Xvfb and
own its teardown. A display is the environment's to provide — a desktop, a CI image, `xvfb-run` —
and a build that starts X servers inherits their leaks and their platform quirks. `virtualDisplay`
is removed and a build that still sets it fails to configure. `client = true` marks a topology whose
run task is a client; on Linux it, and every companion client, is refused as ENV before it starts
when neither `DISPLAY` nor `WAYLAND_DISPLAY` is set, instead of failing in GLFW two seconds into a
boot with a log that reads like a crash. Both are checked against the environment the game gets: the
run task's own plus what its loader binds at launch. A companion starts with exactly that
environment, so a variable its task leaves out no longer comes through from the Gradle daemon.

### The Gradle plugin no longer copies the harness into `mods/`; `installMods` is removed · green on three topologies each of a ModDevGradle fork and worlddriver under loom

The framework is declared the way a loader plugin declares any runtime-only mod — `modLocalRuntime`
under loom, a `localRuntime` that `runtimeClasspath` extends under ModDevGradle (not `runtimeOnly`,
which is published with the mod) — and reaches the run and its companion from their
classpath. `installMods` existed because the harness on a ModDevGradle run's classpath was once
claimed as a plain library; the Twilight Forest fork, the case that needed it, now runs from its
classpath. Provisioning takes back what an earlier `installMods` copied, once, by its ledger.

### A StageWright jar a pack ships is no longer deleted · green in unit tests

Taking back an earlier install also deleted every `mc_stagewright-*` jar in `mods/`, ledgered or
not. Against a player's `.minecraft` that is deleting a file the player put there. Only what the
ledger names is taken back now, and when the pack's `mods/` already has StageWright the CLI loads
that one instead of handing over a second copy.

### The CLI says what it was built from, and passes `-X` options to the game · green in unit tests

The engine and the framework reach the CLI jar from mavenLocal, published by separate builds, and a
CLI built after forgetting one of them carried the old code with no sign of it. Every run now starts
by printing when the jar was built and when each engine and framework jar inside it was published,
with a SHA-1 prefix; `--version` prints the same and exits. `-X…` arguments now go to the game's JVM
as `-D…` ones always did, so `-Xmx` needs no wrapper script.

### The display checks run first · green in unit tests

The display checks run before the install now, and before `--world reset` deletes anything, so a
refused run has downloaded and deleted nothing.

### The CLI no longer deletes anything from `mods/`, and says which copy of a mod it loads · green in unit tests

Taking back what an older CLI copied into `mods/` went by the file name in its ledger, and the
ledger kept nothing else. A modpack that later put its own jar under the same name — the same
driver build, assembled by its own tooling — had that jar deleted by the next run. The CLI now only
names the ledgered files it finds and leaves them where they are; the Gradle plugin, whose run
directories are its own, still takes them back. Where the pack's `mods/` already has StageWright or
a jar named like a `--mod`, the pack's copy loads instead, and the log names that file with its
SHA-1 — and warns when it differs from the one the command line asked for, which before was a
single line saying the jar was not loaded again.

### A client whose X server would not let it in is ENV before it starts · green in unit tests and against this desktop's Xwayland; TCP, the authority file libXau reads, the host's own entry and the time limit since then in unit tests only

`DISPLAY=:99` with no server on it passed the check, and so did `DISPLAY=:0` with no, or a stale,
`XAUTHORITY`. Either way GLFW failed to initialise, NeoForge opened a dialog nobody would click, and
the run sat asleep until the stall watchdog killed it five minutes later. A local display (`:N`,
`unix:N`) is now asked with the X11 connection handshake itself, where libxcb would reach it — its
socket and, for `:N`, TCP on `localhost:6000+N` — presenting the cookie libxcb would: the entry for
this host in `XAUTHORITY`, or in `.Xauthority` under the client's `HOME`. A server that is not there
or refuses is ENV from the CLI and the Gradle plugin alike. A refusal quotes the server's reason and
names the authority problem: no file to present, a missing file, no entry for that display, or a
rejected cookie. When nothing answered, the message says what each connection attempt ran into. An
attempt that gets no answer within three seconds lets the client through. `WAYLAND_DISPLAY` no longer
excuses a dead `DISPLAY`: in a KDE Wayland session, LWJGL's own GLFW opens Minecraft's window through
Xwayland, and an X11-only GLFW passed as `org.lwjgl.glfw.libname` can do nothing else. An earlier
warning claimed a missing authority let GLFW through and only refused AWT; against a real pack it was
`glfwInit` that failed.

### The CLI ends a client stuck on a screen before its title screen as ENV at the stall limit, and names the screen · green in unit tests; a plain client run still green

A mod's update prompt standing in front of the title screen held a modpack's client for its whole
`--timeout`: the director logged "waiting for the title screen, currently on …" every five seconds,
and a log that keeps growing is never a stall. It now logs that line only when the screen changes,
so the command-line runner's stall watchdog ends the run after `--stall-timeout` and reports the
screen's class — where it used to guess from CPU use, and a client rendering a screen looks busy.
The Gradle plugin has no stall watchdog: a run under it still ends at its `timeoutMinutes`.

### A CLI client that cannot open a window is ENV in seconds, and the first cause is FML's own failure · green in unit tests and on a Wayland-only client

Under the command-line runner, a client that logs `glfwInit failed` is killed and reported as ENV as
soon as the line is written — twelve seconds into a NeoForge boot, where the stall watchdog took five
minutes. The Gradle plugin does not watch for it: its client run or companion waits on NeoForge's
dialog until the gate's `timeoutMinutes` ends it, or, in a hold, until it is stopped. The first cause
quoted from `logs/debug.log` is now FML's earliest failure (`Error during pre-loading phase`,
`Failed to create mod instance`) ahead of the "broken mod state" lines that follow it — a pack
missing a language provider had the fourth such line quoted instead — and the log is read as UTF-8,
so a localised date prints as written.

### `Recipes.all()` lists every loaded recipe, and `Recipes.registered(id)` asks without failing · compiled

`all()` was built from the by-result index, so dynamic and special recipes, and recipes loaded as
placeholders with no result, were missing from it and its size disagreed with `count()`. It now
lists every recipe id the run loaded. `registered(id)` answers whether a recipe is loaded; before,
the only way to assert a recipe was disabled was to catch the failure `resultOf` raises and match
its wording.

## 2026-09-27

### Coverage refuses to reconcile runs of different code · green in unit tests

Coverage read whatever results files it was given, however old, so a scene that executed only in a
topology last run against last month's code counted as covered today. The Gradle plugin now passes
the game a build id — the git work tree's HEAD plus a digest of uncommitted tracked changes, taken
once per build, when its first run starts; untracked files are not part of it — and the header of
every run it launches records it. Every header also records a `startedAt`. A companion client
records its run's id. Coverage over files whose builds differ is ENV under `MIXED BUILDS`, which
lists each file's build. Files with no build match each other and are never reconciled with one
that has a build. The command-line and attached runners record no build, so coverage cannot tell
their runs apart by code.

### A PASS whose cleanup threw is a FAIL · compiled

The harness wrote a scene's PASS and then ran its cleanups, logging any that threw. A scene that
could not undo itself was green while leaving the next scene a different world. Cleanups now run
first, and one that throws turns a PASS into a FAIL reading `cleanup failed:`, as the attached
runner already did. A FAIL or TIMEOUT keeps its own reason, and a skip stays marked `skipped`; a
must-skip scene that skipped and then failed its cleanup is RED rather than correctly skipped. A
block a cleanup places with `setBlock` where the scene placed a block entity is the restoration and
stays, rather than being reverted to air after it; nothing a cleanup places with `setBlock` is
reverted.

### A TIMEOUT before the body ran no longer counts as coverage · green in unit tests

When the world stopped delivering ticks while a scene was still preparing its arena, the harness,
or the stall watchdog if the tick never came back, recorded a TIMEOUT. Coverage counted any
TIMEOUT as an execution, so a scene whose body never ran could be the only evidence that it was
covered. Records written before the body was entered now carry `"bodyRan":false`, and coverage
treats them like `ENV_FAIL`. So does the companion client's probe when it resolves before it has
damaged the player, and an attached scene refused because out of process cannot honour its terrain,
clock or dimension.

### A dead socket is no longer a `StageWrightRpcException`, nor a refusal to `errorOf` · green in unit tests

**Incompatible:** code that catches `StageWrightRpcException` no longer catches a failed handshake,
a lost connection or an interrupt, and a call on a connection that has already closed throws
`StageWrightTransportException` at once rather than a `StageWrightTimeoutException` after the wait.

`StageWrightRpc` threw the same `StageWrightRpcException` for an error envelope and for a failed
handshake, a broken socket or an interrupt, and `errorOf` returned the text of either as the
driver's refusal. A test asserting that a call is refused with a given message could pass on a
transport error whose text happened to contain it. Transport failures now throw
`StageWrightTransportException`, a `RuntimeException` that is not a `StageWrightRpcException`:
`errorOf` and every `catch` written for a refusal let it through, and an `assertThrows` expecting a
refusal fails on it. Catch it separately where a lost connection should still count as a failure. An
attached scene whose connection is lost now fails saying so, instead of quoting the error as a
refusal or waiting out the timeout.

### A scene source that holds no scene is refused · green in unit tests

A `sceneScripts` or `--scenes` directory with no `.js` file in it was installed as nothing and the run
went ahead, and a `.js` file that never called `scene()` loaded without error. Without a manifest
naming those scenes, both were a green run over scenes that did not exist. The directory is now
refused before the game starts, and the file fails to load as a syntax error does.

### Coverage over runs that registered nothing is ENV, not GREEN · green in unit tests

A run with no suite header, or whose header carried `registryError`, contributed nothing to the
reconciliation, which was right while another run did. When none did — or the headers that remained
registered no scene — nothing could be named uncovered, and the report read "0 of 0 executed" with
exit 0. It is now ENV with a `NO EVIDENCE` line.

### `stagewrightCoverage` reconciles the companion client's results · green in unit tests

The task read only each topology's main results file. The companion client's probe is a registered
scene, and one that skipped on every topology was never reported. A topology with a
`companionResultsFile` is now reconciled with it too, labelled `<topology>-client`, and a missing
companion file is reported like a missing main one. A topology named like another's companion
label is refused rather than letting one results file replace the other. The CLI's `--coverage`
reconciles the files it is given, and its documentation now says to list the attached and client
results files.

### `passNote` is no longer suggested for a body with nothing to do · documentation

The guide and the javadoc recommended a noted PASS for a body that had nothing to do on a topology.
Coverage counts any PASS as an execution, so following that advice reported the subject as covered.
Such a body must `skip(why)`.

## 2026-09-22

### A WorldDriver StageWright cannot link against is refused by the loader · green in unit tests over the processed metadata

Neither loader's metadata named WorldDriver, and the only guard was a presence probe by class
name. A driver whose verb API had moved passed the probe; the `mc.test.*` verbs then failed to
link at server start and were logged as an error, leaving an orchestrator waiting on a trigger
that was not there. Both files now declare WorldDriver as optional with the range
`[0.1.0,0.2.0)`, derived from `worlddriver_version`: NeoForge as an `optional` dependency, Fabric
as `suggests` plus a `breaks` on everything outside the range, since Fabric Loader ignores a
`suggests` version. Without WorldDriver StageWright still loads, as before.

### Both loaders' metadata comes from `gradle.properties` · green in unit tests over the processed metadata

`fabric.mod.json` and `neoforge.mods.toml` expanded only `version`; the licence, description,
name and version ranges were literals, so nothing in `gradle.properties` reached either jar and
the two could drift apart the next time one was edited. They had already: both jars carried a
description different from `mod_description` and the display name `stagewright`, and the Fabric
jar accepted any Minecraft from 1.21 on where the NeoForge jar stops at `[1.21.1,1.22)`. Both now
take id, name, authors, licence, description and ranges from `gradle.properties`, with a new
`fabric_loader_version_range`. The Fabric jar therefore now refuses Minecraft 1.21 and 1.22, and
both show the name `StageWright`.

### The CLI jar no longer carries Rhino's mod metadata · checked in the built jar

The fat jar merged Rhino's jar whole, so `fabric.mod.json`, `META-INF/mods.toml` and
`META-INF/neoforge.mods.toml` declaring the mod `rhino` sat at its root. Dropped into `mods/` by
mistake, `stagewright.jar` would load on either loader as a second Rhino beside the one
worlddriver nests. Loader metadata from merged libraries is now left out.

### The engine and CLI jars carry the notices of the third-party code inside them · checked in the built jars

The engine jar holds minimal-json's compiled classes, whose MIT headers exist only in the `.java`
sources, and the CLI's fat jar merges minimal-json, Rhino (MPL-2.0), Gson and Error Prone
annotations (Apache-2.0), none of which ships its own license file. Both jars were handed out
with no copyright or permission notice and no pointer to Rhino's source. The engine jar now
carries `META-INF/licenses/minimal-json-MIT.txt`; the CLI jar adds `META-INF/THIRD-PARTY-NOTICES`
and the MPL-2.0 and Apache-2.0 texts, and the packaging check fails a CLI jar holding classes
from a library it has no notice for.

### Every jar carries the LGPL text, and every POM declares the license · checked in the built jars and generated POMs

The relicense changed the headers but no build packaged `COPYING` or `COPYING.LESSER`, so every
mod jar, `-sources` jar, plain-JVM library and the CLI jar was conveyed without the license the
LGPL requires to travel with object code, and no POM named a license at all, so scanners
reported the artifacts as unknown. All four builds now put both files under `META-INF/` in every
jar and declare `LGPL-3.0-only`, the project URL and the SCM URL in every POM, from one
`gradle/license.gradle`. `scripts/check_packaging.py` inspects the built artifacts for it.

### A registry that cannot be built is RED, with its error · compiled, registry and verdict green in unit tests

A duplicate scene name, an illegal origin pin, a `SceneProvider` with no scenes, a `.js` file that
does not parse or scene files with no Rhino all threw during SERVER_STARTED, so no header was ever
written and the run was ENV — "the game never armed" — pointing the author at a missing mod jar. The
registry is now resolved before the harness is built, and a refusal is written as the run's
whole results file: a header registering nothing with `registryError`, then a footer. The verdict
reads that as RED with the message; under autorun the server then halts as after a finished suite.
The CLI's `--attached` half treats a scene file that does not load the same way: RED, not exit 3.

### `--attached` ends on the true label of its exit code · compiled, green in unit tests

The closing line printed RED for anything non-zero, so a DEAD in-process half (canary on the wrong
outcome, results void) or an ENV one (never armed) ended the output reading as a code defect while
the process exited 2 or 3. Both closing lines now carry the label of their code, and the run's line
reads `VERDICT (in-process and attached): <label>`.

### Coverage refuses filtered runs and does not count ENV_FAIL as execution · compiled, green in unit tests

`stagewrightCoverage` and `--coverage` reconciled whatever results were on disk, so after a
`-Pstagewright.scenes` iteration they reported "N of N executed" over the subset the pattern kept.
A results file whose header records a filter now makes coverage ENV, naming the file. And an
`ENV_FAIL` record — written before the body runs — no longer counts as the scene having executed,
so a scene whose arena never loads on any topology is reported UNCOVERED.

### `--with-client` judges the client's own probe · compiled, green in unit tests

The joined client always ran its probe and wrote `stagewright-client-results.jsonl`, and the CLI
never read it: a probe that failed or timed out still exited GREEN, where the same pair of files
under the Gradle plugin's `companionResultsFile` was RED. The CLI now judges that file with the
engine's companion rule — its own header, worst verdict wins, missing file ENV — and provisioning
clears it and its heartbeat, rather than a `stagewright-results.jsonl` the client never writes.

### The CLI refuses an empty expected-scenes manifest, as the plugin does · compiled, green in unit tests

A manifest holding only comments or blank lines was a hard error under Gradle and a silently
skipped reconciliation under `--expect`, so one file got two verdicts. The refusal now lives in
`Manifest.read`, which both front ends call, and the CLI reads the manifest before it starts the
game.

### The CLI refuses options it does not know · compiled, parser green in unit tests

Any `--name value` used to be accepted and stored, so a typo was a setting nobody read:
`--expected expected-scenes.txt` ran with manifest reconciliation off and could exit GREEN over a
provider whose scenes had vanished, and `--clean-wrold false` deleted the world. An unknown option
now prints the usage and exits 3, and `--clean-world` takes only `true` or `false`.

### `-Dstagewright.filter` is gone · compiled, registry green in a unit test

A second, older filter still narrowed the registry by glob, but it never reached the suite header,
so the verdict judged a narrowed run as the whole suite — no FILTERED label, and a pattern that
matched nothing came out as a canary-only GREEN. The property now does nothing. Narrow a run with
`-Pstagewright.scenes` (the game reads it as `-Dstagewright.scenes`), which the header records.
`@SceneDef(tags = …)` was documented as feeding that filter; nothing reads it.

### A filtered run keeps the framework canaries · compiled, filter and verdict green in unit tests

`-Pstagewright.scenes` used to filter the canaries out with everything else, so a narrow run
carried no proof that the harness could still catch a failure. `MUST_FAIL`, `MUST_TIMEOUT` and
`MUST_SWALLOW` scenes now survive every pattern and are judged as in a full run. Since the
registered list is then never empty, "the pattern matched nothing" is judged on the scenes other
than those canaries, and stays RED. `MUST_SKIP` scenes belong to the suite and are still selected
by name.

### A skip no longer hides a `check` that already failed · compiled, attached home green in its unit test

A body that recorded soft violations with `check(...)` and then skipped — explicitly, or through
`player()`, `capability()`, `probe()` or `mods().require()` finding nothing — was recorded as a PASS
skip, and the violations appeared nowhere. Both homes now record it as a FAIL whose reason lists the
violations followed by `then skipped: <reason>`. The wording is one shared function, so the two
homes cannot drift apart on it. The new built-in canary `canaryCheckThenSkipMustFail` holds the
in-process harness to this rule: if a skip wins again, the run is DEAD.

### `--mod` refuses to take over a jar the pack already ships · compiled, green in unit tests

A `--mod` jar whose file name was already in the pack's `mods/` overwrote it and was written to the
install ledger, so the next run's sweep deleted it and the pack lost a mod it shipped with. An
install whose target exists and is not in the ledger is now refused before anything is swept, so a
refused install leaves `mods/` exactly as it was.

### Teardown sweeps and audits the arena a terrain scene actually played in · compiled, awaiting the self-test suite

The entity sweep and the leak audit used the grid slot's box at y=200 while a terrain scene plays at
the surface, so its leftovers were neither removed nor reported. Both now use the scene's own
origin. Two built-in scenes, `arenaLeftoversAreSwept` and `arenaLeftoversStayGone`, pin slots 2002
and 2003 to prove it in every run.

### Provision deletes a companion's stale endpoint descriptor · compiled, green in unit tests

Only the run directory's own descriptor was deleted, so a companion hold restarted later could be
dialled at yesterday's port while it was still booting. The descriptor beside every stale results
file is now deleted too.

### A skip for a missing capability names adapters that failed to load · compiled, green in a unit test

An adapter that threw while loading — typically a linkage error after the mod it wraps changed —
left the skip reading "nothing in this run offers X", as if the mod were absent. Every skip where no
provider matches now lists the adapters that failed and why.

### Endpoint URIs bracket IPv6 and dial a wildcard bind as loopback · compiled, green in unit tests

`TESTKIT_ENDPOINT` readers built `ws://host:port` from the bind address verbatim, so `::` or
`0.0.0.0` produced a URI nothing could dial. A wildcard now becomes the same family's loopback, IPv6
literals are bracketed, and the descriptor carries `mcpHost` when the driver's MCP bind differs, so
the MCP URI no longer assumes the RPC host.

## 2026-09-20

### Relicensed from MIT to LGPL-3.0-only · compiled

The text is `COPYING.LESSER` (the additional permissions) over `COPYING` (the GPL-3.0 text they
modify), the two-file layout the LGPL itself prescribes. `mod_license` follows in
`gradle.properties`, and both loaders' generated jar metadata was checked to declare it.

What it means for a consumer, which is the part worth being precise about: declaring the
artifacts as dependencies, writing scenes against the SPI, and running the gates are all *use*
of the framework, not derivation from it — the mod under test carries whatever license it
likes, and nothing about running StageWright against a closed-source pack changes that. The
copyleft attaches to StageWright's own sources and to modified copies of them.

One directory is exempt and stays MIT: `engine/src/main/java/.../engine/json/`, minimal-json
0.9.5 vendored verbatim from EclipseSource. MIT composes into an LGPL work in this direction,
but those headers are upstream's terms rather than ours — see `VENDORED.md` beside them.

### Documentation split out of the README and rewritten · checked line by line against the source

`README.md` was 1415 lines carrying a landing page, a tutorial, three contracts, the design
rationale and a changelog at once. It is now a landing page, with the rest under `docs/`: guides
for doing something, reference for what the contracts are, design for why the framework is shaped
this way, and an archive for records that describe the past and say so. `docs/README.md` indexes
all of it, and `README-zh_CN.md` is a Chinese translation of the landing page.

Consumers should expect the old deep links to break. `docs/orchestration-contract-v0.md` and
`docs/instrument-contract-v0.md` are now `docs/reference/orchestration-contract.md` and
`docs/reference/instrument-contract.md`; the three design documents lost their `-design` suffix
and moved under `docs/design/`; the version suffix is gone because it named a freeze rather than a
revision, and there was never a version one to compare against.

Several statements did not survive verification, and a consumer may have been relying on them. The
published-artifact table named coordinates that do not exist and omitted three that do; the task
naming was attributed to the plugin when it comes from the topology names a consuming project
declares; the provisioning step was documented as writing server properties it does not write; the
endpoint descriptor's file name, its `topology` field and its process id were all described wrongly;
and the instrument checklist enumerated assertions belonging to runners deleted some time ago. Each
is corrected in the reference documents rather than carried forward.

## 2026-09-18

### A provisioned client no longer waits for the compositor · green in the self-test suite

`options.txt` is seeded with `enableVsync:false`. With vsync on, the client's single thread blocks
in `glfwSwapBuffers` until the compositor presents the window — and a compositor that is not
presenting it (screen asleep, another workspace, a remote session) hands out about one frame a
second. Minecraft runs at most ten game ticks per frame, so the client falls to ten ticks a second
while the integrated server keeps twenty, and every scene that drives a client body needs twice the
server ticks it budgeted for.

What that looks like from the outside is not a slow machine. It looks like the bodies are broken:
arrival one cell short, a bank climb that "stalls", a craft that times out, a retreat chain that
never releases the channel. One run came back with eight red scenes, all client-body, on a box with
a load average under one.

The measurement that named it: three `jstack`s of the render thread all sat in
`RenderSystem.flipFrame` having burned 0.04 ms of CPU between them, and the failing scenes came in
at almost exactly 2x their green tick counts — 59 → 118, 355 → 676, 127 → 306.

## 2026-09-15

### An arena is stalled only when the whole level has stopped loading around it · green in the self-test suite

Two integrated-NeoForge runs after it were GREEN with no ENV_FAIL, against 7 and 4 in the two before;
their longest PREPs were 670 and 637 ticks, all client-body scenes following another.


The integrated-NeoForge ENV_FAIL was not a stuck chunk system. The readings below had the arena's
neighbours at `spawn` behind a server thread whose ticks went to `ChunkMap.processUnloads`, which looked
like the unloads starving the chunk executor. Running that executor from PREP for part of every tick was
tried and taken out again: the executor answered about fifty polls a tick, arenas still waited up to
380 ticks, and it changed the order every scene's chunks load in for a queue that was only long. Of
74 stalled arenas across the integrated-NeoForge runs on hand, 49 came straight after a scene that
adopted the real player, which only 6 in 100 scenes follow. That scene sends the player back where it
came from, the chunks there reload ahead of the next arena's neighbours, and the arena stood still
past `PREP_STALL_TICKS` while they did. PREP now also counts the level's loaded chunks and the chunks
it has turned ticking as progress, so an arena waiting its turn is not a stall; one that waits past
`PREP_CEILING_TICKS` still fails, and a stall's message names both counts. The report also lists the
unloads that are not ready.

### A stalled arena's report says where the server thread spent the wait · compiled

The fourth reading had the chunk executor holding sorter tasks that never ran, the server's own queue
all but empty, and an average tick time of 49.9 ms, a whole tick's budget: the thread had no time left
for those tasks, and the report could not say what filled it. Half way to giving up, PREP now samples
the server thread's stack every 5 ms for two seconds on a daemon thread, and the ENV_FAIL ends with the
most frequent stacks and their sample counts. A sample pauses the thread for an instant; nothing else
changes.

### The same report names what waits in the chunk executor and the server's queue · compiled

The third reading had the sorter's main queue holding work while its main executor waited on a batch,
with two tasks sitting in the chunk executor. Vanilla runs chunk executor tasks only once the server's
own task queue is empty and the server has time before its next tick. The report now ends with both
queues, each with the classes of the tasks at its head (a server task also names the tick it was queued
on), the server's tick count, its average tick time and whether it is sprinting. It still only reads.

### The same report ends with the chunk task sorter's state · compiled

The second reading had every chunk within two of the arena that was not already FULL stopped at
`spawn`, one step short, with no generation task pending and two main-thread tasks. The `FULL` step
runs on the main thread through `ChunkMap`'s task sorter, which holds a chunk's tasks while an earlier
one is acquired and puts an executor to sleep until a release. The report now ends with the sorter's
debug line (each queue's acquired chunks and the sleeping count), whether it has work, and each queue's
first non-empty priority. The sorter and its queues are read by reflection on their Mojang names.

### The same report says how far generation got around the arena and what is queued · compiled

The arena-chunk report now also gives each arena chunk's ticking future, and for every chunk within
two of the arena its latest generation status and full-chunk future beside its ticket level, then the
number of pending generation tasks and main-thread tasks. The first reading on integrated NeoForge had
every arena ticket at entity-ticking level and every entity-ticking future pending. The promotion
behind that future waits for generation to FULL of every chunk within two and then for a main-thread
task, so these are the places it can be standing. The generation queue is read by reflection on its
Mojang name and prints `?` where that name is absent.

### An arena PREP gives up on says what the chunk system thinks of it · compiled

The ENV_FAIL for an arena that never became usable now ends with, per arena chunk, its ticket level,
full status and entity-ticking future (`pending`, `done`, or the failure it holds — a holder never
promoted still holds the unloaded result), and the ticket levels of every chunk within two of the
arena. It is for the integrated-NeoForge failure where every arena chunk is present, none ticks
entities, and the count never moves: the old message could say that much and not which of an
unticketed chunk, an unpromoted holder or a failed promotion it was. Reads only; nothing is loaded or
ticketed. The holder is found by reflection on its Mojang name; where that name is absent the chunk's
public debug line stands in, without the future.

## 2026-09-11

Everything below marked **green against a third party** was verified on a 262-mod NeoForge 21.1.248
pack nobody here maintains: server topology GREEN, a crashed client ending its run in about a minute
instead of forty-five, `--results` landing where the CLI then read it, and detection naming 21.1.248
out of the fourteen loaders installed beside it.

### `--results` renames the file the game WRITES, not only the one the verdict opens · green against a third party

The flag renamed the reader and nothing else. The harness kept writing
`stagewright-results.jsonl`, because no property, argument or file carried the name across the
process boundary — so `--results stagewright-server.jsonl` produced a run that executed every scene,
finished green, wrote a complete results file, and was judged `ENV — the run wrote no results`
against a path nothing was ever going to write. That is the same verdict a pack gets when the
framework jar failed to load, which is where it sent the reader.

The name now travels as `-Dstagewright.results`, passed on every run including the default one so
the game's command line records the file a reader will go looking for, and honoured by
`StageWrightCommon` when it builds the harness. The plugin's `resultsFile` gets the same treatment,
conditionally: a topology on the convention produces a byte-identical command line to before. A
StageWright jar older than the property ignores it and writes the convention, which is exactly the
old failure again — so the ENV verdict now names that possibility when the run was renamed.

### A run ends when its results file says so, not when the game's JVM exits · green against a third party

Those were the same statement for as long as every pack could close itself. A dedicated server halts
when the suite drains, so waiting for the process was waiting for the run. On a 262-mod pack it is
not: the suite finishes, the footer lands, the harness's exit watchdog warns and calls
`Runtime.halt(0)` — and the process is still there afterwards, in futex wait, unreachable by `jcmd`
and silent under `SIGQUIT`, which is what a JVM stuck inside `VM_Exit` looks like from outside.
`halt` is already the most forceful thing a JVM can do to itself; it still needs a safepoint, and a
process wedged in native code never reaches one. Nothing inside the game can improve on that.

So the supervisor is now the backstop. Every topology waits for the done footer, gives a finished
game 45 seconds to close itself — longer than the harness's own 30-second watchdog, so a JVM that
can go down always does — and then kills the process tree and judges the finished file. A pack that
cannot end its own process costs 45 seconds instead of the whole `--timeout`.

### A crash report ends the wait, and then ends the explaining · green against a third party

The other half of the same problem, and the reason the first one was hard to see: a crashed
Minecraft frequently does not exit either. One mod's un-shut-down thread pool keeps the JVM in the
process table long after the crash report is on disk and the window is gone, so `Process.isAlive`
stays true, the CLI waits out the full `--timeout`, and then reports "the run wrote no results" —
true, forty-five minutes late, and silent about the report that has been sitting in `crash-reports/`
since minute three.

The directory is snapshotted before the launch and polled beside the results file. Names rather than
timestamps decide what is new, because a pack directory is reused and its old reports would
otherwise fail every run before it started. The crash line then points at the launcher's own
output, which a `--display-client` run now writes to `stagewright-client-launch.log`
(`stagewright-headlessmc.log` stays the HeadlessMC launch's), so the pointer no longer names a
launcher the run never used.

The ENV verdict that follows now says the crash report and nothing else. It used to name the report
and then offer three guesses underneath it — the framework jar may have failed to load, an
`-lwjgl` stub may have handed a mod an all-zero image, you renamed the results file — so the last
three paragraphs a reader saw were all wrong about a run whose cause was already on disk, and one of
them was about a stub `--display-client` never uses. A report is the game's own account; the guesses
are still printed when there is none, which is the case they were written for.

### Loader detection reads the pack's own launch script · green against a third party

A pack directory holds every loader it has ever had installed — fourteen, in the one that found
this — and detection picked the newest by STRING compare. Two ways that is wrong, both live in a
real directory: `21.1.9` sorts above `21.1.117` because `'9' > '1'`, and a `21.5.34-beta` installed
beside the `21.1.248` a pack actually boots wins on every ordering rule there is. The failure is not
reported as a wrong loader; it comes back as a mod's dependency check — *"jei requires neoforge >=
21.1.248, current 21.5.34"* — which reads like an incompatible mod list.

Ordering was the wrong question. A NeoForge or Forge installer writes `run.sh` and `run.bat` naming
one argument file, and that version is by construction the one the pack boots. Detection reads them
first, on either platform (they differ only in path separator), and says so. Only when no script
names one does it guess at the newest, now by numeric segments with pre-release suffixes sorting
below the release they precede — and it says that it is guessing, and names the version it picked,
because "which one did you just launch" is the first question the resulting error raises.

### The client director waits for the first resource reload before it counts anything · compiled

A client ticks throughout its own loading: `Minecraft.run` calls `runTick` from the first frame and
`runTick` calls `tick` on the timer, so client-tick events fire while the loading overlay is up and
mods are still being constructed. The director was fed from tick one, which meant its title-screen
settle window — 40 ticks, an allowance for a screen to settle — was being spent inside a 262-mod
pack's load, and its "waiting for the title screen, currently on …" line was reporting on a game
that did not exist yet. It now returns until `Minecraft.isGameLoadFinished()` is true and no overlay
is up, and logs the transition once so a slow load is distinguishable from a hang.

This is a guard on what the DIRECTOR does and explicitly not a fix for what other mods do in that
window. A mod whose own client-tick handler reads a config value before its config is loaded crashes
on the first tick under any launcher, with no StageWright frame on the stack; the CLI now reports
that as the crash it is instead of waiting for it to become a timeout. Confirmed by re-running the
pack that raised it: the third-party handler still throws, from the loader's own game bus, where the
director has nothing to gate.

## 2026-09-06

### Provisioning forces `sync-chunk-writes=false` · green in the self-test suite

A dedicated-server gate could run out of heap a third of the way through the suite and die as a run
of `ENV_FAIL … only 0 reached entity-ticking` with an `OutOfMemoryError` above it — on NeoForge
every time, on Fabric only when the suite was long enough. Nothing in the scenes leaked. Every arena
is staged in fresh chunks, so a run generates a few hundred chunks per scene and hands each to the
level's single `IOWorker` thread; with vanilla's default `sync-chunk-writes=true` every region write
is an fsync, the thread never catches up, and the backlog sits on the heap as queued tasks and
unwritten chunk NBT. Sampled with `jcmd GC.class_histogram`: 170,000 queued writes and 9,000
unwritten chunks by scene 53, 460,000 and 29,000 by scene 125, on both loaders.

`provision` now forces the key off next to `online-mode` and `level-seed`. The same NeoForge suite
that died at scene 120 finishes GREEN with the live set under 1 GB at every sample and an empty
write queue. The world is deleted before the next run, so the durability the flag buys was never
worth anything here.

## 2026-08-10

### A run that dies without a verdict now says where it was · green in the self-test suite

"No done footer — the harness died mid-run" is a correct verdict and an unusable one. It is what an
operator gets when the process was killed rather than finished — the orchestrator's wall-clock
ceiling, an OOM, a `halt` from somewhere else, a GC spiral that starves even the stall watchdog —
and it names no scene, no tick and no time. The next move it leaves you is opening a multi-megabyte
game log and searching backwards for the last scene mentioned, which is a thing a machine should
have written down.

The watchdog now writes it down. Once a second, on healthy polls as much as on the poll that
declares a stall, it rewrites `<runDir>/stagewright-progress.json` in place with the running scene,
the tick count, and the ticks delivered in its open window. Truncated rather than appended, so a
suite of any length costs one line of disk and a reader needs no scan; kept out of the results file
for the same reason, since a heartbeat per second is thousands of lines in a long suite and would
bury the records the file exists for. `provision` deletes it beside the results, because a leftover
heartbeat still names a scene and would answer "where did it die" with the previous run's.

The verdict reports it **only when the footer is missing**. That restriction is the design, not
caution: the file outlives a healthy run, so on an ordinary RED it would point at whichever scene
happened to be last and invite an investigation into something unrelated to the failure. The rate is
carried as the raw pair rather than a quotient, because once divided a world that stopped and a
world that is crawling both round to zero and they are different bugs — and a third reading matters
just as much, since a healthy tick rate at the moment of death means the operator should stop
looking for a stall at all.

Verified as **green in the self-test suite**: nine unit cases over the degenerate heartbeats a
killed process actually leaves (absent, empty, half-written, from a skewed clock), plus the whole
path on real artifacts — a gate run wrote a heartbeat reading `2226 tick(s) in the preceding 111s`,
provision cleared a planted stale one, a GREEN run printed nothing, and the same results file with
its footer stripped produced:

```
no done footer — the harness died mid-run
last heartbeat: scene 'pack.runsAtTheClockItAsked' at tick 2226 — 2226 tick(s) in the preceding 111s
  (the world was healthy — whatever killed this run, it was not the tick), written 95s before this verdict
```

## 2026-08-09

### A starved scene now ends itself, and only an unrecoverable run is killed · green in the self-test suite

A frozen tick counter was the only stall this watchdog knew. Measured on worlddriver's playthrough
suite, three runs died a different way: the server sat at **0% CPU**, parked in
`MinecraftServer.waitUntilNextTick`, having burned 16 ms of CPU in 200 seconds — and the watchdog
said nothing, because the counter was still *creeping*. A server ticking once every few seconds is
wedged by every measure that matters here: no tick-counted budget can expire inside the run's
wall-clock timeout, nothing more is written, and the operator waits out the full timeout to learn
that something died somewhere. That is exactly the outcome this class exists to prevent.

So the same 90-second window now also carries a rate floor: fewer than **20 ticks** in it is a stall
even though the counter moved. The floor is deliberately absurd rather than merely low — nominal is
1 800 ticks per window and a run labouring through chunk generation still manages hundreds — so it
keeps the promise the "why a stalled counter and not a slow tick" note already made: never fire on
"busy". The verdict line names which of the two it saw, because a deadlock holding a lock and a
server being told it has time it does not are different halves of the process to go looking in.

That criterion is now checked in two places, and the second one is the point of this entry. The
watchdog kills the RUN, which is a last resort: whatever else was going to be tested that day is not
tested. But a stall is usually one scene's problem — a mine that will not finish, a pathfind into
something pathological — and the rest of the suite is perfectly capable of running. So the harness
checks the same criterion on the tick and ends the SCENE, recording a TIMEOUT row that names it and
letting everything after it run. The watchdog stays for the case the harness cannot cover: the check
lives on the tick, and the failure it looks for is the absence of ticks.

**The two must not share a deadline.** They ask one question and take opposite actions, so with one
threshold they race — and the watchdog wins it systematically, because its window opens once when
the run arms while the harness's reopens at every scene boundary. Measured, with the criterion
temporarily made impossible to satisfy: the watchdog fired first and the run died `DEAD` after one
scene, which is precisely the outcome the harness's check was added to replace. The run window is
therefore **three scene-windows**: the harness gets three turns to end a starved scene and let the
world recover, and only if none of them helps does the run end.

Verified as **green in the self-test suite**, in both directions. Firing was measured by making the
floor unsatisfiable for one throwaway run: the harness recorded `awaitTicks -> TIMEOUT` with the
starvation reason, **the next scene passed normally**, a scene starved before its context existed
recorded cleanly rather than throwing, and the watchdog took over at the third window. Not firing
was measured by restoring the thresholds: both loaders GREEN, zero starvation rows across 214
scenes.

## 2026-08-06

### A companion run now carries the environment its build system staged · green in the self-test suite

`stagewrightDedicatedServerWithClientNeoforge` had never been green. Its companion client wrote no
probe results, and the reason was one environment variable.

Both build systems stage some environment entries in a property rather than on the spec, and merge
them into the real environment in the first line of their own task action — which a companion never
reaches, because it is launched FROM the spec rather than by running the task. `SideProcesses` knew
ModDevGradle's staging property and not loom's.

What loom stages there is `MOD_CLASSES`: how NeoForge in dev learns which classes belong to which
mod. Without it FML still finds the mod file — the `neoforge.mods.toml` is in the resources output,
which IS on the classpath — so it reads the manifest, prints the mod in the mod list, attaches no
classes to it, finds no `@Mod` to construct, and carries on. **A mod with no code is a legal mod, so
nothing warns.** The driver was absent from a JVM that listed it.

The Fabric twin was unaffected throughout and that is why this looked like a NeoForge bug for two
sessions: fabric-loom passes the same information as a `-D` system property, which is on the command
line and survives being copied. Diagnosis was `Found supplied mod coordinates [{}]` in the companion's
debug log against `Got mod coordinates main%%…` in a run of the identical task started by Gradle.

All six worlddriver topologies are now green.

### A recipe can be RUN, not only read · green against a third party

Everything `s.recipes()` did was about recipe DATA — who declares what, whose ingredients resolve,
what the graph closes over. None of it executes anything, so none of it could see a recipe whose
`matches()` rejects its own declared ingredients or whose `assemble()` returns the wrong stack. Such
a recipe is registered, has resolvable ingredients, and `closureOf` walks straight through it: every
static check passes and the item is craftable by nobody.

`crafts(recipeId)` fills a recipe's grid from its own declaration and runs it. `craftAudit()` does it
to the whole run and returns a `CraftAudit`. Measured: vanilla **887 attempted, 887 succeeded**; All
the Mods 10 **45,115 attempted, 45,055 succeeded, 47,143 skipped**.

The interesting part is what "skipped" and "failed" turned out to mean, none of which was designed in
advance — each came from a run:

- **Not a crafting grid.** Only `CraftingInput` can be built from a recipe's own declaration. A
  smelting recipe, and every type a tech mod registers, needs an input this cannot construct.
- **Declares nothing.** Vanilla's map cloning, armour dyeing and firework assembly compute
  themselves from whatever is in the grid and declare no ingredients and no result. The first cut
  audited them anyway and **reported five vanilla recipes as broken on a clean install** — the most
  expensive kind of false positive a whole-pack audit can produce. Detected by what a recipe
  declares rather than by `isSpecial()` alone, so a mod that forgets the flag is still covered.
- **Declares everything and never matches, on purpose.** ComputerCraft ships 40 recipes of type
  `impostor_shaped` / `impostor_shapeless` so JEI can *display* a disk being dyed while the real
  crafting happens elsewhere. They genuinely do not make their output and nothing is wrong.

So `failures()` cannot be asserted empty on a pack. The line is the **serializer**:
`failuresInVanillaTypes()` is the assertable subset, because a `minecraft:crafting_shaped` recipe is
run by vanilla's own matcher and has no room for "I meant it not to work". Not a threshold, not a
baseline file, nothing to update when a pack adds mods. On ATM10 all 60 failures are mod serializers
and the vanilla count is 0.

That split was **keyed on `RecipeType` first, and was vacuous** — every crafting-grid recipe in the
game shares the one type `minecraft:crafting`, so it matched nothing, returned an empty list, and
read exactly like a clean pack while 60 recipes were failing. `failuresByType()` exists because of
it: a breakdown naming `computercraft:impostor_shapeless=16` beside a vanilla count of 0 shows the
split working, and the same 0 beside a breakdown naming `minecraft:crafting_shaped` would show it
broken. A filter that can never match must not be able to look like a clean run.

### Menus open on more of a modpack, and opening one no longer kills the client · green against a third party

`s.menu()` was written against Twilight Forest and worked. Pointed at All the Mods 10 from a `.js`
file it failed twice, and both failures were the facet's:

- **It asked only the block for a `MenuProvider`.** `BlockBehaviour#getMenuProvider` returns null by
  default; vanilla blocks get an implementation from `BaseEntityBlock`, which forwards to the block
  entity. A mod with its own block hierarchy never overrides it while its block entity often *is* a
  provider — so the facet found vanilla-shaped blocks and missed most of a modpack, which is
  backwards for a framework whose subject is packs. It now asks the block first (nothing that
  answers is overridden, so no conditional provider is bypassed) and falls through to the entity.
- **Opening sent the vanilla open packet, and that ended the run.** The client rebuilds the menu
  from a data buffer the opener is expected to have written, and a generic caller cannot know what a
  mod's factory reads. Actually Additions' coal generator read a `BlockPos` out of a null buffer and
  took the client's packet listener down mid-suite: 9 scenes of 33 ran, and the verdict blamed
  coverage. The facet now builds the menu server-side — the mod's own `createMenu`, its real slots,
  its real click handler — and opens no screen, which is the half it already documented as its
  scope. Guessing "probably a BlockPos" would have fixed one mod and broken the next.

`hasMenuAt(dx, dy, dz)` is new, and is the reason the limit is now visible rather than folklore:
`openAt` throws, so it cannot be used to ask *whether* a block is reachable, and that is a pack
author's first question. Measured on All the Mods 10: **of 14 surveyed blocks the pack has, 5 expose
a menu and 9 do not** — 3 of the 5 being vanilla. Mekanism is in the second group
(`TileEntityMekanism` implements seventeen interfaces and `MenuProvider` is not one), while its
capabilities stay perfectly readable. The two seams are independent.

Twilight Forest's uncrafting-table scenes pass unchanged on the new open path.

### A client probe with no driver reports that, instead of taking the client down · green against a third party

`ClientProbes.arm` dereferenced `WorldDriverCommon.api()` on the assumption the driver was up in the
client process. It is not, in the runtime this framework exists for: a third-party mod's client has
no worlddriver and never should. Two different runs paid for the same missing check —

- **NeoForge's joining client** listed the driver and constructed nothing, so `api()` was null, the
  probe threw out of the client tick, and the gate could only say "the companion client wrote no
  results". True, and it names nothing. (That one was worlddriver's own bug, and is fixed above.)
- **Twilight Forest's client** has no driver class at all, and the guard could not even run: a
  `NoClassDefFoundError` on the tick after joining. Null-checking a class is still a reference to it,
  and so is a field typed `Consumer<DriverEvent>`. The client died, the server's suite ran with no
  player, and **twelve scenes skipped** — reported as a coverage problem three log files away from
  its cause.

Every worlddriver reference now lives in `DriverFeed`, which names the class as a *string* to test
for it and is never loaded by a runtime that answers no. Absence is a **skip** — a PASS carrying the
`skipped:` prefix and the flag, judged by the same contract as any other, so it counts as untested
rather than as tested-and-fine. Where the driver IS present the probe still executes and still
asserts the damage source survived the wire; worlddriver's own client topology reports
`[source=outOfWorld, lost=2.0]` unchanged.

### A companion client gets the harness installed too · green against a third party

`installMods` copied the harness jars into the server's run directory and no other. A topology with a
`companionRunTask` therefore launched a second game whose `mods/` was empty — which is not an error
anywhere: the client boots, joins, ticks, never arms a probe, and the run hangs until the server's
own budget ends it. Twilight Forest's production topology did exactly that on its first run.

The provision task now installs into the companion's run directory as well, resolved from the
companion `JavaExec`'s own working directory rather than guessed from the task name.

Doing that resolution lazily is what surfaced the second half: holding a `JavaExec` to read later
captures a `Task`, which the configuration cache cannot serialise. The directory is now read in
`afterEvaluate` as a plain `File`. The **companion mechanism itself** — a run task that starts
another task's spec as a child process — has the same shape and always did, so the run task declares
`notCompatibleWithConfigurationCache` with that reason instead of failing the build with a stack
trace. Capturing the companion's whole command line as values at configuration time would lift it,
and is in `TODO.md`.

### A pack's client topology can run on a real account · green against a third party

`--account <id>` makes a HeadlessMC account primary before launching; `--online` uses whichever one
it already has selected. Both exist for one reason: `hmc.offline=true` is not only "no account", it
*forces* `-lwjgl`. So an account is not a nicety for a modpack — it is the switch that turns the stub
off, and with it the whole class of load-time failures the previous entry describes.

- **Logging in is not ours to do.** The CLI never prompts for credentials, never stores a token and
  never writes one into a results file or a log. HeadlessMC already has `login` (Microsoft
  device-code) and `account`; run them from the game dir and the credentials stay in that dir's
  `HeadlessMC/auth/.accounts.json`, out of the machine's real `.minecraft`.
- **The session is HeadlessMC's too.** An earlier cut of this built the session itself and threaded
  it into the launch arguments — deleted. Owning a third party's auth flow to hand it back its own
  argument list is a maintenance liability for nothing.
- **`--launcher-jvm "<args>"`** puts arguments on the launcher JVM, because **Java ignores
  `HTTPS_PROXY`** and behind a proxy the login times out with nothing to point at. The CLI now warns
  when the environment variable is set and no proxy property was passed.

Measured on All the Mods 10, from a launcher-installed instance: 480 mod jars, 520 in the loader's
list, nothing removed, GREEN. This also retires the derived client directory the previous entry used
— a client built out of the *server* pack needs jars pulled to boot at all (`IrisSearch` ships there
without `iris`), and each removal makes the runtime less the pack: 2,199 advancements against the
server's 2,490. The launcher-installed instance reports 2,490.

### A skip is no longer reported as a pass, and never running anywhere is now RED · green against a third party

A skipped scene resolved as PASS and printed as `pass:`, which is how the All the Mods 10 suite came
to report GREEN over two of the six subjects it exists to test. `atm.advancementUnlocksForAPlayer`
(advancement unlock) and `atm.aQuestCanBeClaimed` (quest claim) were registered, reconciled against
the manifest,
counted in the footer — and skipped for want of a player in every run that has ever existed, because
the pack has only ever been run on a dedicated server. Every one of those runs was honestly green.
Nothing anywhere said the two subjects were untested.

- **`skipped` is a field on the scene record**, stated by the two writers, no longer inferred from a
  `"skipped: "` prefix on a prose reason. Omitted when false, so a run where nothing skipped produces
  byte-identical lines to before. The reason prefix is still written and still read: the field alone
  would report every skip in a pre-existing results file as a scene that ran, and the prefix alone
  breaks the day someone rewords the message. Each fails toward a false green on its own, in
  different situations, so both are checked.
- **The verdict prints `skip:` and closes with a `COVERAGE:` census.** Twilight Forest's dedicated
  run now says `12 scene(s) executed, 12 skipped on this topology and tested nothing` next to its
  GREEN. Still GREEN — a topology without a player is not a defect in a scene that needs one.
- **`stagewrightCoverage` (Gradle) and `--coverage <files>` (CLI) reconcile the runs against each
  other**: every scene any run registers must have EXECUTED in at least one of them. This is not a
  hand-maintained list of what must run where — such a list would be updated by the same person who
  just forgot to. It needs no maintenance: add a scene and it is covered by the check the moment it
  exists. Twilight Forest's two topologies: GREEN, 24 of 27. All the Mods 10's one: **RED**, naming
  the two scenes above.
- **`@SceneDef(mustSkip = true)` is the only exception, and it is an assertion, not an excuse.** For
  the three self-test scenes whose subject IS the skip — a `nosuchmod:` capability, a dimension no mod
  registers. Until now those were green whether they skipped or executed, which made them the only
  scenes in the suite incapable of failing. The verdict now requires the skip, and calls a run **DEAD**
  if one executes: what broke in that case is the absence detection every other suite's skips are
  trusted through, so the run's greens stop being evidence. That is the MUST_SWALLOW argument, applied
  where it always belonged.

Deliberately not done: a manifest annotation for "this scene must run here". It would have to be
per-topology, Twilight Forest shares one manifest between two, and it is exactly the hand-maintained
table this repo keeps learning to distrust.

### The recipe closure can see into modded recipe types · green against a third party

`closureOf` walked eleven items down from the ATM Star and stopped, because
`Recipe#getIngredients()` is a default method returning an empty list and no mod adding its own
recipe type has any reason to override it. So the walk never left the star/star-block compression
loop, reported zero leaves and zero unresolvable slots, and looked entirely healthy doing it. "The
pack's goal item is reachable" was, in practice, "the pack's goal item exists".

Every recipe that loaded from a datapack has a codec that read it, and `Recipe.CODEC` is a dispatch
codec keyed on the recipe type — so the same codec writes it back out, custom type and all, with no
knowledge of the mod required. The walk now re-encodes an ingredient-less recipe and follows every
item id in the JSON. Measured on All the Mods 10: **11 items → 12,904, 22 recipes → 28,787**, depth
10 → 15, 0 leaves → 3,123, and `unresolvable` still 0 — which is now a statement about 28,787
recipes instead of 22.

- **A separate channel, not a better `ingredientsOf`.** A JSON field naming an item is not a slot
  requiring one: a `"group": "bucket"` lands there too, and nothing in the JSON distinguishes them.
  So mentions can grow the graph but can never report an unsatisfiable slot, which is the one thing
  `uncraftable()` exists for. `Closure#inferred()` names the items that arrived this way — 1,035 of
  the 12,904, so 92% of the graph still came in through declared ingredients.
- Tag references are normalised whether they arrive as vanilla's `"#c:ingots/iron"` or as a mod's
  own `{"tag": "c:ingots/iron"}`. Without carrying the key down, the second form reads as an item id
  that does not exist and is dropped silently.

### A modpack's client topology launches on the real display · green against a third party

`--display-client <version>` runs the client already installed in the game directory, with a real GL
context. HeadlessMC still installs it — that part needs no account and works — but its *launch* is
always `-lwjgl`, and that is not usable for a pack:

- `hmc.offline=true` **forces** the stub ("You are offline, game will start in headless mode!"), and
  a headed HeadlessMC launch needs a real Minecraft account, which CI cannot have.
- Under the stub, a mod that reads image pixels while loading sees an all-zero image and throws —
  Supplementaries reading a palette strip through Moonlight, measured. NeoForge then dispatches setup
  a second time trying to recover and the run dies in twenty "already registered" errors that name
  nothing relevant. Removing the mod only surfaces the next one.

What this bought, on All the Mods 10: **advancement unlock and quest claim executed for the first
time.**
`atm.advancementUnlocksForAPlayer` passes; `atm.aQuestCanBeClaimed` failed on its first ever
execution because three of the pack's 546 startable quests are already complete the moment a player
joins — FTB Quests finishes a quest as soon as its tasks are satisfied, and a welcome quest's task is
satisfied by existing. The scene picked the first startable quest and asserted it was unclaimed. Now
it picks the first startable and *unfinished* one, and records how many were already done.

Also fixed here: the CLI reported "did not finish within 90 minutes" for a client that had crashed in
three. The wait now distinguishes timed-out from died, because the two send you to different places.

### Scenes can run OUT of the game process · green against a third party

A third home for scenes, beside in-process (`config/stagewright/scenes`) and the JUnit attach module.
`--attached <dir>` runs `.js` files in the CLI's own JVM, over the driver's RPC socket, against a held
server. **This adds one, it does not replace one**: the arena, the world pin, the leak audit and
byte-determinism cannot leave the server thread, and nothing here pretends otherwise.

- **`:stagewright-attached`, the vocabulary both homes share as one compiled artifact.** `Expect`,
  `SceneFailure`, `SceneSkipped`, `SceneOutcome`, `Clock`, `Terrain`, `Canary`, the Rhino runner, the
  prelude and the RPC client. Assertions report through a new `SceneReport`, which `SceneContext`
  implements — so there is exactly one `Expect` and a method that exists in one home exists in the
  other by construction. The design that preceded this had an example calling `.isAbove(60)`, which
  has never existed; a vocabulary maintained as prose drifts, and this is the version javac checks.
- **A NEW package (`…stagewright.contract`), not a slice of `…stagewright.scene`.** api owns that
  package outright and says why: split across two jars it is a hard `ResolutionException` at FML boot.
  The cost was ~20 import lines, paid once, against a class of failure that only shows up as a dead
  game.
- **`Scripts.unwrapOurs` is shared, and that is the point of sharing it.** Rhino wraps anything a
  script's Java call throws, so `instanceof SceneSkipped` on the raw throwable is always false — the
  bug that reported every skip in every pack as FAILED. Copying the runner would have reintroduced it
  verbatim in the second home, and it would have hidden just as long, because it is invisible on a
  failure and only shows on a skip.
- **The out-of-process home refuses what it cannot do, by name and with the reason.** Arena verbs,
  world writes, and the whole capability surface. `setBlock` is refused specifically because letting
  it through would be quiet: there is no slot allocator, no force-load, no sweep and no audit out
  there, so every attached scene would build on the last one's rubble and fail somewhere unrelated.
  And a refused `capability()` says plainly that this is NOT the mod being absent — `ServiceLoader`
  scans the GAME's classpath, so out here an installed mod and an uninstalled one look identical, and
  reporting the framework's own limit as a missing mod is the species of bug this repo keeps catching.
- **Waiting is `waitUntil(...)`, not `await(...).within(ticks)`.** Out of process every call is a
  round trip and the game ticks between any two, so a tick budget cannot be honoured — only
  approximated by wall clock, and wrongly: catch-up ticks run in ~3ms, not 50ms. A method that meant
  something different in each home would be worse than not having one. Poll counts are recorded.
- **A scene declaring `terrain` / `clock` / `dimension` is refused out of process rather than run.**
  Those shape the world it stands in; running the body anyway would assert against whatever world
  happened to be loaded, which is a result with no relationship to what the author wrote.
- **Empty registration is RED**, checked before the verdict sees it. The companion path judges without
  reconciling an expected-scene list, so a header plus a `done` footer and nothing between is a
  structurally perfect GREEN for a run that executed nothing.
- Verified on All the Mods 10 with a driver installed (`--mod`): three attached scenes and thirty
  in-process ones from one command, worst-wins GREEN, exit 0. Getting there cost three real bugs,
  each of which is now something the code says out loud:
  - **`--attached` on a pack with no driver hung for the full timeout.** The game diagnosed it at
    second thirty ("worlddriver-rpc.port does not exist") and the CLI would have waited another
    fifty-nine minutes. It now watches for that line and stops, explaining that `--scenes` needs no
    driver and `--attached` does.
  - **The websocket URI needs its `/rpc` path**, and without it the handshake does not fail — it
    times out. Five minutes of retries reported "the pack is probably still starting", which was
    confident, well-phrased and wrong. `:stagewright-junit`'s reader always had the path; two readers
    of one descriptor each learned it separately.
  - **A loaded chunk is not a ticking chunk.** The liveness scene put a fuelled furnace at spawn and
    watched it stay unlit while every read answered normally. In-process the harness pins the arena;
    out here a scene has to ask, so it now `/forceload`s first — which is also what
    `getForcedChunks()` actually reads.

## 2026-08-05

### Nothing ticked in a player-less suite after the first fifteen seconds · green against a third party

- `ServerLevel.tick` computes `!players.isEmpty() || !getForcedChunks().isEmpty()`, and when that has
  been false for **300 consecutive ticks** it jumps over both the entity loop and
  `tickBlockEntities()`. A dedicated topology has no player by definition, and the arena's pin is a
  runtime `TicketType.FORCED` region ticket — which is **not** what `getForcedChunks()` returns; that
  reads the `/forceload` saved data. So the pin that keeps the arena loaded contributes nothing to the
  emptiness test, and fifteen seconds into a suite every remaining scene runs in a world where nothing
  moves on its own.
- Everything else about such a level looks healthy: the server loop runs, chunks stay loaded, commands
  work, blocks can be placed and read back, and every chunk-status question — `getFullStatus()`,
  `isPositionEntityTicking`, `shouldTickBlocksAt`, `areEntitiesLoaded` — answers **true** and is
  correct, because chunk status is not what is being tested.
- Which made one bug look like three, differing only in WHEN a scene runs. worlddriver's entity scene
  is seventh and passed inside the window; its block-entity probe is around the hundred-and-ninetieth
  and never ticked. All the Mods 10 boots slowly enough that even the entity scene landed outside the
  window, so there the ENTITY half failed too — and the two halves were investigated as different
  problems, one of them as "a modded machine refuses every write".
- `StageWrightCommon.onServerTick` now calls `resetEmptyTime()` on every level, every tick. That is
  vanilla's own escape hatch — what `ServerChunkCache` calls for a force-load through the supported
  path — and all levels rather than the arena's, because PREP generates terrain before a scene's
  level is chosen.
- **Where that call lives is half the fix.** The first version put it on
  `StageWrightHarness.observeServerTick`, which is only reached once a harness exists — and under
  `holding()` no harness is built at all until `mc.test.run` asks for one. So it fixed the path that
  was already about to run a suite and left the hold window untouched, which is the window
  `:stagewright-junit` attaches into, and the one attached scripts are designed around. Keeping a
  level awake is a property of "StageWright is loaded", not of "a suite is mid-run"; both loaders
  register the tick hook at mod init, so it now covers every tick of every run. Verified from outside
  the game the way an attached client sees it: on a live `…FabricHold`, over RPC only, an armor stand
  summoned at Y=220 falls to the ground and a fuelled furnace goes `Test failed` → `Test passed` on
  `execute if block … minecraft:furnace[lit=true]`, with `:stagewright-junit` green on the same hold
  (40 tests, 0 failures, 5 skipped — the client half, correctly, on a dedicated hold).
- The self-test gained a scene that fails if that call is removed, and it is `required`: a **furnace**
  given fuel and something smeltable, because a hopper — the obvious probe, and the first one written
  — sits behind an eight-tick cooldown, an `ENABLED` blockstate and a container lookup, so "it moved
  nothing" has four causes and the probe cannot say which. A furnace lights on its first tick or
  never.
- Verified across every topology and both third parties, because the bug's whole signature was that
  it hid on some of them: worlddriver dedicated (both loaders), integrated and with-client all GREEN;
  Twilight Forest dedicated and integrated GREEN; **All the Mods 10 GREEN at 30 scenes**, where
  `entitiesLiveInTheArena` had been the standing TIMEOUT and now records `lastTickCount=6`,
  `fellBy=1.15` — the same numbers a lean runtime gets. The new probe reports
  `furnace.ticksToLight=2, hopper.pulled=true` identically on Fabric and NeoForge.
- **A command string can be as loader-specific as a class name.** The probe first read the furnace's
  `BurnTime` NBT and passed on NeoForge while reporting "no such value" on Fabric — NeoForge widens
  furnace burn time to an `int` so a modded fuel can outlast a `short`, vanilla keeps the `short`, and
  `data get` prints a short with its type suffix (`0s`). Everything reachable through `data get`
  carries that hazard, so a scene asserting on NBT should assert on a **blockstate** where one exists:
  `lit` is spelled the same in both runtimes and is what a player would look at. This is the same
  species as `Probe` refusing `net.minecraft.*`, arriving through a string instead of a class name.

### Every results file the verdict reads is now cleared before a run · green in the self-test suite

- `RunDirectory.provision` took a single results-file NAME under the game directory, so it was
  structurally unable to clear the **companion client's** results — those live in the companion's own
  run directory, and the verdict judges them. A companion that starts and dies before writing its
  header left the previous run's file to be judged: a complete, valid, GREEN one.
- Not hypothetical. `fabric/run-stagewright-joining-client/stagewright-client-results.jsonl` was
  found sitting on disk hours stale, holding a header, one PASS and a `done` footer — exactly the
  shape the verdict accepts.
- Signature is now `List<Path>`, and the provision task is fed the same `companionResultsFile`
  property the verdict task reads, so the two cannot disagree about which files a run is judged on.

### A `.js` scene that skips was reported as FAILED · green against a third party

- Rhino wraps any Java exception thrown out of a Java method a script called, so the guard in
  `JsScenes.invoke` — an `instanceof` against the raw throwable — matched neither `SceneFailure` nor
  `SceneSkipped`. A wrapped SceneFailure still reached `ctx.fail` and still reported FAIL, which is
  why this hid for as long as it did. On a SKIP it inverted the framework's central rule: a scene
  file asking for a player on a topology without one was reported **FAILED**, with
  `Wrapped …SceneSkipped: no connected player` as the message. Every scene file in every pack, for
  every absent mod, absent dimension and absent player.
- Found on All the Mods 10 by the scene that claims a quest, which is exactly the scene that has to
  skip on a server. Unwrapping now walks `WrappedException.getWrappedException()` and `getCause()`.
- Also `Equip.attribute(id)`, so a suite can assert what equipment DOES rather than only where it
  went. Twilight Forest: bare 0 → knightmetal 8 armour and 1 toughness → naga 7 → 0 again. Note the
  read has to happen a tick after the set — `LivingEntity` applies an item's modifiers when it
  notices the equipment changed, so reading in the same tick reports 0 for every material and looks
  exactly like a mod whose armour values were wiped.

### Three ways to wire in a capability, not one · green both ways

The SPI below (same day) opened the door for mods. Pointing it at a 452-mod pack showed the gap it
left: a pack author with no adapter had to hardcode a class name in *every* scene, and "write an
adapter" is right for one mod and absurd for a whole class of them — Mekanism, Thermal, Powah and
Industrial Foregoing share no API, but they share a *capability*.

- **`s.mods()`** — the mod list, installed by each loader's entrypoint. The ground floor of every
  conditional scene: `loaded`, `version`, `require` (skips), `any`/`all`, `count`. Not installed is a
  **failure**, never an empty list — an empty list makes every mod look uninstalled, so a pack's
  scenes would all skip citing a mod that is plainly there. That is StageWright's own wiring failing
  while wearing an absent mod's clothes, and it is the seventh instance of that species in this file.
- **Declarative capabilities** — `config/stagewright/capabilities/*.json`, beside the pack's scenes,
  conditioned on any of `mods` / `anyMods` / `classes` / `items` / `blocks`. What it buys is the
  indirection: the class name lives in one file instead of in every scene that reaches for it. A
  descriptor stating **no** condition is rejected at load — it would report itself available in every
  runtime, so scenes gated on it would run against packs without the thing and fail for a reason that
  has nothing to do with the pack.
- **Auto-detection** — StageWright ships descriptors (`mekanism`, `ae2`, `create`, `ars_nouveau`,
  `apotheosis`, `mysticalagriculture`) in `data/stagewright/capabilities.json`. A pack configures
  nothing: the ones it has resolve, the ones it lacks skip with a reason. Each is gated on a **class**
  read out of the mod's own jar rather than on a mod id, because the class existing is exactly the
  condition under which its probe works. One resource file, not a resource directory — enumerating a
  classpath *folder* works from an exploded build and not from a jar, which is the shape of bug that
  is fine on the dev machine and broken for every user.
- **A pack descriptor with a built-in's name REPLACES it** — the opposite of the duplicate-name
  rejection for providers, and deliberately: two mods clashing is an accident, a pack correcting us is
  the only move it has when a fork moves a class.
- **Generic block capabilities on NeoForge** — `itemhandler`, `energy`, `fluids`, with the contracts
  (`BlockInventory`, `Energy`, `Fluids`) in `:stagewright-api` so a common-source scene can hold the
  type, and a Fabric implementation over that platform's storage API would satisfy existing scenes
  unchanged. Written against the *capability*, so one facet covers every tech mod including ones
  written after it. Vanilla containers implement `itemhandler`, which is what lets the mechanism be
  proved with no mod installed and only its reach need a pack.
- **A write through a block capability tries every side.** Found on ATM10, and the symptom names no
  cause: a Mekanism energy cube answered `capacity = 1_600_000` and `canReceive() = true`, and took 0
  of every 1000 offered — identical before ticking and ten ticks later, so the obvious theory (the
  block entity had not initialised) was wrong. A block capability is looked up with a `Direction`, and
  `null` — "no particular side" — usually returns an internal view carrying the machine's real
  numbers, which is why every READ worked, while insertion is governed by the machine's side
  configuration and granted only on the faces configured for input. Writes now walk the no-side view
  and the six faces, stopping at the first that accepts, so nothing is inserted twice. A scene
  asserting that a machine charges should not first have to be a scene about that machine's side
  configuration. Fluids went from taking 0 mB to taking 1000 the moment writes walked the sides.
  Mekanism's energy cube still refuses on all seven handlers, with `blacklistForge = false` in the
  pack's own config — that is one machine's policy rather than a defect in this facet, and the way to
  tell those apart is to assert insertion against two unrelated mods instead of one.
- **`mergeServiceFiles()` in both shadow jars.** `META-INF/services/…CapabilityProvider` now exists in
  two modules, and shadow's default is last-writer-wins per path — without it the jar ships one file
  and every capability in the other reports itself absent, indistinguishable from an uninstalled mod.
- One authored folder, split by extension: `.js` to `scenes/`, `.json` to `capabilities/`, in both the
  CLI and the Gradle plugin. Two flags and two directories would put a build tool's filing habits on
  somebody whose whole premise is not having one.
- Verified from both ends, because either alone proves nothing — always-available and never-available
  each pass one of them. worlddriver (46 mods, both loaders): all six shipped descriptors registered
  and none available, its own `pack:driver` descriptor resolving from a `.json` beside `pack.js`,
  `itemhandler` reading a vanilla chest on NeoForge and skipping with a reason on Fabric. ATM10 (452
  mods in `mods/`, 488 in the loader's list once nested jars are counted): five shipped descriptors
  detected with nothing configured, two pack descriptors resolving, a third overriding the shipped
  `mekanism`, `fluids` filling a Mekanism tank with 1000 mB, and `itemhandler` reading and refusing on
  a Mekanism energy cube's own slots. That cube's ENERGY insert is recorded rather than asserted —
  see above.

### Capability seam: mods and packs can wire in what Minecraft does not have · green both ways

- **Was:** Curios and FTB Quests were hardcoded reflection inside `:stagewright-api`. A third mod
  meant editing StageWright, releasing it, and every consumer bumping a version. A pack author with a
  mod we had never heard of had nothing at all.
- **Now:** `CapabilityProvider`, discovered by `ServiceLoader` exactly as `SceneProvider` is, so a mod
  ships its adapter in its own jar. Scenes reach it as `s.capability("mymod:rituals")` — Java or JS,
  same object, no prelude change and no new verb. Absent is a recorded **skip**, matching
  `SceneContext.player()`: an uninstalled mod is not the pack's defect and must not read as a pass.
- Discovery instantiates each provider inside its own try/catch on `Throwable`, so an adapter that
  cannot load because its mod is absent is recorded with the reason and its neighbours still load.
  That is what lets adapters be written **typed** against their mod's real classes. The two shipped
  ones (`curios`, `ftbquests`) stay reflective only because they ride in the harness jar, which is
  present whether or not those mods are.
- `s.probe(className)` is the hatch for a pack author with `.js` files and no build. It **refuses
  `net.minecraft.*`** — correctness, not caution: a production Fabric jar carries intermediary names,
  so a by-name call there would pass on NeoForge and throw on Fabric, while a mod's own class names
  are never remapped. Non-primitive returns come back wrapped in another `Probe`, so a scene cannot
  end up holding a bare Minecraft object to call a method on.
- Verified from both ends, because either alone proves nothing: worlddriver's suite has **neither**
  mod (registry works, absence skips), ATM10 has **both** (a `.js` file with no Java reaches
  adapters a mod shipped).
- `capabilities()` (available) and `capabilityProviders()` (loaded) are separate calls. Conflating
  them is a silent failure: a runtime where discovery found nothing answers every `hasCapability`
  question identically to one where it found providers whose mods are absent, so a dropped service
  file would look exactly like an uninstalled mod. The first version of the self-test had that hole.

### `installMods` on a topology: how the harness reaches the game · green against a third party

- **Was:** nothing. Under architectury-loom `modLocalRuntime` covers it, and worlddriver — the only
  consumer for a long time — is a loom build, so the hole was invisible.
- **Now:** each topology takes `installMods`, and the plugin's provision step copies those jars into
  the run directory's `mods/` using the same `engine/ModInstall` rules the CLI applies to a modpack
  (sweep what a previous install left, then copy, then record a ledger).
- The reason it must be `mods/` and not the classpath: ModDevGradle has no `modLocalRuntime`, and
  adding the harness to `runtimeClasspath` instead gets it discovered and then claimed as a plain
  game library. FML logs the jar by name, the mod never enters the mod list, and the run boots,
  ticks, writes nothing and reports ENV "the game never armed" over a log with no error in it. That
  cost a 20-minute gate run on the first ModDevGradle consumer.

### PREP waits on progress, not on a tick count · green against a third party

- **Was:** `PREP_BUDGET_TICKS = 200`, a fixed ceiling tuned on vanilla.
- **Now:** PREP gives up when the number of ready arena chunks has **stopped moving** for 200 ticks,
  with a 6000-tick backstop. How long an arena takes to generate is a property of the pack — 100k
  blocks out through fifty structure mods is not vanilla — so a fixed total budget was a statement
  about somebody else's mod list. All the Mods 10 ENV_FAILed on one run at ~10s and passed the next
  at ~9s, landing on whichever scene drew the slow arena, which reads as a different bug every time.
- The ENV_FAIL message now names how many of how many chunks were ready, how long that number had
  stood still, and where — because the old one said only that 200 ticks had passed.

### `Closure.opaque()`: the recipe walk states its own incompleteness · green against a third party

- `Recipe#getIngredients()` is a DEFAULT method returning an empty list, so a modded machine recipe
  answers "no ingredients" rather than refusing to answer. Walking down from ATM10's ATM Star reached
  11 items through 22 recipes with zero leaves and zero unresolvable slots — it had never left the
  star/star-block compression loop and looked entirely healthy doing it.
- Not fixable from outside (there is no second interface to ask), so it is reported: `opaque()` names
  the recipes the walk could not see through, and an empty list is what makes the rest of a closure
  mean anything.

### `Advancements.parentOf` · green in the self-test suite

- Progression is a tree and the tree is the design: which boss opens which tier is stated nowhere
  except in the parent links. A suite that only asks `registered()` stays green through a tier
  reparented onto the wrong predecessor — the mod still completes, and the gate it was supposed to be
  behind is simply open early.

### A menu no longer leaks into the next scene's inventory · green against a third party

- Closing a container returns its contents to the player, and half a menu's slots ARE the player's
  inventory — so a scene that only called `menu().put(0, …)` ended with the item in the player's bag,
  where the next scene inherited it. The arena audit could not see it: it audits the arena, and the
  player is not in it. Found in a Twilight Forest run, where the scene after an uncrafting-table
  scene reported `47=minecraft:dirt` among its menu contents.
- Opening a menu now takes the same inventory snapshot `Items` does, through `Items` so there is one
  rule rather than two that can disagree.

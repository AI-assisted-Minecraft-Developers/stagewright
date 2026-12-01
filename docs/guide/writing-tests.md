# Writing tests

A test runs inside the game named by its scene ([scene file](../reference/scene-file.md)). This guide covers Java tests
first, then the YAML and JavaScript forms, which offer the same things as plain values. The Java API is in
`net.magicterra.stagewright.test` (the `mc_stagewright-api` artifact); its Javadoc is the full reference.

## What a Java test receives

A test class carries `@Scene("<name>")` (several, `@Scene({"mymod", "mymod.integrated"})`, run the class once in each
game) and ordinary JUnit 5 test methods: `@Test`, `@RepeatedTest`, `@ParameterizedTest` and `@TestFactory` with its
`DynamicTest`s all run in the game. StageWright resolves these parameters:

| Parameter | What it is |
|---|---|
| `Game` | The game: WorldDriver's methods, the server thread, waits, soft checks, overrides. Also a constructor parameter. |
| `Plot` | A box of a dimension leased to this test, handed over empty (air, chunks loaded and ticking entities) and put back exactly as it was when the test ends, entities included. Plots never overlap. An entity a mod would not let go of when the plot was emptied or put back is named in a warning in the game's log. |
| `Bot` | A server-side player joined for this test: survival, empty inventory, full health, at the world spawn. It is on the player list like any player, and leaves when the test ends unless the test keeps it for a later one. |
| `Player` | The real client's player. Shared by every test of the run, and keeps what a test leaves on it. |
| `Client` | The real client itself, for WorldDriver's client methods. |

`Player` and `Client` exist only where a client is connected; a test taking them carries `@Requires(CLIENT)`.

Where a client joins a dedicated server, `Client` forwards each method the server's WorldDriver has, as it has it when
a test first asks for a `Client`, to the client over its RPC connection. A mod's own method therefore reaches the
client only if the mod registers it on both sides, in its common setup (`WorldDriver.whenReady(registry -> …)`), not in
client-only code. The player's `ref()` names the client's own player to WorldDriver's client methods, as `self` does.

A plot is a 16-block cube in the overworld unless its parameter says otherwise: `@Plot.Size(32)`, or each axis on its
own, `@Plot.Size(x = 120, y = 16, z = 8)` (up to 256 across and the dimension's height); `@Plot.Centered` puts relative
`(0, 0, 0)` in the middle; `@Plot.In("minecraft:the_nether")` leases it in another dimension. Coordinates passed to a
plot are relative, and `plot.at(x, y, z)` gives the world position. `plot.structure(id, x, y, z)` places a structure
template by id, or from a structure file.

Plots are far from everything else: in a row at z = −200000, with their floor at y = 200 where the dimension's height
allows. That has three consequences. A plot is all air until the test fills it, so whatever should stand on something
needs a floor first (`plot.fill(0, 0, 0, 15, 0, 15, Blocks.STONE)`). A bot joins at the world spawn, not in the plot,
so a test that wants it there moves it (`bot.moveTo(plot.at(1, 1, 1))`), and a bot left unparked high above nothing
falls. And no player is near a plot, which would make the game discard every mob there on its first tick; so a mob
that enters the world inside a leased plot — summoned by a command, spawned by an egg or a spawner — is kept
(made persistent) and never despawns for want of a player.

A bot joins under a made-up name unless its parameter says `@Bot.Name("steve")`. A test can hand its bot on: with
`@Bot.Name("steve") @Bot.Keep` the bot stays when the test ends, parked where it stood with what it had, and a test
that `@DependsOn` this one takes it as `@Bot.Name("steve") @Bot.Kept` — the same player, back on the tick list. A test
that fails or is aborted removes its bot after all, and a kept bot must stand outside the test's plots, which are put
back when the test ends. A kept bot also survives a restart: a test with `@DependsOn(value = …, afterRestart = true)`
that takes it as `@Bot.Kept` gets it where the game before left it, in the same dimension, with its inventory, health
and game mode, because the bot left that game the way a player who disconnects does and its save was kept. Only a bot
that joins fresh is reset to the world spawn with nothing.

## Calling the game

Tests run on a test thread, never the server thread, so every method may block and a test reads as the sequence of
things it does.

- **WorldDriver's methods** through their generated callers, answered on the test thread:
  `game.api(WorldBlockingApi::of).block(new BlockParams(at, false))`. A body is passed to them as `bot.ref()`.
- **StageWright's own questions** — recipes, loot tables, advancements, structures, chunks and the loaded mods, the
  `mc.test.*` methods ([test queries](../design/test-queries.md)) — the same way, through
  `TestQueriesBlockingApi` (`net.magicterra.stagewright.test.methods`), which is already on the test classpath. Each
  takes the question as a record and answers one of several reply records, so a test checks which one it got:

  ```java
  TestQueriesBlockingApi queries = game.api(TestQueriesBlockingApi::of);
  var rolled = assertInstanceOf(LootContracts.Rolled.class,
          queries.loot(new LootContracts.Roll("minecraft:chests/simple_dungeon", 100)));
  assertFalse(rolled.items().isEmpty());
  ```
- **Minecraft itself** on the server thread: `game.onServer(server -> …)` runs the work between two ticks and returns
  its result; `bot.onServer(player -> …)` does the same with the bot's `ServerPlayer`. The work must not call a blocking
  `Game` method. It runs as part of the test, so `game.check` works inside it; an override, `game.afterTest` and
  `game.npc`, which the test has to undo, are refused there. `game.onServerHolds(server -> …)` answers whether a
  condition holds, asked the same way, as a plain `boolean`: `assertTrue(game.onServer(…))` does not compile, because
  JUnit's `assertTrue` also takes a `BooleanSupplier` and the result type cannot be worked out.
- **Time**: `game.ticks(n)` lets `n` server ticks pass. `game.await().within(200).as("the door opens").until(() -> …)`
  checks a condition on the server thread after every tick and fails the test with that description when the budget,
  counted in ticks, runs out. The description says what did not happen, not why. When the answer is in an entity's
  state, such as a mob's brain activity, running behaviours or target, catch the `AssertionError`, read that state
  with `game.onServer`, and fail with both, so the report holds what you would otherwise rerun the scene to find.
  Because the condition runs on the server thread, it must not wait there: a wait for something the server thread
  completes, such as `get()` or `join()` on a future a mod's service finishes in a server task, can never end, and
  the test fails as soon as the condition has kept that thread waiting for two seconds, with the server thread's stack.
  `game.onServer` inside the condition runs its work at once, on that thread. To poll something that takes waiting,
  loop on the test thread: ask with `game.onServer`, then `game.ticks(1)`.
- **Soft checks**: `game.check(holds, "what")` or `game.check(() -> assertEquals(a, b))` keeps a failure and lets the
  test go on; every failed check is reported together when the test ends, and fails it. A check may also be made
  inside the test's `game.onServer` work and its `await` conditions.

```java
@Test
void aBotWalksWhereItIsSent(Game game, Plot plot, Bot bot) {
    plot.fill(0, 0, 0, 11, 0, 2, Blocks.STONE);
    bot.moveTo(plot.at(1, 1, 1));
    game.await().within(40).as("the bot lands").until(() -> bot.<Boolean>onServer(p -> p.onGround()));
    // … start a WorldDriver task with bot.ref(), then:
    BlockPos target = plot.at(10, 1, 1);
    game.await().within(400).as("the bot reaches " + target).until(() -> bot.blockPos().equals(target));
}
```

### Bodies

`Body` is what a `Bot` and the `Player` share: `name()`, `ref()`, `blockPos()`, `dimension()`, `moveTo(feet)` or
`moveTo(dimension, feet)`, `give(item, count)` and `count(item)`, which counts the whole inventory, armour slots and
off hand included, as vanilla's `Inventory.countItem` does. `game.translate(pos, from, to)` maps a position between
dimensions as a portal does, so a test can say where a portal should have put a body.

A bot is a real player on the server: it has an inventory, hunger, effects, advancements and quest progress, opens
menus, and mods see it as they see any player. So a test of server-side player state — a quest completing, an
advancement granted, an item crafted into the inventory, a menu's slots — takes a `Bot` and runs on every topology,
the dedicated server included; it needs no `@Requires(CLIENT)`. Only what exists on the client — a screen, a key
binding, rendering, the client half of a mod — needs the real client's `Player` or `Client`.

A bot is hurt and dies as any player does, as Carpet's fake player is: it drops what it carries, takes knockback, and
stays dead, on the player list, until `bot.respawn()` (`bot.respawn()` in a script too) brings it back at its respawn
point; the handle drives the player that replaces it. Game mode and `getAbilities().invulnerable` make it
invulnerable, as they do any player. Two things vanilla does to every player are easy to mistake for a failure: for 60
ticks after it joins, and after each respawn, it takes no damage, and a parked bot counts those ticks only as it is
ticked, so a test that hurts it right away should tick or step it 61 times first; and on
`peaceful` the damage a mob deals is scaled to nothing.

`bot.disconnect()` and `bot.reconnect()` are a client losing its connection and coming back, for what a mod saves when
a player leaves and loads when one joins. The first closes the bot's connection and returns once the server has taken
it off the player list, through the same path as for a client, so each loader's logout event has fired and the player
is saved. The second joins it again under its name: the same UUID, from that save, where it left and with what it had,
the login event fired, and nothing reset, as a bot joining for a test is. Between the two the handle has no player to
ask about. A kept bot must be connected when its test ends.

```java
@Test
void theBalanceSurvivesARelog(Game game, @Bot.Name("payer") Bot bot) {
    bot.give(Items.EMERALD, 3);
    bot.disconnect(); // PlayerLoggedOut, saved
    bot.reconnect();  // PlayerLoggedIn, the same player
    assertEquals(3, bot.count(Items.EMERALD));
}
```

A bot has no client, so it gets no mod's packets. To test what reaches a real client when it joins, use the `Client`
parameter: `client.disconnect()` and `client.reconnect()` (`t.client().disconnect()` in a script). The first leaves
the server the way the pause menu's Disconnect does, and returns once the server has taken the player off its list.
The second joins the same server again under the same account, and returns once the client is in the world, past the
loading screen. That makes it possible to change something on the server while the client is away and then check
what it was sent on joining:

```java
@Test
@Requires({Requires.Capability.CLIENT, Requires.Capability.DEDICATED_SERVER})
void theSyncReachesAJoiningClient(Game game, Client client) {
    client.disconnect();
    game.runOnServer(server -> ShopPrices.set(server, "emerald", 7)); // sent to each player at login
    client.reconnect();
    // read it back on the client, e.g. through client.api(...)
}
```

This works only where a client joins a dedicated server (`dedicatedServerWithClient`). On an integrated server the
client hosts the game, so leaving would stop it, and both methods throw. A test that ends with the client still
disconnected has it reconnected before it gives up its locks. A script test that uses the client therefore needs
`locks: ['client']`, as below: without the lock, it can run while another test has the client off the server.

`bot.messages()` is what the server said to the bot since it last joined, oldest first: each chat line, system message
and action bar text its client would have shown, from `sendSystemMessage`, `displayClientMessage`, a command's
feedback or another player's chat, each with its `kind` (`CHAT`, `SYSTEM`, `ACTION_BAR`). `key()` is the translation key
of the line's first translatable part, the line itself first, so a test can tell which refusal a player was shown
without depending on the language; a command's `sendFailure`, which wraps the message in an empty red component,
gives the message's key.
`bot.clearMessages()` forgets the lines so far. The last 256 are kept, a respawn keeps them and a reconnect starts
afresh. Other tests in the same game broadcast too, so a test running beside others looks for its own lines rather than
counting all of them.

```java
bot.clearMessages();
bot.runOnServer(p -> MyMod.createGroup(p, "taken"));
assertEquals(Optional.of("mymod.error.name_taken"), bot.messages().getLast().key());
```

`bot.payloads(MyPayload.class)` is the custom payloads of that type mods sent the bot since it last connected, in the
order sent. That window includes the configuration phase before the join. Each one is the object the mod sent: nothing
encodes a payload for a bot, so a test reads its fields directly, and a mod that changes the object after sending
changes what the test reads. `bot.clearPayloads()` forgets them. The last 256 on each channel (the payload's `type()`)
are kept, so a mod that sends on one every tick does not push out another; a respawn keeps them and a reconnect starts
afresh. A bot negotiates no channel, so a mod that checks first whether the player has its channel (NeoForge's
`hasChannel`, Fabric's `ServerPlayNetworking.canSend`) sends a bot nothing; a mod that just sends reaches it on either
loader. Script tests do not have it.

```java
bot.clearPayloads();
bot.runOnServer(p -> MyMod.promote(p, Rank.OFFICER));
assertEquals(Rank.OFFICER, bot.payloads(SnapshotUpdate.class).getLast().rank());
```

`game.npc(EntityType.PIGLIN, feet)` spawns a mob and hands it to WorldDriver as a body, `mob:<name>`, for the rest of the
test. While WorldDriver drives it, the mob's own AI is off.

An unparked bot is updated once every server tick, by its driver or, with no task, by the server as any player is: it
heals, starves, burns and falls with nothing driving it. A bot and a mob can be ticked by hand. `park()` takes the body
off the server's tick list, and a bot off the server's update too (or `@Bot.Parked` joins a bot already parked); then
`tick(n)` runs whole ticks of that body alone, `tickUntilIdle(max)` runs until its task ends,
`step(n)` runs only its physics, `think()` only its decision, and `press(k -> k.move(0, 1).jump(true))` holds keys
until a later press changes them. `unpark()`, or starting a task on it, puts it back on the list. A parked mob is still
moved by the world: it falls, is pushed and keeps its momentum.

### Changing shared state

Tests in a game run concurrently by default, classes and methods alike. What two tests share is declared the JUnit way:

- A game rule, the time, the weather or the tick rate is changed with `game.override(rule, value)`,
  `overrideTime`, `overrideWeather` or `overrideTickRate`, which is undone when the test ends and is refused unless
  the test holds the matching lock read-write: `@ResourceLock(Locks.WORLD_RULES)`, `Locks.WORLD_CLOCK`,
  `Locks.WEATHER`, `Locks.TICK_RATE`. `Locks.player(name)` names one player.
- The game has one client, and one player on it. A test method that takes a `Client` or a `Player` parameter
  holds `Locks.CLIENT` without saying so, so two such tests never run at once and close each other's screens. A
  script test that calls `t.client()` or `t.player()` adds `locks: ['client']` itself: a script can't be read for it
  ahead, so StageWright only logs a warning, once per test, when one runs without the lock beside others.
- `game.freezeTicks()` freezes the world for the rest of the test, as `/tick freeze` does, and needs
  `Locks.TICK_RATE`; it thaws when the test ends, whether it passed or not. While it is frozen, `game.ticks(n)` moves
  the world on by exactly `n` ticks instead of waiting for them, and `game.await()` moves it on one tick at a time until
  its condition holds, so a test can watch the world tick by tick.
- `@Isolated` on a class runs it with the game to itself; `@Execution(ExecutionMode.SAME_THREAD)` keeps a class's own
  methods one at a time. A `junit-platform.properties` on the game's class path, or a `-D` system property of the
  game, changes the defaults: `junit.jupiter.execution.parallel.enabled=false` runs every test one at a time.
- Anything else a test changes, it undoes with `game.afterTest(server -> …)`, which runs when the test ends, passed or
  not.

### Speeding up a test that waits on the game

A test that spends its time waiting for game ticks — a crop to grow, a furnace to smelt, a spell's cooldown to run
out — runs much faster under `game.overrideTickRate(1000)` (`t.overrideTickRate(1000)` in a script). The server
then runs its ticks as fast as it can rather than 20 a second. One consumer cut such a test from 228 seconds to 24.
Three things to know before you reach for it:

- Waits are counted in ticks, so `game.await(…).within(200)` and `t.waitUntil(fn, {within: 200})` still allow 200
  ticks, but at 1000 ticks a second that is a fifth of a second of wall clock.
- It does not suit a test that waits on work the game does off its tick: chunks being generated or loaded, the world
  being saved, a client catching up. That work does not speed up, so the tick budget runs out before it finishes.
- The tick rate is the whole server's. It needs `@ResourceLock(Locks.TICK_RATE)`, which keeps it from running beside
  another test that holds that lock. A test that must run at the normal rate takes the lock read-only,
  `@ResourceLock(value = Locks.TICK_RATE, mode = ResourceAccessMode.READ)`, and is then never run during the speed-up.

### Order, restarts and known failures

- `@DependsOn("otherTest")` runs a test after the named ones, on the world they leave; if one of them did not pass,
  this test is aborted rather than failed. `in = OtherClass.class` names another class, and
  `scripts = "stagewright/tests/setup.js#builds the base"` a script test.
- `@DependsOn(value = …, afterRestart = true)` runs the test after the game has stopped and started again on the same
  world. Values cross the restart in `game.store()`:

  ```java
  @Test
  void recordsTheMarker(Game game) {
      game.store().put("marker", "placed");
  }

  @Test
  @DependsOn(value = "recordsTheMarker", afterRestart = true)
  void readsItAfterTheRestart(Game game) {
      assertEquals("placed", game.store().get("marker"));
  }
  ```

  The store is one set of values per scene, shared by all its tests, Java and scripts alike: `t.store.put(key,
  value)` and `t.store.get(key)` in JavaScript, the `store.put` and `store.get` steps in YAML. A value is plain (a
  string, number, boolean, list or map) or a record Gson can write. Every `put` is written straight away to
  `stagewright/store.json` in the scene's directory (`<game directory>/stagewright/runs/<scene>/`), so it is
  there after a restart, and after a crash. The file is
  deleted before the scene's first game starts, so every run of a scene begins with an empty store; it is not
  deleted at the end, so after a run it holds what the tests put, which makes it a place to leave measurements for a
  program that reads them afterwards. Bots a test keeps with `@Bot.Keep` cross a restart too, without the store (see
  [Bodies](#bodies)).

- `world = "name"` beside `afterRestart` starts the game again on another save instead: a name the scene has not run
  on yet is a new world, made as the scene file declares its world, or from `worldFrom = "worlds/old.zip"` (a save
  under `stagewright/` on the test class path, as the scene file's `world.from`). Each world stays as its last round
  left it, so a later round can go back to one; the scene's own world is `DependsOn.FIRST_WORLD`, `"first"`. Tests of one
  round must agree on its world: two naming different ones, or one naming another world than the round before's
  while a test after the same restart names none, fail the run before any test starts. In a script or YAML test these are the `world` and `worldFrom`
  options.

  ```java
  @Test
  @DependsOn(value = "entersTheRetreat", afterRestart = true, world = "second")
  void shakesTheBellOnANewWorld(Game game, Player player) { … }

  @Test
  @DependsOn(value = "shakesTheBellOnANewWorld", afterRestart = true, world = DependsOn.FIRST_WORLD)
  void theFirstWorldStillHasItsRetreat(Game game, Player player) { … }
  ```

- `game.quitNow()` ends the game as soon as the calling test returns, as a player saving and quitting does, with
  whatever the world is in the middle of. The tests of the round that have not started run in the next game, on the
  world as it was saved, and each later round one game after that: a test restarting after the one that quit sees
  what those tests left in the world, plots put back but anything else they changed kept. Call it from a class marked `@Isolated`, since a test running beside it holds
  the game until it ends. It is for Java tests: script tests running beside them are not stopped. A restart is a new
  game process, so leaving a world this way does not test what one client keeps from one world to the next.

- `game.crashNow()` is the same with nothing saved, for what a mod keeps when the server dies: the server stops at the
  end of the tick under way and writes nothing more, no autosave, chunk or player data, a kept bot's included, and the
  game process ends as a killed one does. The next round begins on the save with only what had reached the disk. The
  call returns once the server has stopped, and nothing after it may touch the game: a `game` call fails, a WorldDriver
  call waits until the process ends. The same `@Isolated` class, in a scene with no script tests in that round.

  ```java
  @Test
  void paysAndCrashes(Game game, @Bot.Name("payer") @Bot.Keep Bot bot) {
      game.onServer(s -> s.saveEverything(true, true, true)); // what the next round finds
      bot.give(Items.EMERALD, 2); // lost with the crash
      game.crashNow();
  }

  @Test
  @DependsOn(value = "paysAndCrashes", afterRestart = true)
  void theLedgerMatchesThePurse(Game game, @Bot.Name("payer") @Bot.Kept Bot bot) { … }
  ```

- On `integratedServer`, `game.leaveWorld()` and `game.openWorld(name)` do that inside one client: the first saves and
  quits to the title screen and returns once the world's server has stopped; the second opens the save `name`
  (`DependsOn.FIRST_WORLD` for the scene's own, a new world, made as the scene declares its world, for a name with no
  save) and returns once the player is in it. `openWorld` leaves the current world first when one is open. The test
  goes on in the same thread, and `game` is the new world's server from then on; between the two calls nothing that
  needs a server answers. When the test ends, after its overrides are undone, the world it started on is opened again,
  so the tests after it run where they expect. Nothing else may run meanwhile: put it in a class marked `@Isolated`,
  without plots or bots, which belong to one world. A dedicated server refuses both, since its world is its process.

  ```java
  @Isolated // on the class: JUnit takes it nowhere else
  @Requires(INTEGRATED_SERVER)
  class SwitchingSavesTest {
    @Test
    void retreatsAfterSwitchingSaves(Game game, Player player) {
        // … enter the retreat on the scene's world
        game.leaveWorld();
        game.openWorld("second");
        // … shake the bell in the new world; the client kept whatever it kept from the first
    }
  }
  ```

- `@Requires(CLIENT)`, `@Requires(DEDICATED_SERVER)`, `@Requires(INTEGRATED_SERVER)` or `@Requires(mods = "id")` runs
  the test only in a game that has it; elsewhere it is reported as disabled. A test that no scene it names can run
  fails the run, since it would otherwise never run and never fail.
- Jupiter's own conditions apply too, judged in the game. A scene whose every test is disabled by `@Disabled`,
  `@EnabledIfEnvironmentVariable` or `@DisabledIfEnvironmentVariable`, on the class or on each method, starts no game
  at all: its tests are reported as skipped with their reasons. An environment condition is judged with the
  environment the game would get, this run's plus the topology's `environment`. Any other condition, a system
  property or one of your own, is judged in the game only, so a scene holding such a test still starts.
- `@KnownIssue("why")` keeps a failing test running: its failure is reported as aborted with the reason, and its
  passing as a failure, so the annotation is removed once the issue is fixed.

### Measuring performance

`game.perf(Perf.phases().phase("baseline", () -> {}).phase("loaded", () -> build(game)))` runs each phase's setup,
waits, and reports each phase's median window: ticks per second, tick intervals (mean and 99th percentile), retained
heap, CPU, and, on an integrated server, the client's frame rate. Compare a phase with the baseline taken in the same
run (`tpsDropVs`, `heapGrowthVs`, `cpuGrowthVs`, `fpsDropVs`), never with a constant.

A time measured in one test depends on what ran before it in the same game, since the JIT compiles the code an
earlier test warmed up: one consumer's measurement fell from 6.2 ms to 0.7 ms when a heavier test ran first. Before
comparing a time with a threshold, warm the code up in the test itself, or fix the order with `@DependsOn`. Counts
are not affected.

A window's CPU is `cpu()` (it was `cpuLoad` in the old scene API): the process's CPU time over the window's wall time,
counted in cores, so 1.0 is one core busy the whole time and the same work reads the same on any machine. It is NaN
where the JVM does not report it. A script's `t.perf({phases: [{name, run}], warmup, sample, repeat})` answers each
phase by name with the same values as plain numbers — `tps`, `msptMean`, `msptP99`, `heapMib`, `cpu`, `fps` with a
client — and, for every phase after the first, `tpsDrop`, `heapGrowthMib`, `cpuGrowth` and `fpsDrop` against it.

## Script tests

YAML and JavaScript tests live under `stagewright/tests/` (in a Gradle project, `src/testmod/resources/stagewright/tests/`;
in a pack, `<server-dir>/stagewright/tests/`). They need no build, and they run beside the Java tests of the same
scene.

The test report lists a script test under its file's path from the test root, as if that were its class, and Gradle's
`--tests` matches it the same way: `--tests 'stagewright/tests/validation/42_combat.js'` runs that file's tests,
`--tests 'stagewright/tests/validation/42_combat.js.42_combat'` the one named `42_combat`, `--tests '*42_combat*'` any
file or test with that in its name, and `--tests '*JupiterBodyTest'` no script test at all. The game still runs every
test of a file it is given; only the selected ones are reported.

### JavaScript

A file registers tests at its top level; the registration must not touch the game, because the test engine reads the
file outside it to find the tests:

```javascript
test('name', { scene: 'mymod', requires: 'client', locks: ['weather'] }, (t) => { … });
```

The options are `scene` — one scene's name, or a list of them (`scene: ['mymod', 'mymod.integrated']`) to run the
test once in each, as `@Scene({…})` does for a class — `requires` (`client`, `dedicatedServer`, `integratedServer` or `mod:<id>`), `dependsOn` (a
test in the same file, `file.js#name`, or a Java test as `com.example.SomeTest#method`), `afterRestart`, `knownIssue`,
`locks` (the `Locks` names without `stagewright.`: `worldRules`, `worldClock`, `weather`, `tickRate`, `client`, `player:<name>`)
and `isolated`.

`t` offers `call(method, params)` for any WorldDriver method, `wait(ticks)`, `waitUntil(fn, {within, as})`,
`settle(fn, {ticks, within})`, `expect(value)` (`equals`, `contains`, `isEmpty`, `gt`, `lt`, `atLeast`, `atMost`),
`check`, `record(name, value)`, `step(name, args)`, `perf`, `store`, `afterTest(fn)`, the handles `plot({size, x, y, z, centered,
dimension})`, `bot()` or `bot({name, parked, keep, kept})`, `player()`, `npc(type, pos)`, `client()`, `capability(name)`,
`translate(pos, from, to)`, `onServer(fn)`, the overrides `override`, `overrideTime`, `overrideWeather`,
`overrideTickRate`, and `freezeTicks()`, after which `t.wait(n)` moves the frozen world on by exactly `n` ticks (as
`game.freezeTicks` does in Java; it needs `locks: ['tickRate']`). Positions are `{x, y, z}`; blocks and items are ids. The script also has WorldDriver's own
`Driver.*`.

`t.bot({name: 'steve', keep: true})` keeps the bot for a later test, and `t.bot({name: 'steve', kept: true})` in a test
that `dependsOn` the keeper takes it, as `@Bot.Keep` and `@Bot.Kept` do in Java — after a restart too
(`afterRestart: true`), where the bot comes back where the game before left it, with what it had. `parked: true` joins
or takes the bot parked.

A body's `name` and `uuid` are read from the server: the name in the game, which for `t.bot('alice')` is `alice`, and
the UUID an offline server gives that name, so the same name is the same player on every server. `bot.disconnect()`
logs the bot out the vanilla way, saving its player data and firing the logout events, and `bot.reconnect()` logs it
back in, reading that data back and firing the login events. `bot.messages()` is what the server has said to it, as
`[{text, kind, key}]`, the key `null` for a line that is not translatable, and `bot.clearMessages()` forgets them.

#### A second server: `t.peer(name)`

A scene that declares a peer under [`peers`](../reference/scene-file.md#peers) runs a second dedicated server beside
its game, with the same mods and a world and directory of its own. Its tests still run in the game; `t.peer('b')`
reaches the peer from there. What runs on the peer is a step: the peer loads the scene's script files too, ignoring
their tests and keeping the steps they register, so a file declares at its top level what the peer is to do, and a
test calls it by name. The step gets the peer's own `t` — `bot`, `plot`, `capability`, `onServer`, `call`, `wait` and
the rest — and its `args`:

```javascript
step('claim', (t, args) => {
  const bot = t.bot(args.name);              // on the peer
  return { got: bot.count('minecraft:diamond') };
});
step('credited', (t, args) => t.capability('mms:hub').balance(args.uuid) >= args.amount);

test('a listing on the game is bought on the peer', { scene: 'mypack.twoServers' }, (t) => {
  const seller = t.bot('alice');             // on the game
  // … list something, check it …
  seller.disconnect();
  const b = t.peer('b');
  const r = b.step('claim', { name: 'alice' });
  b.waitUntil('credited', { uuid: seller.uuid, amount: 5 }, { within: 200, as: 'b sees the credit' });
  const buyer = b.bot('bob');                // a handle whose methods run on the peer
  buyer.give('minecraft:emerald', 3);
  b.call('mc.world.block', { pos: b.plot({ size: 4 }).at(0, 0, 0) });
});
```

`t.peer(name)` answers the peer's `t`: `step(name, args)`, `waitUntil(step, args, {within, as})` with a step as the
condition, and the handles — `bot`, `plot`, `player`, `npc`, `capability`, `capabilities` — whose methods each run on
the peer. What takes a function there (`onServer`, `settle`, `afterTest`, `perf`) is left out, since a function cannot
be sent; use it inside a step. Arguments and answers go as JSON, so a step reads only its `args` and the file's
top-level constants, never the test's own variables, and passing a function fails at once saying so. What a test
leased on the peer is given back when the test ends. A step that throws fails the call in the game with the peer's
message, its stack and where the peer logs; an assertion is still an assertion there, and anything else can be caught.
The peer has its own player data: a bot that logs out of the game and joins the peer by the same name is the same UUID
there, with whatever the peer saved for it. Nothing stops one name being online on both at once. The first
`t.peer(name)` of a run waits for the peer to come up, up to fifteen minutes. The game reaches a peer, as it does a
joined client, on the RPC port its WorldDriver writes in its directory, sending the token WorldDriver writes beside it,
`worlddriver.token`, where there is one.

A script runs on a test thread, so two `t.call`s may land in different ticks. `t.onServer(fn)` runs `fn` on the server
thread as one task and answers what it returns; the `t.call`, `t.step` and `t.check` it makes run there and then, all
in the same tick, with nothing else in between:

```javascript
const kinds = t.onServer(() => {
  t.call('mc.action.runCommand', { cmd: `setblock ${a.x} ${a.y} ${a.z} minecraft:stone` });
  t.call('mc.action.runCommand', { cmd: `setblock ${b.x} ${b.y} ${b.z} minecraft:stone` });
  return [t.call('mc.world.block', { pos: a }).type, t.call('mc.world.block', { pos: b }).type];
});
```

What waits for the server cannot run inside it — `t.wait`, `t.waitUntil`, `t.settle`, `t.plot`, `t.bot`, `t.perf` —
and is refused with a message saying so, as are a WorldDriver method that waits and the overrides.

What the game has, a script asks without leaving it: `t.capabilities()` answers `has(name)`, `registered()` and
`available()`, as `game.capabilities()` does in Java, without aborting the test; `t.hasClass(name)` says whether a class
by that name loads, which is a cheap way to tell whether a mod's code is there; and the `mc.test.*` queries
([test queries](../design/test-queries.md)) list the loaded mods (`mc.test.mods`), loot tables, advancements and
structures, and count recipes, through `t.call`.

A script can also reach Java directly: `Java.type(name)` (or `Java.loadClass(name)`, the name the KubeJS-style scripts
used) answers the class by its binary name, with its static members and constructors as the script engine exposes
them, and a Java object a step or a call hands out is used as itself. A name that loads nothing throws an error the
script can catch, which is what `t.hasClass` answers without throwing. Class names are the ones the running game has:
a Minecraft class reads as its Mojang name on NeoForge and in a development run, and as `net.minecraft.class_NNNN` on a
Fabric game outside development. A script runs on its own thread, so game state is read or changed through `Java`
only inside `t.onServer(fn)`:

```javascript
const Math = Java.type('java.lang.Math');
t.expect(Math.max(1, 2)).equals(2);
```

What `t.call` and the handles (`t.plot`, `t.bot`, `t.player`, `t.npc`, `t.client` and their methods) refuse can be
caught, so a test can check that something is refused, and carry on:

```javascript
try {
  t.call('mc.action.runCommand', { cmd: 'op somebody' });
  t.check(false, 'the command should have been refused');
} catch (e) {
  t.expect(e.message).contains('permission');   // e.type is the Java class, e.code WorldDriver's error code
}
```

A refusal nobody catches fails the test, as before. A failed `t.expect` and a `t.waitUntil` or `t.settle` that runs
out of ticks cannot be caught, so a test cannot swallow its own failure.

`t.record(name, value)` keeps a value beside the test's result: a string as it is, an empty one included, anything
else as JSON. A Java test does the same with JUnit's `TestReporter`. Each value is a line in the game's log
(`record <file>#<test>: <name> = <value>`), and the engine reports it as the test's report entry, which an IDE shows,
and prints it as a line of output, which is where Gradle's test report has it (in the output of whichever test was
running then; the line names the scene and the test it belongs to). The command-line runner's JUnit XML lists each as
a `<property>` of the test's `<testcase>`.

What a script changes outside what it leased, it undoes with `t.afterTest(fn)`, as a Java test does with
`game.afterTest`: `fn` runs when the test ends, passed or not, before its plots and bots are given back, so it may
still use them. Several run last first; one that throws fails the test, and the others still run.

```javascript
t.call('mc.action.runCommand', { cmd: 'gamerule fire_spread_radius_around_player 0' });
t.afterTest(() => t.call('mc.action.runCommand', { cmd: 'gamerule fire_spread_radius_around_player 128' }));
```

### YAML

A file has an optional `scene` for all its tests and a `tests` list. A test takes the same options as a script, plus
`plot: {size}`, and either `steps` or `given` / `when` / `then`. `scene`, on the file or on one test (which then
replaces the file's), is a name or a list of names, `scene: [mymod, mymod.integrated]`, and the test runs once in each.
A step is one of:

- `call: <method>` with `params`;
- `wait: <ticks>`, `waitUntil:` or `settle:` a `{call, params, expect}` condition, with `within` and `ticks`;
- a built-in step: `place: {at, block, as}`, `insert: {into, items}`, `container: {of, …}`, `chunk.unload`,
  `chunk.reload`, `store.put`, `store.get`;
- a step a JavaScript file registered with `step(name, fn)`, or a Java method annotated `@Step("name")`, as
  `name: args`;
- `java: {class, method}` with `params`, calling a public static method;
- `perf: {phases, warmup, sample, repeat}`.

Any step may carry `expect` (operators such as `equals`, `contains`, `gt`, `anyOf`, or field paths such as
`light.sky: {atLeast: 0}`), `check` in the same form, which keeps going after a failure, and `save: name`, read later as
`${name}` or `${name.field}`. The leased plot is `${plot}`. There is no expression language.

The [test engine's design](../design/test-engine.md#script-tests) has the details of both forms: how steps are found,
how `knownIssues` takes known failures out of a result, and what each built-in step accepts.

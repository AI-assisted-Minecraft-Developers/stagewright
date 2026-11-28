package net.magicterra.stagewright.gradle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import net.magicterra.stagewright.engine.json.JsonObject;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code stagewright { tests { ... } }}: the launch specs the test engine reads, and the Test task. */
class TestSuiteLaunchSpecsTest {

    @TempDir
    Path dir;

    private void consumer(String suiteBody) throws Exception {
        Files.writeString(dir.resolve("settings.gradle"), "rootProject.name = 'consumer'\n");
        Files.writeString(dir.resolve("build.gradle"), """
                plugins {
                    id 'java'
                    id 'net.magicterra.stagewright'
                }

                tasks.register('runServer', JavaExec) {
                    classpath = files('server.jar')
                    mainClass = 'Server'
                    args = ['--nogui', '--port', '25601']
                    jvmArgs '-Dserver.flag=1'
                    environment 'STAGEWRIGHT_SET_BY_THE_RUN', 'yes'
                    workingDir = file('run-server')
                }
                tasks.register('runClient', JavaExec) {
                    classpath = files('client.jar')
                    mainClass = 'Client'
                    args = ['--join']
                    workingDir = file('run-client')
                }
                stagewright {
                    topologies { withClient {
                        runTask = 'runServer'
                        companionRunTask = 'runClient'
                        gameDirectory = file('run-server')
                        timeoutMinutes = 7
                        leaks = 'report'
                    } }
                    tests { fabric {
                %s
                    } }
                }
                tasks.register('inspect') {
                    doLast {
                        println 'LAUNCHES=' + tasks.named('stagewrightTestFabric').get().systemProperties['stagewright.launches']
                    }
                }
                """.formatted(suiteBody));
    }

    private GradleRunner runner(String... args) {
        return GradleRunner.create()
                .withProjectDir(dir.toFile())
                .withPluginClasspath()
                .withArguments(args);
    }

    @Test
    void launchSpecsAreWrittenForEachMappedTopology() throws Exception {
        consumer("classes.from(files('classes'))\n" + "topologies.put('dedicatedServerWithClient', 'withClient')");

        runner("stagewrightLaunchSpecsFabric").build();

        Path file = dir.resolve("build/stagewright/launches/fabric/dedicatedServerWithClient.json");
        assertTrue(Files.exists(file), "the spec is named for the scene-facing topology");
        JsonObject json = JsonObject.readFrom(Files.readString(file));
        assertEquals("dedicatedServerWithClient", json.getString("topology", null));
        assertEquals(dir.resolve("run-server").toString(), json.getString("gameDirectory", null));
        assertTrue(json.getBoolean("cleanWorld", false));
        assertEquals(7, json.getInt("timeoutMinutes", 0));
        assertEquals(5, json.getInt("stallMinutes", 0));
        assertEquals("report", json.getString("leaks", null));

        JsonObject primary = json.get("primary").asObject();
        assertEquals("Server", primary.getString("mainClass", null));
        assertEquals("[\"--nogui\",\"--port\",\"25601\"]", primary.get("args").toString());
        assertEquals(dir.resolve("run-server").toString(), primary.getString("workingDirectory", null));
        String jvmArgs = primary.get("jvmArgs").toString();
        assertTrue(jvmArgs.contains("-Dserver.flag=1"), jvmArgs);
        Path argFile = dir.resolve(
                "build/stagewright/launch/stagewrightLaunchFabricDedicatedServerWithClientPrimary.classpath");
        assertTrue(jvmArgs.contains("@" + argFile), "the classpath arrives as an argument file in jvmArgs: " + jvmArgs);
        assertTrue(Files.readString(argFile).contains("server.jar"));

        JsonObject companion = json.get("companion").asObject();
        assertEquals("Client", companion.getString("mainClass", null));
        assertEquals("[\"--join\"]", companion.get("args").toString());
        assertEquals(dir.resolve("run-client").toString(), companion.getString("workingDirectory", null));
    }

    @Test
    void aLoomRunGetsItsOwnClasspathNotTheOneAnEarlierRunLeftInItsArgumentFile() throws Exception {
        Files.writeString(dir.resolve("settings.gradle"), "rootProject.name = 'consumer'\n");
        // Loom 1.19's shape: an absolute run directory, and a classpath argument file written only as the task runs.
        Files.writeString(dir.resolve("build.gradle"), """
                plugins {
                    id 'java'
                    id 'net.magicterra.stagewright'
                }

                abstract class LoomLikeRun extends JavaExec {
                    @Internal abstract DirectoryProperty getInternalRunDir()
                    @Internal abstract MapProperty<String, Object> getInternalEnvironmentVars()
                    @Internal abstract Property<String> getProjectDir()
                    @Internal abstract Property<Boolean> getUseArgFile()
                    @Internal abstract Property<String> getArgFilePath()
                }

                def argFile = file('build/loom-cache/argFiles/runServer')
                tasks.register('runServer', LoomLikeRun) {
                    classpath = files('server.jar')
                    mainClass = 'Server'
                    internalRunDir = file('run-server')
                    projectDir = project.projectDir.absolutePath
                    useArgFile = true
                    argFilePath = argFile.absolutePath
                    jvmArgs '@' + argFile.absolutePath
                }
                stagewright {
                    topologies { dedicated { runTask = 'runServer' } }
                    tests { fabric {
                        classes.from(files('classes'))
                        topologies.put('dedicatedServer', 'dedicated')
                    } }
                }
                """);
        Path stale = dir.resolve("build/loom-cache/argFiles/runServer");
        Files.createDirectories(stale.getParent());
        Files.writeString(stale, "-classpath\nstale.jar");

        runner("stagewrightLaunchSpecsFabric").build();

        JsonObject primary = JsonObject.readFrom(
                        Files.readString(dir.resolve("build/stagewright/launches/fabric/dedicatedServer.json")))
                .get("primary")
                .asObject();
        assertEquals(dir.resolve("run-server").toString(), primary.getString("workingDirectory", null));
        String jvmArgs = primary.get("jvmArgs").toString();
        assertFalse(jvmArgs.contains(stale.toString()), "the leftover argument file is not read: " + jvmArgs);
        Path own = dir.resolve("build/stagewright/launch/stagewrightLaunchFabricDedicatedServerPrimary.classpath");
        assertTrue(jvmArgs.contains("@" + own), jvmArgs);
        assertTrue(Files.readString(own).contains("server.jar"), Files.readString(own));
    }

    @Test
    void theJvmArgsPropertyReachesThePrimaryAndTheCompanionAfterTheirOwnArguments() throws Exception {
        consumer("classes.from(files('classes'))\n" + "topologies.put('dedicatedServerWithClient', 'withClient')");

        runner(
                        "stagewrightLaunchSpecsFabric",
                        "--configuration-cache",
                        "-Pstagewright.jvmArgs= -Dextra.one=1 \t -Xmx3g  -Dserver.flag=2 ")
                .build();

        JsonObject json = JsonObject.readFrom(
                Files.readString(dir.resolve("build/stagewright/launches/fabric/dedicatedServerWithClient.json")));
        for (String game : new String[] {"primary", "companion"}) {
            java.util.List<String> jvmArgs = json.get(game).asObject().get("jvmArgs").asArray().values().stream()
                    .map(v -> v.asString())
                    .toList();
            assertEquals(
                    java.util.List.of("-Dextra.one=1", "-Xmx3g", "-Dserver.flag=2"),
                    jvmArgs.subList(jvmArgs.size() - 3, jvmArgs.size()),
                    game + ": " + jvmArgs);
        }
        java.util.List<String> primary = json.get("primary").asObject().get("jvmArgs").asArray().values().stream()
                .map(v -> v.asString())
                .toList();
        assertTrue(
                primary.indexOf("-Dserver.flag=1") < primary.indexOf("-Dserver.flag=2"),
                "the run's own argument comes first, so the property's wins: " + primary);
    }

    @Test
    void aVariableAnEarlierInvocationHadIsNotCarriedIntoOneWithoutIt() throws Exception {
        consumer("classes.from(files('classes'))\n" + "topologies.put('dedicatedServerWithClient', 'withClient')");
        java.util.Map<String, String> with = new java.util.HashMap<>(System.getenv());
        with.put("STAGEWRIGHT_EARLIER_ONLY", "/tmp/hold");
        Path file = dir.resolve("build/stagewright/launches/fabric/dedicatedServerWithClient.json");

        runner("stagewrightLaunchSpecsFabric", "--configuration-cache")
                .withEnvironment(with)
                .build();
        // Inherited, so the game gets it from the test worker; only what the run itself sets is written.
        assertFalse(Files.readString(file).contains("STAGEWRIGHT_EARLIER_ONLY"), Files.readString(file));

        runner("stagewrightLaunchSpecsFabric", "--configuration-cache")
                .withEnvironment(System.getenv())
                .build();
        JsonObject environment = JsonObject.readFrom(Files.readString(file))
                .get("primary")
                .asObject()
                .get("environment")
                .asObject();
        assertEquals(null, environment.getString("STAGEWRIGHT_EARLIER_ONLY", null), environment.toString());
        assertEquals("yes", environment.getString("STAGEWRIGHT_SET_BY_THE_RUN", null), environment.toString());
    }

    @Test
    void withoutTheJvmArgsPropertyTheLaunchCarriesOnlyTheRunsArguments() throws Exception {
        consumer("classes.from(files('classes'))\n" + "topologies.put('dedicatedServerWithClient', 'withClient')");

        // Under the configuration cache, which has to read the empty list back.
        runner("stagewrightLaunchSpecsFabric", "--configuration-cache").build();

        JsonObject json = JsonObject.readFrom(
                Files.readString(dir.resolve("build/stagewright/launches/fabric/dedicatedServerWithClient.json")));
        String companion = json.get("companion").asObject().get("jvmArgs").toString();
        assertFalse(companion.contains("-Dserver.flag"), companion);
        assertFalse(companion.contains("-Dextra"), companion);
    }

    @Test
    void theTestTaskIsRegisteredWithTheLaunchesDirectory() throws Exception {
        consumer("classes.from(files('classes'))\n" + "topologies.put('dedicatedServerWithClient', 'withClient')");

        BuildResult result = runner("inspect", "-q").build();
        assertTrue(
                result.getOutput().contains("LAUNCHES=" + dir.resolve("build/stagewright/launches/fabric")),
                result.getOutput());
    }

    private BuildResult parallelArguments(String suiteBody, boolean fails, String... args) throws Exception {
        consumer("classes.from(files('classes'))\n" + "topologies.put('dedicatedServerWithClient', 'withClient')\n"
                + suiteBody);
        Files.writeString(dir.resolve("build.gradle"), Files.readString(dir.resolve("build.gradle")) + """
                tasks.register('parallel') {
                    doLast {
                        println 'ARGS=' + tasks.named('stagewrightTestFabric').get().allJvmArgs
                                .findAll { it.startsWith('-Dstagewright.parallel.') }
                    }
                }
                """);
        java.util.List<String> all = new java.util.ArrayList<>(java.util.List.of("parallel", "-q"));
        all.addAll(java.util.List.of(args));
        return fails
                ? runner(all.toArray(String[]::new)).buildAndFail()
                : runner(all.toArray(String[]::new)).build();
    }

    @Test
    void scenesRunOneAtATimeUnlessTheSuiteSaysOtherwise() throws Exception {
        BuildResult result = parallelArguments("", false);
        assertTrue(
                result.getOutput().contains("ARGS=[-Dstagewright.parallel.clients=1, -Dstagewright.parallel.scenes=1]"),
                result.getOutput());
    }

    @Test
    void theSuitesLimitsReachTheEngineAndAGradlePropertyOverridesThem() throws Exception {
        BuildResult result = parallelArguments(
                "maxParallelScenes = 3\nmaxParallelClients = 1", false, "-Pstagewright.parallel.clients=2");
        assertTrue(
                result.getOutput().contains("ARGS=[-Dstagewright.parallel.clients=2, -Dstagewright.parallel.scenes=3]"),
                result.getOutput());
    }

    @Test
    void runningScenesAtOnceOnAFixedPortFailsNamingIt() throws Exception {
        BuildResult result = parallelArguments("maxParallelScenes = 2\nserverPort = 25700", true);
        assertTrue(
                result.getOutput().contains("fixes serverPort 25700")
                        && result.getOutput().contains("test suite 'fabric'"),
                result.getOutput());
    }

    @Test
    void aTestsPatternNamingAScriptPathIsWidenedSoGradleStartsTheEngine() throws Exception {
        consumer(
                "classes.from(sourceSets.main.output)\n" + "topologies.put('dedicatedServerWithClient', 'withClient')");
        Files.createDirectories(dir.resolve("src/main/java"));
        Files.writeString(dir.resolve("src/main/java/FirstTest.java"), "public class FirstTest {}\n");
        // The engine is not resolvable here, and is not needed: the patterns are read right after the plugin's action,
        // and the task stops there.
        Files.writeString(dir.resolve("build.gradle"), Files.readString(dir.resolve("build.gradle")) + """
                configurations.stagewrightTestEngine.dependencies.clear()
                tasks.named('stagewrightTestFabric') { t ->
                    t.filter.includeTestsMatching 'stagewright/tests/b.js'
                    t.actions.add(1, { task ->
                        println 'COMMAND_LINE=' + task.filter.commandLineIncludePatterns
                        println 'BUILD_SCRIPT=' + task.filter.includePatterns
                        throw new StopExecutionException()
                    } as Action)
                }
                """);

        BuildResult result = runner(
                        "stagewrightTestFabric", "--tests", "stagewright/tests/a.js.first", "--tests", "*FirstTest")
                .build();
        String out = result.getOutput();
        String commandLine = out.lines()
                .filter(l -> l.startsWith("COMMAND_LINE="))
                .findFirst()
                .orElse("");
        assertTrue(
                commandLine.contains("*stagewright/tests/a.js.first")
                        && commandLine.contains("*FirstTest")
                        && !commandLine.contains("**"),
                out);
        assertTrue(out.contains("BUILD_SCRIPT=[*stagewright/tests/b.js]"), out);
    }

    @Test
    void anUndeclaredTopologyFailsNamingTheSuiteAndTheTopology() throws Exception {
        consumer("topologies.put('dedicatedServerWithClient', 'nowhere')");

        BuildResult result = runner("stagewrightLaunchSpecsFabric").buildAndFail();
        String out = result.getOutput();
        assertTrue(out.contains("test suite 'fabric'") && out.contains("'nowhere'"), out);
        assertFalse(Files.exists(dir.resolve("build/stagewright/launches/fabric/dedicatedServerWithClient.json")));
    }
}

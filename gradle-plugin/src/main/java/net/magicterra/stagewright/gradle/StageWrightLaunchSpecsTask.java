package net.magicterra.stagewright.gradle;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.magicterra.stagewright.engine.json.Json;
import net.magicterra.stagewright.engine.json.JsonObject;
import net.magicterra.stagewright.engine.json.JsonValue;
import net.magicterra.stagewright.engine.json.PrettyPrint;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/**
 * Writes {@code <topology>.json} for each topology a test suite may ask for, in the format the test engine reads
 * (docs/reference/launch-spec.md), from the launches the suite's {@link StageWrightLaunchTask}s wrote.
 *
 * <p>It reads no run task itself, so it resolves nothing of another project's and stays configuration-cacheable.
 */
@DisableCachingByDefault(because = "a launch names absolute paths on this machine and is rewritten every build")
public abstract class StageWrightLaunchSpecsTask extends DefaultTask {

    /** One file to write: the topology as the scene spells it, and the launch files behind it. */
    static final class Entry {
        final String topology;

        final File gameDirectory;

        final boolean cleanWorld;

        final int timeoutMinutes;

        final int stallMinutes;

        /** The primary is a dedicated server, so the engine prepares its directory as one. */
        final boolean server;

        /** {@code fail} or {@code report}: what a game forced down after its run does to its scene. */
        final String leaks;

        final File primary;

        /** Null when the topology has no companion. */
        final File companion;

        Entry(SuiteLaunch launch, File primary, File companion) {
            this.topology = launch.topology();
            this.gameDirectory = launch.gameDirectory();
            this.cleanWorld = launch.cleanWorld();
            this.timeoutMinutes = launch.timeoutMinutes();
            this.stallMinutes = launch.stallMinutes();
            this.server = launch.server();
            this.leaks = launch.leaks();
            this.primary = primary;
            this.companion = companion;
        }
    }

    /** The directory handed to the test JVM as {@code -Dstagewright.launches}. */
    @OutputDirectory
    public abstract DirectoryProperty getLaunchesDirectory();

    @Internal
    abstract ListProperty<Entry> getEntries();

    /**
     * Why the suite has no launches, when its configuration is wrong. Reported here, when the suite is run, so a suite
     * nobody asked for does not stop the rest of the build from configuring.
     */
    @Internal
    abstract Property<String> getProblem();

    /** Gradle instantiates the task; its outputs are never up to date, so every build rewrites them. */
    public StageWrightLaunchSpecsTask() {
        // The launch files it copies are rewritten on every build.
        getOutputs().upToDateWhen(t -> false);
    }

    @TaskAction
    void write() {
        if (getProblem().isPresent()) {
            throw new GradleException(getProblem().get());
        }
        File dir = getLaunchesDirectory().get().getAsFile();
        for (Entry entry : getEntries().get()) {
            JsonObject primary = read(entry.primary);
            JsonObject json = new JsonObject()
                    .add("topology", entry.topology)
                    .add("gameDirectory", entry.gameDirectory.getAbsolutePath());
            String world = worldDirectory(strings(primary.get("jvmArgs")));
            if (world != null) {
                json.add("worldDirectory", world);
            }
            json.add("cleanWorld", entry.cleanWorld)
                    .add("timeoutMinutes", entry.timeoutMinutes)
                    .add("stallMinutes", entry.stallMinutes)
                    .add("server", entry.server)
                    .add("leaks", entry.leaks)
                    .add("primary", primary);
            if (entry.companion != null) {
                json.add("companion", read(entry.companion));
            }
            File out = new File(dir, entry.topology + ".json");
            try {
                Files.createDirectories(out.getParentFile().toPath());
                Files.writeString(
                        out.toPath(), json.toString(PrettyPrint.indentWithSpaces(2)) + "\n", StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("cannot write the launch spec " + out, e);
            }
        }
    }

    private static JsonObject read(File launch) {
        try {
            return Json.parse(Files.readString(launch.toPath(), StandardCharsets.UTF_8))
                    .asObject();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read the launch " + launch, e);
        }
    }

    private static List<String> strings(JsonValue array) {
        List<String> out = new ArrayList<>();
        if (array != null && array.isArray()) {
            array.asArray().forEach(v -> out.add(v.isString() ? v.asString() : v.toString()));
        }
        return out;
    }

    /**
     * Where a client hosting its own server keeps the world the run names with {@code stagewright.client.world}, or
     * null for a dedicated server's default. A scene starting from a save puts it there.
     */
    static String worldDirectory(List<String> jvmArgs) {
        String prefix = "-Dstagewright.client.world=";
        String found = null;
        for (String arg : jvmArgs) {
            List<String> tokens = List.of(arg);
            // ModDevGradle puts a run's system properties in an argument file; the last one the JVM reads wins.
            if (arg.startsWith("@")) {
                try {
                    tokens = List.of(Files.readString(Path.of(arg.substring(1))).split("\\s+"));
                } catch (IOException | RuntimeException e) {
                    tokens = List.of();
                }
            }
            for (String t : tokens) {
                if (t.startsWith(prefix)) {
                    found = "saves/" + t.substring(prefix.length());
                }
            }
        }
        return found;
    }
}

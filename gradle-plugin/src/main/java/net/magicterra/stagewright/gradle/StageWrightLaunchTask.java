package net.magicterra.stagewright.gradle;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import net.magicterra.stagewright.engine.json.JsonArray;
import net.magicterra.stagewright.engine.json.JsonObject;
import net.magicterra.stagewright.engine.json.PrettyPrint;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/**
 * Writes one game's launch — a topology's primary or its companion — as the JSON object a launch spec holds under
 * {@code primary} or {@code companion}; {@link StageWrightLaunchSpecsTask} puts the spec together from these.
 *
 * <p>Registered in the project that owns the run task, not in the suite's. Reading a run's late bindings resolves that
 * project's configurations (Loom's JVM arguments carry its runtime classpath), and Gradle 9 lets a task resolve only
 * its own project's.
 */
@DisableCachingByDefault(because = "a launch names absolute paths on this machine and is rewritten every build")
public abstract class StageWrightLaunchTask extends DefaultTask {

    /** The launch file this task writes. */
    @OutputFile
    public abstract RegularFileProperty getLaunchFile();

    /** The java argument file the classpath goes into, when the run's own arguments carry none. */
    @OutputFile
    public abstract RegularFileProperty getClasspathArgFile();

    @Internal
    abstract Property<CompanionLaunch> getLaunch();

    /** Appended after the run's own JVM arguments: {@value StageWrightPlugin#JVM_ARGS_PROPERTY}. */
    @Internal
    abstract ListProperty<String> getExtraJvmArgs();

    /** Gradle instantiates the task; its outputs are never up to date, so every build rewrites them. */
    public StageWrightLaunchTask() {
        // The file holds paths and a classpath argfile that depend on state Gradle does not track.
        getOutputs().upToDateWhen(t -> false);
    }

    @TaskAction
    void write() {
        JsonObject json = launchJson(
                getLaunch().get(),
                getClasspathArgFile().get().getAsFile(),
                getExtraJvmArgs().get());
        File out = getLaunchFile().get().getAsFile();
        try {
            Files.createDirectories(out.getParentFile().toPath());
            Files.writeString(
                    out.toPath(), json.toString(PrettyPrint.indentWithSpaces(2)) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write the launch " + out, e);
        }
    }

    private static JsonObject launchJson(CompanionLaunch launch, File classpathArgFile, Iterable<String> extraJvmArgs) {
        JsonArray jvmArgs = new JsonArray();
        launch.launchJvmArgs(classpathArgFile).forEach(jvmArgs::add);
        // Last, so a -D here wins over the same one in the run's own arguments or its loader's argument file.
        extraJvmArgs.forEach(jvmArgs::add);
        JsonArray args = new JsonArray();
        launch.programArgs().forEach(args::add);
        // Only what the run sets beyond the environment it inherited: the test worker passes that on to the game
        // anyway, and the rest of it — credentials included — has no business in a file under build/.
        JsonObject environment = new JsonObject();
        Map<String, String> inherited = System.getenv();
        for (Map.Entry<String, String> e : launch.environment().entrySet()) {
            if (!e.getValue().equals(inherited.get(e.getKey()))) {
                environment.add(e.getKey(), e.getValue());
            }
        }
        return new JsonObject()
                .add("java", launch.javaExecutable())
                .add("jvmArgs", jvmArgs)
                .add("mainClass", launch.mainClassName())
                .add("args", args)
                .add("workingDirectory", launch.workingDirectory().getAbsolutePath())
                .add("environment", environment);
    }
}

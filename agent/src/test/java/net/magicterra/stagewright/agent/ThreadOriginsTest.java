package net.magicterra.stagewright.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import jdk.jfr.FlightRecorder;
import jdk.jfr.FlightRecorderListener;
import jdk.jfr.Recording;
import org.junit.jupiter.api.Test;

class ThreadOriginsTest {

    private static final String READER = "JFR Event Stream";

    private static final long WAIT_MILLIS = 10_000;

    /** A game's listener whose classes are gone by the time the agent lets go, as a closed module loader leaves it. */
    private static final class UnloadedListener implements FlightRecorderListener {
        private final AtomicInteger told = new AtomicInteger();

        @Override
        public void recordingStateChanged(Recording recording) {
            told.incrementAndGet();
            throw new NoClassDefFoundError("a class of a module that has been closed");
        }
    }

    @Test
    void closingSurvivesAGameListenerThatFailsToLoadAClass() throws InterruptedException {
        ThreadOrigins origins = ThreadOrigins.start();
        assertNotNull(origins, "this JVM records");
        assertEquals(1, awaitReaders(1).size(), "the stream's reader started");
        UnloadedListener failing = new UnloadedListener();
        FlightRecorder.addListener(failing);
        try {
            origins.close();
        } finally {
            FlightRecorder.removeListener(failing);
        }
        assertNotEquals(0, failing.told.get(), "the failing listener was told");
        assertEquals(List.of(), awaitReaders(0), "reader threads still running");
    }

    /** The live stream readers' names, once there are {@code expected} of them or the wait runs out. */
    private static List<String> awaitReaders(int expected) throws InterruptedException {
        long deadline = System.currentTimeMillis() + WAIT_MILLIS;
        List<String> readers = readers();
        while (readers.size() != expected && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
            readers = readers();
        }
        return readers;
    }

    private static List<String> readers() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(Thread::isAlive)
                .map(Thread::getName)
                .filter(name -> name.startsWith(READER))
                .toList();
    }
}

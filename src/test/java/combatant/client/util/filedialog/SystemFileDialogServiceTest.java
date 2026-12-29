/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.filedialog;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SystemFileDialogServiceTest {
    @TempDir Path temporary;

    @Test void filterNormalizesAndSnapshotsExtensionsInEncounterOrder() {
        var source = new ArrayList<>(List.of(".PNG", "jpg", "png", "JPG", "A1", "\u212A"));
        var filter = new SystemFileDialogService.Filter("Images", source);
        source.clear();
        assertEquals(List.of("png", "jpg", "a1", "k"), filter.extensions());
        assertThrows(UnsupportedOperationException.class, () -> filter.extensions().add("gif"));
    }

    @Test void filterRejectsEmptyOrInvalidExtensions() {
        for (String extension : List.of("", ".", "..png", "*.png", "tar.gz", " png", "png ", "a/b", "a;b", "é", "a\n")) {
            assertThrows(IllegalArgumentException.class,
                    () -> new SystemFileDialogService.Filter("Files", List.of(extension)), extension);
        }
        assertThrows(IllegalArgumentException.class, () -> new SystemFileDialogService.Filter("Files", List.of()));
        assertThrows(NullPointerException.class, () -> new SystemFileDialogService.Filter("Files", Arrays.asList("?", null)));
    }

    @Test void overlappingRequestDoesNotReleaseTheFirstRequestsBusyState() throws Exception {
        BlockingQueue<Runnable> callbacks = new LinkedBlockingQueue<>();
        var first = SystemFileDialogService.pickFolder(temporary.resolve("missing"), callbacks::add);
        Runnable firstCompletion = callbacks.poll(10, TimeUnit.SECONDS);
        assertNotNull(firstCompletion);
        assertTrue(SystemFileDialogService.busy());
        try {
            var second = SystemFileDialogService.pickFolder(temporary.resolve("also-missing"), Runnable::run);
            assertEquals(SystemFileDialogService.Status.BUSY, second.get(10, TimeUnit.SECONDS).status());
            assertTrue(SystemFileDialogService.busy());
            first.cancel(false);
            assertTrue(SystemFileDialogService.busy());
        } finally {
            firstCompletion.run();
        }
        assertFalse(SystemFileDialogService.busy());
    }

    @Test void rejectedClientDispatchDoesNotLeaveServiceBusy() {
        var future = SystemFileDialogService.pickFolder(temporary.resolve("missing"), action -> {
            throw new RejectedExecutionException("client stopped");
        });
        ExecutionException error = assertThrows(ExecutionException.class, () -> future.get(10, TimeUnit.SECONDS));
        assertInstanceOf(RejectedExecutionException.class, error.getCause());
        assertFalse(SystemFileDialogService.busy());
    }

    @Test void invalidInitialDirectoryDispatchesAndReleasesBusyWithoutOpeningDialog() throws Exception {
        try (ExecutorService client = Executors.newSingleThreadExecutor(r -> new Thread(r, "test-client"))) {
            AtomicReference<String> completionThread = new AtomicReference<>();
            Executor dispatch = action -> client.execute(() -> {
                completionThread.set(Thread.currentThread().getName());
                action.run();
            });
            var result = SystemFileDialogService.pickFolder(temporary.resolve("missing"), dispatch).get(10, TimeUnit.SECONDS);
            assertEquals(SystemFileDialogService.Status.INVALID_RESULT, result.status());
            assertNull(result.path());
            assertEquals("test-client", completionThread.get());
            assertFalse(SystemFileDialogService.busy());
        }
    }
}

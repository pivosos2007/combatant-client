/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.filedialog;

import org.lwjgl.sdl.*;
import org.lwjgl.system.MemoryUtil;
import combatant.client.util.logging.DebugLog;

import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Asynchronous single-selection dialogs using Minecraft's existing SDL video subsystem.
 *
 * <p>One request owns the admission slot through validation, native selection and completion
 * dispatch. Filesystem validation runs on a shared daemon executor; native dialog creation
 * is routed to the SDL main thread. The supplied executor must remain usable until completion.
 *
 * <p>Cancelling or externally completing the returned future does not dismiss the native
 * dialog or release the slot. A request can remain pending indefinitely if SDL never calls
 * back or the supplied executor stops processing accepted work. Accessibility checks are
 * point-in-time observations; no file is opened, created or reserved by this service.
 */
public final class NativeFileDialogService {
    /** Owner of the single admission slot, including work before and after native selection. */
    private static final AtomicReference<Request> PENDING = new AtomicReference<>();
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Combatant-FileDialogIO");
        thread.setDaemon(true);
        return thread;
    });

    private NativeFileDialogService() { }

    /** Terminal outcomes; executor rejection during completion may instead fail the future. */
    public enum Status {
        /** A path passed the operation-specific accessibility checks. */ SELECTED,
        /** SDL returned no selection. */ CANCELLED,
        /** Native launch, callback or request dispatch failed. */ NATIVE_ERROR,
        /** The initial directory, default filename or selected path was invalid or inaccessible. */ INVALID_RESULT,
        /** Another request owns the admission slot. */ BUSY
    }
    private enum Operation { OPEN, SAVE, FOLDER }

    /**
     * Result of an individual request; the path is present exactly for {@link Status#SELECTED}.
     * @param status non-null terminal outcome
     * @param path selected path, converted to an absolute, lexically normalized path without resolving symlinks;
     *             {@code null} for all other outcomes
     * @param detail diagnostic text, with {@code null} normalized to the empty string
     */
    public record Result(Status status, Path path, String detail) {
        /** @throws IllegalArgumentException if the outcome and path presence disagree */
        public Result {
            Objects.requireNonNull(status);
            if ((status == Status.SELECTED) != (path != null)) throw new IllegalArgumentException("Inconsistent dialog result");
            if (path != null) path = path.toAbsolutePath().normalize();
            detail = detail == null ? "" : detail;
        }
    }

    /**
     * Native dialog filter descriptor. Filters guide selection; they are not a file content
     * or extension validation policy for the resulting path.
     * @param name non-blank display label without NUL characters
     * @param extensions non-empty, unmodifiable snapshot of extensions; each is lower-cased with
     *                   {@link Locale#ROOT}, stripped of at most one leading dot, restricted to ASCII
     *                   letters and digits, and deduplicated in encounter order
     */
    public record Filter(String name, List<String> extensions) {
        /**
         * @throws IllegalArgumentException if the label or an extension is invalid, or the list is empty
         * @throws NullPointerException if the extension list or one of its elements is null
         */
        public Filter {
            if (name == null || name.isBlank() || name.indexOf('\0') >= 0) throw new IllegalArgumentException("Invalid filter label");
            var unique = new LinkedHashSet<String>();
            for (String extension : List.copyOf(extensions)) {
                unique.add(normalizeExtension(extension));
            }
            if (unique.isEmpty()) throw new IllegalArgumentException("Empty extension filter");
            extensions = List.copyOf(unique);
        }

        /** Normalizes one extension using the descriptor's ASCII letter-and-digit policy. */
        private static String normalizeExtension(String extension) {
            String normalized = extension.toLowerCase(Locale.ROOT);
            if (normalized.startsWith(".")) normalized = normalized.substring(1);
            if (normalized.isEmpty()) throw new IllegalArgumentException("Invalid extension: " + extension);
            for (int i = 0; i < normalized.length(); i++) {
                char c = normalized.charAt(i);
                if ((c < 'a' || c > 'z') && (c < '0' || c > '9')) {
                    throw new IllegalArgumentException("Invalid extension: " + extension);
                }
            }
            return normalized;
        }
    }

    /** Returns a snapshot of slot occupancy, not a reservation for a subsequent request. */
    public static boolean busy() { return PENDING.get() != null; }

    /**
     * Requests a single readable directory.
     * @param initial optional readable starting directory, or {@code null} for the native default
     * @param clientExecutor non-null executor used for launch dispatch and result completion;
     *                       supply Minecraft's scheduling executor for client-thread consumers
     * @return future of the request outcome; cancelling it does not cancel the underlying request
     */
    public static CompletableFuture<Result> pickFolder(Path initial, Executor clientExecutor) {
        return submit(Operation.FOLDER, initial, null, List.of(), clientExecutor);
    }

    /**
     * Requests a single readable regular file.
     * @param initial optional readable starting directory, or {@code null} for the native default
     * @param filters non-null list of non-null filter descriptors, copied on submission; empty means no explicit filters
     * @param clientExecutor non-null launch and completion executor, as in {@link #pickFolder(Path, Executor)}
     * @return future of the request outcome; selection does not open the file
     */
    public static CompletableFuture<Result> openFile(Path initial, List<Filter> filters, Executor clientExecutor) {
        return submit(Operation.OPEN, initial, null, filters, clientExecutor);
    }

    /**
     * Requests a destination in a writable directory; an existing destination must be a writable regular file.
     * @param initial optional readable starting directory, or {@code null} for the native default
     * @param filename optional default leaf name; blank names, separators, NUL, {@code .} and {@code ..} are rejected
     * @param filters non-null list of non-null filter descriptors, copied on submission; empty means no explicit filters
     * @param clientExecutor non-null launch and completion executor, as in {@link #pickFolder(Path, Executor)}
     * @return future of the request outcome; selection does not create, truncate or write the destination
     */
    public static CompletableFuture<Result> saveFile(Path initial, String filename, List<Filter> filters, Executor clientExecutor) {
        return submit(Operation.SAVE, initial, filename, filters, clientExecutor);
    }

    /**
     * Snapshots request arguments before attempting admission. A rejected request completes independently
     * and cannot release another request's slot. Null filter elements or executor fail synchronously;
     * initial directory and default filename validation take place asynchronously after admission.
     */
    private static CompletableFuture<Result> submit(Operation operation, Path initial, String filename,
                                                     List<Filter> filters, Executor clientExecutor) {
        Request request = new Request(operation, initial, filename, List.copyOf(filters), Objects.requireNonNull(clientExecutor));
        if (!PENDING.compareAndSet(null, request)) {
            request.finish(new Result(Status.BUSY, null, "Another native file dialog is open"));
            return request.future;
        }
        IO.execute(() -> {
            try {
                if (initial != null && (!Files.isDirectory(initial) || !Files.isReadable(initial))) {
                    request.finish(new Result(Status.INVALID_RESULT, null, "Initial directory is inaccessible: " + initial));
                } else if (filename != null && (filename.isBlank() || filename.contains("/") || filename.contains("\\")
                        || filename.indexOf('\0') >= 0 || filename.equals(".") || filename.equals(".."))) {
                    request.finish(new Result(Status.INVALID_RESULT, null, "Invalid default filename"));
                } else {
                    clientExecutor.execute(() -> launch(request));
                }
            } catch (RuntimeException e) {
                request.finish(new Result(Status.NATIVE_ERROR, null, e.toString()));
            }
        });
        return request.future;
    }

    /** Checks video initialization and marshals dialog creation to the SDL main thread if necessary. */
    private static void launch(Request request) {
        try {
            if (SDLInit.SDL_WasInit(SDLInit.SDL_INIT_VIDEO) == 0) {
                request.finish(new Result(Status.NATIVE_ERROR, null, "Minecraft's SDL video subsystem is not initialized"));
            } else if (SDLInit.SDL_IsMainThread()) {
                show(request);
            } else if (!SDLInit.SDL_RunOnMainThread(Callbacks.LAUNCH, request.token, false)) {
                request.finish(nativeError());
            }
        } catch (RuntimeException | LinkageError e) {
            request.release();
            DebugLog.error("Native file dialog unavailable", e);
            request.finish(new Result(Status.NATIVE_ERROR, null, "SDL file dialog unavailable: " + e.getMessage()));
        }
    }

    /**
     * Allocates native filter storage owned by the request and submits a single-selection dialog.
     * Must run on the SDL main thread. Filter storage survives the call until callback cleanup
     * or launch failure, rather than being scoped to this method's stack.
     */
    private static void show(Request request) {
        synchronized (request) {
            if (!request.filters.isEmpty()) {
                request.nativeFilters = SDL_DialogFileFilter.calloc(request.filters.size());
                for (int i = 0; i < request.filters.size(); i++) {
                    Filter filter = request.filters.get(i);
                    ByteBuffer name = MemoryUtil.memUTF8(filter.name());
                    request.strings.add(name);
                    ByteBuffer pattern = MemoryUtil.memUTF8(String.join(";", filter.extensions()));
                    request.strings.add(pattern);
                    request.nativeFilters.get(i).name(name).pattern(pattern);
                }
            }
        }
        String location = request.initial == null ? null : request.initial.toAbsolutePath().normalize().toString();
        if (request.operation == Operation.SAVE && request.filename != null) {
            location = request.initial == null ? request.filename : request.initial.resolve(request.filename).toAbsolutePath().normalize().toString();
        }
        switch (request.operation) {
            case OPEN -> SDLDialog.SDL_ShowOpenFileDialog(Callbacks.DIALOG, request.token, 0L, request.nativeFilters, location, false);
            case SAVE -> SDLDialog.SDL_ShowSaveFileDialog(Callbacks.DIALOG, request.token, 0L, request.nativeFilters, location);
            case FOLDER -> SDLDialog.SDL_ShowOpenFolderDialog(Callbacks.DIALOG, request.token, 0L, location, false);
        }
    }

    /** Lazily initialized, process-lifetime callback handles; tokens distinguish successive requests. */
    private static final class Callbacks {
        // Process-lifetime trampolines cannot be freed while an SDL worker is returning through them.
        private static final SDL_MainThreadCallback LAUNCH = SDL_MainThreadCallback.create(token -> {
            Request request = PENDING.get();
            if (request != null && request.token == token) launch(request);
        });
        private static final SDL_DialogFileCallback DIALOG = SDL_DialogFileCallback.create((token, files, filter) -> {
            Request request = PENDING.get();
            if (request == null || request.token != token) return;
            try {
                if (files == 0L) {
                    request.finish(nativeError());
                } else {
                    long first = MemoryUtil.memGetAddress(files);
                    if (first == 0L) {
                        request.finish(new Result(Status.CANCELLED, null, ""));
                    } else {
                        // SDL owns the file list and frees it as soon as this callback returns.
                        String selected = MemoryUtil.memUTF8(first);
                        IO.execute(() -> request.finish(validateSelection(selected, request.operation)));
                    }
                }
            } catch (RuntimeException | LinkageError e) {
                DebugLog.error("Native file dialog callback failed", e);
                request.finish(new Result(Status.NATIVE_ERROR, null, e.toString()));
            } finally {
                request.release();
            }
        });
    }

    private static Result nativeError() {
        String detail = SDLError.SDL_GetError();
        DebugLog.error("SDL file dialog failed: {}", detail);
        return new Result(Status.NATIVE_ERROR, null, detail);
    }

    /**
     * Applies operation-specific filesystem checks to the copied native selection on the I/O executor.
     * These checks are a point-in-time observation, not an assurance of subsequent access.
     */
    private static Result validateSelection(String raw, Operation operation) {
        try {
            if (raw == null || raw.isBlank()) return new Result(Status.INVALID_RESULT, null, "Empty selected path");
            Path path = Path.of(raw).toAbsolutePath().normalize();
            boolean valid = switch (operation) {
                case FOLDER -> Files.isDirectory(path) && Files.isReadable(path);
                case OPEN -> Files.isRegularFile(path) && Files.isReadable(path);
                case SAVE -> path.getParent() != null && Files.isDirectory(path.getParent()) && Files.isWritable(path.getParent())
                        && (!Files.exists(path) || (Files.isRegularFile(path) && Files.isWritable(path)));
            };
            return valid ? new Result(Status.SELECTED, path, "")
                    : new Result(Status.INVALID_RESULT, null, "Selected path is inaccessible: " + path);
        } catch (InvalidPathException | SecurityException e) {
            return new Result(Status.INVALID_RESULT, null, e.getMessage());
        }
    }

    /**
     * Per-request Java state and owned native filter allocations. Completion admission and
     * native cleanup are separate: publishing a result need not wait for callback cleanup.
     */
    private static final class Request {
        final long token = SEQUENCE.incrementAndGet();
        final Operation operation;
        final Path initial;
        final String filename;
        final List<Filter> filters;
        final Executor clientExecutor;
        final CompletableFuture<Result> future = new CompletableFuture<>();
        final AtomicBoolean completed = new AtomicBoolean();
        final List<ByteBuffer> strings = new ArrayList<>();
        SDL_DialogFileFilter.Buffer nativeFilters;

        Request(Operation operation, Path initial, String filename, List<Filter> filters, Executor clientExecutor) {
            this.operation = operation;
            this.initial = initial;
            this.filename = filename;
            this.filters = filters;
            this.clientExecutor = clientExecutor;
        }

        /**
         * Claims completion once and dispatches slot release before future completion. A rejected
         * dispatch releases only this request's slot and completes its future exceptionally on
         * the calling thread. Already cancelled or completed futures do not prevent slot release.
         */
        void finish(Result result) {
            if (!completed.compareAndSet(false, true)) return;
            try {
                clientExecutor.execute(() -> {
                    PENDING.compareAndSet(this, null);
                    future.complete(result);
                });
            } catch (RuntimeException e) {
                PENDING.compareAndSet(this, null);
                future.completeExceptionally(e);
            }
        }

        /** Frees this request's native filter allocations; repeated calls after cleanup are harmless. */
        synchronized void release() {
            if (nativeFilters != null) {
                nativeFilters.free();
                nativeFilters = null;
            }
            for (ByteBuffer string : strings) MemoryUtil.memFree(string);
            strings.clear();
        }
    }
}

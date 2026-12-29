/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import com.caoccao.javet.exceptions.JavetException;
import com.caoccao.javet.interop.V8Runtime;
import com.caoccao.javet.values.V8Value;
import com.caoccao.javet.values.reference.V8ValueFunction;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.zip.GZIPInputStream;

/** Serializes in-game compiler requests on one owner lane. */
final class UiProgramCompilerProgram {
    private static final String ROOT = "/assets/combatant/script-compiler/";
    private static final String BUNDLE = "typescript-5.8.3.js.gz";
    private static final String DRIVER = "program-compiler.js";
    private static final Object SHUTDOWN = new Object();
    private static final CompilerLane LANE = new CompilerLane();

    private UiProgramCompilerProgram() { }

    static String compile(String requestJson) {
        if (requestJson == null) throw new IllegalArgumentException("Compiler request is null");
        return LANE.compile(requestJson);
    }

    /** Releases the persistent compiler isolate; also registered with the JVM shutdown hook. */
    static void close() {
        LANE.shutdown();
    }

    private static final class CompilerLane {
        private final LinkedBlockingQueue<Object> queue = new LinkedBlockingQueue<>();
        private final Thread thread;
        private volatile Throwable failure;
        private volatile boolean shutdown;

        CompilerLane() {
            thread = new Thread(this::run, "combatant-ui-compiler");
            thread.setDaemon(true);
            thread.start();
            Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown, "combatant-ui-compiler-close"));
        }

        String compile(String requestJson) {
            if (shutdown) throw new IllegalStateException("Compiled UI compiler lane is closed");
            Throwable failed = failure;
            if (failed != null) throw compilerFailure(failed);
            // V8 handles are owner-thread-affine; callers only submit the request string and wait.
            Request request = new Request(requestJson);
            queue.add(request);
            Throwable racedFailure = failure;
            if (racedFailure != null) request.fail(racedFailure);
            try {
                return request.result.get();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while compiling UI script", interrupted);
            } catch (ExecutionException failure) {
                throw compilerFailure(failure.getCause());
            }
        }

        private void run() {
            try {
                String body = loadBody();
                try (JavetScriptSession session = JavetRuntimeBootstrap.createRuntime(() -> { })) {
                    V8Runtime runtime = session.runtime();
                    try (var guard = runtime.getGuard();
                         V8ValueFunction factory = runtime.getExecutor(body)
                                 .setResourceName("combatant:script-compiler/program-compiler")
                                 .compileV8ValueFunction();
                         V8Value engineValue = factory.call(runtime.getGlobalObject(), new Object[0])) {
                        if (!(engineValue instanceof V8ValueFunction engine)) {
                            throw new IllegalStateException("Compiled UI program compiler did not return a function");
                        }
                        while (true) {
                            Object item = queue.take();
                            if (item == SHUTDOWN) break;
                            Request request = (Request) item;
                            request.execute(runtime, engine);
                        }
                    }
                }
            } catch (Throwable startupFailure) {
                failure = startupFailure;
            } finally {
                drainWithFailure(failure != null ? failure
                        : new IllegalStateException("Compiled UI compiler lane is closed"));
            }
        }

        private void drainWithFailure(Throwable cause) {
            Object item;
            while ((item = queue.poll()) != null) {
                if (item instanceof Request request) request.fail(cause);
            }
        }

        void shutdown() {
            if (!shutdown) {
                shutdown = true;
                queue.add(SHUTDOWN);
                try {
                    thread.join(3000L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private static final class Request {
        final String json;
        final CompletableFuture<String> result = new CompletableFuture<>();

        Request(String json) { this.json = json; }

        void execute(V8Runtime runtime, V8ValueFunction engine) {
            try (V8Value value = engine.call(runtime.getGlobalObject(), json)) {
                Object mapped = runtime.toObject(value);
                result.complete(mapped instanceof String text ? text : String.valueOf(mapped));
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        }

        void fail(Throwable failure) { result.completeExceptionally(failure); }
    }

    private static IllegalStateException compilerFailure(Throwable cause) {
        if (cause instanceof IllegalStateException state) return state;
        return new IllegalStateException("Compiled UI program compiler failed", cause);
    }

    private static String loadBody() throws IOException {
        try (InputStream packed = resource(ROOT + BUNDLE);
             InputStream bundle = new GZIPInputStream(packed);
             InputStream driver = resource(ROOT + DRIVER)) {
            return "const module = undefined, exports = undefined, require = undefined, process = undefined;\n"
                    + new String(bundle.readAllBytes(), StandardCharsets.UTF_8) + "\n"
                    + new String(driver.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static InputStream resource(String path) throws IOException {
        InputStream stream = UiProgramCompilerProgram.class.getResourceAsStream(path);
        if (stream == null) throw new IOException("Missing compiler input: " + path);
        return stream;
    }
}

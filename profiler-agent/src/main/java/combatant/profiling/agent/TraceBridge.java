/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Bootstrap-visible ABI; instrumented classes need no Fabric, JFR or ASM dependencies. */
public final class TraceBridge {
    private TraceBridge() {}

    public enum RegionMode { LINES, INSTRUCTIONS, BLOCKS, CALLS }

    public record RegionSelection(RegionMode mode, int first, int last) {
        public RegionSelection {
            Objects.requireNonNull(mode);
            if (mode == RegionMode.LINES) {
                if (first < 1 || last < first || last > 65535)
                    throw new IllegalArgumentException("Source line range must be within 1–65535");
            } else if (mode == RegionMode.INSTRUCTIONS) {
                if (first < 0 || last < first || last > 65534)
                    throw new IllegalArgumentException("Instruction ordinal range must be within 0–65534");
            } else if (first != 0 || last != 0) {
                throw new IllegalArgumentException("Only lines/instructions modes accept a range");
            }
        }
    }

    public record ThreadFilter(long id, String name, boolean prefix) {
        public ThreadFilter {
            if (id < 0 || (id > 0 && name != null) || (prefix && name == null) || (name != null && name.isBlank()))
                throw new IllegalArgumentException("Invalid thread filter");
        }
        public static ThreadFilter any() { return new ThreadFilter(0, null, false); }
        public static ThreadFilter parse(String text) {
            if (text == null || text.equals("-") || text.equals("all")) return any();
            if (text.startsWith("id:")) {
                long id = Long.parseLong(text.substring(3));
                if (id <= 0) throw new IllegalArgumentException("Thread ID must be positive");
                return new ThreadFilter(id, null, false);
            }
            if (!text.startsWith("name:")) throw new IllegalArgumentException("Thread filter: all, id:<id>, name:<name>[*]");
            String name = text.substring(5).replace("%20", " ");
            boolean prefix = name.endsWith("*");
            return new ThreadFilter(0, prefix ? name.substring(0, name.length() - 1) : name, prefix);
        }
        boolean matches(Thread thread) {
            if (id != 0) return thread.threadId() == id;
            return name == null || (prefix ? thread.getName().startsWith(name) : thread.getName().equals(name));
        }
    }

    public record Selection(String prefix, String rootClass, String rootMethod, String descriptor,
                            int depth, long budget, RegionSelection region, ThreadFilter threadFilter) {
        public Selection(String prefix, String rootClass, String rootMethod, String descriptor, int depth, long budget) {
            this(prefix, rootClass, rootMethod, descriptor, depth, budget, null, ThreadFilter.any());
        }
        public Selection {
            Objects.requireNonNull(prefix);
            if (prefix.isBlank() || depth < 0 || depth > 64 || budget < 1 || budget > 2_000_000)
                throw new IllegalArgumentException("Invalid trace selection/depth/budget");
            if ((rootClass == null) != (rootMethod == null))
                throw new IllegalArgumentException("Root requires class and method");
            if (rootClass == null && descriptor != null)
                throw new IllegalArgumentException("Descriptor requires root method");
            Objects.requireNonNull(threadFilter);
            if (region != null && (rootClass == null || descriptor == null || depth < 1))
                throw new IllegalArgumentException("Region requires an exact method descriptor and depth >= 1");
        }
    }

    public record TriggerOptions(long frameThresholdNanos, int preSeconds, int armSeconds) {
        public TriggerOptions {
            if (frameThresholdNanos < 1_000_000L || frameThresholdNanos > 60_000_000_000L
                    || preSeconds < 0 || preSeconds > 120 || armSeconds < 1 || armSeconds > 600)
                throw new IllegalArgumentException("Trigger limits: 1–60000 ms, 0–120 seconds pre, 1–600 seconds armed");
        }
    }

    public record CaptureOptions(Path destination, int seconds, int frames, boolean gpu, boolean drawOnly, int jsProfiles,
                                 TriggerOptions trigger) {
        public CaptureOptions(Path destination, int seconds, int frames, boolean gpu, boolean drawOnly, int jsProfiles) {
            this(destination, seconds, frames, gpu, drawOnly, jsProfiles, null);
        }
        public CaptureOptions {
            Objects.requireNonNull(destination);
            if (seconds < 1 || seconds > 600 || frames < 0 || frames > 100_000 || (drawOnly && !gpu) || jsProfiles < 0 || jsProfiles > 256)
                throw new IllegalArgumentException("Capture limits: 1–600 seconds, 0–100000 frames, 0–256 JS profiles");
        }
    }

    public record Span(long capture, long id, long parent, int depth, long frame, long task, long startNanos, String label) {}
    public record Frame(long capture, long frame, long presented, long nanos) {}
    public record TriggerMark(long capture, long frame, long presented, long nanos, long intervalNanos,
                              long thresholdNanos, int preSeconds, int postSeconds, String reason) {}
    public record TaskAwait(long capture, long id, long task, long parentSpan, long frame, long thread, long start, long end, boolean exceptional) {}
    public record GpuRegion(long capture, long id, long parentSpan, long frame, long startNanos, String label, String operation, int[] integerArguments,
                            Object commandBuffer, Object pipeline, Object pass, boolean graphicsQueue, boolean timestamp) {}

    public record JsExecution(long capture, long id, long parentSpan, long frame, long task, long thread,
                              String method, Object runtime) {}

    public record TaskLink(long capture, long id, long submittingSpan, long frame, long submitThread, long queuedNanos) {}
    public record TaskExecution(TaskLink link, long dispatchThread, long dispatchNanos, long endNanos, TaskOutcome outcome) {}
    public enum TaskOutcome { RETURNED, EXCEPTION, CANCELLED_BEFORE_DISPATCH }

    @FunctionalInterface
    public interface Zone {
        void end(boolean exceptional, long endNanos);
    }

    public interface Sink {
        default void prepare() {}
        default void started(long capture, long originNanos) {}
        Zone begin(Span span);
        void frame(Frame frame);
        default void triggered(TriggerMark mark) {}
        default Zone gpuBegin(GpuRegion region) { return null; }
        default void gpuBackendClosed(Object backend) {}
        default void gpuBinding(String operation, Object commandBuffer, int bindPoint, long handle) {}
        default void gpuEnqueued(Object submission, Object commandBuffer, int stage) {}
        default void gpuSubmitResult(Object submission, Object queue, int result) {}
        default void gpuCommandBuffer(Object commandBuffer) {}
        default void frameBegin(long frameId, long nanos) {}
        default void gpuSemaphore(Object submission, int stage, long semaphore, long value, long stageMask, boolean signal) {}
        default void taskAwait(TaskAwait await) {}
        default Zone jsBegin(JsExecution execution) { return null; }
        default void gpuPass(Object pass, Object descriptor) {}
        default boolean drainGpu() { return true; }
        default void task(TaskExecution execution) {}
        default void finish(String reason, String statistics) {}
        default String statistics() { return ""; }
    }

    public interface Controller {
        String trace(Selection selection, CaptureOptions options, Sink sink);
        String overview(Path destination, int seconds);
        String stop();
        String requestStop();
        String trigger();
        String status();
        boolean poll();
    }

    public interface Installer {
        void install(java.lang.instrument.Instrumentation instrumentation);
    }

    private static volatile Controller controller;
    private static volatile Session active;
    private static volatile Session last;
    private static final ThreadLocal<Depth> DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_SINK = new ThreadLocal<>();
    private static final ThreadLocal<TaskToken> TASK = new ThreadLocal<>();
    private static final ThreadLocal<JsToken> JS = new ThreadLocal<>();
    private static final ThreadLocal<DrawContext> DRAW = new ThreadLocal<>();
    private record DrawContext(Session session, Object pass, Object pipeline, DrawContext previous) {}
    private static final int MAX_PENDING_TASKS = 8192;

    public static void install(Controller value) {
        if (controller != null) throw new IllegalStateException("Agent already installed");
        controller = Objects.requireNonNull(value);
    }

    public static Controller controller() {
        Controller value = controller;
        if (value == null) throw new IllegalStateException("Startup profiler agent not installed");
        return value;
    }

    public static void activate(long generation, Selection selection, CaptureOptions options, Sink sink) {
        Session session = new Session(generation, selection, options, Objects.requireNonNull(sink));
        sink.started(generation, session.startNanos);
        last = session;
        active = session;
    }

    public static void deactivate() {
        Session s = active;
        active = null;
        if (s != null) synchronized (s.pendingTasks) {
            s.taskUnresolved.addAndGet(s.pendingTasks.size());
            s.pendingTasks.clear();
            s.knownTasks.clear();
        }
    }

    public static boolean requestStop(String reason) {
        Session s = active;
        if (s == null) return false;
        s.stopReason.compareAndSet(null, reason);
        return true;
    }

    public static boolean quiescent() {
        Session s = active;
        return s == null || (s.open.get() == 0 && s.gpuOpen.get() == 0 && s.taskOpen.get() == 0 && s.jsOpen.get() == 0);
    }

    public static String stopReason() {
        Session s = active;
        if (s == null) return null;
        s.observing();
        return s.stopReason.get();
    }

    public static boolean trigger() {
        Session s = active;
        return s != null && IN_SINK.get() == null && s.trigger(System.nanoTime(), -1, "manual");
    }

    public static String statistics() {
        Session s = last;
        if (s == null) return "No trace captured";
        return "capture=" + s.generation + ", mode=" + s.mode() + ", frames=" + s.frames.get()
                + ", entered=" + s.entered.get() + ", completed=" + s.completed.get()
                + ", exceptional=" + s.exceptional.get() + ", depthExcluded=" + s.depthExcluded.get()
                + ", budgetDropped=" + s.dropped.get() + ", sinkErrors=" + s.errors.get()
                + ", open=" + s.open.get() + ", gpuOpen=" + s.gpuOpen.get() + ", gpuCalls=" + s.gpuIds.get() + ", gpuDropped=" + s.gpuDropped.get()
                + ", tasksQueued=" + s.taskIds.get() + ", tasksDispatched=" + s.taskDispatched.get()
                + ", tasksCompleted=" + s.taskCompleted.get() + ", tasksCancelled=" + s.taskCancelled.get()
                + ", taskLinksDropped=" + s.taskDropped.get() + ", taskLinksUnresolved=" + s.taskUnresolved.get()
                + ", tasksOpen=" + s.taskOpen.get() + ", awaitAttempts=" + s.awaitIds.get()
                + ", awaitDropped=" + s.awaitDropped.get() + ", taskIdentityDropped=" + s.taskIdentityDropped.get() + ", jsCalls=" + s.jsIds.get() + ", jsDropped=" + s.jsDropped.get()
                + ", jsNested=" + s.jsNested.get() + ", jsOpen=" + s.jsOpen.get() + ", limit=" + s.stopReason.get();
    }

    public static Object enter(long generation, String label, boolean root) {
        Session s = active;
        if (!accepts(s, generation) || !s.selection.threadFilter().matches(Thread.currentThread())) return null;
        TaskToken task = TASK.get();
        boolean taskLinked = task != null && task.session == s;
        Depth state = DEPTH.get();
        if (state == null || state.session != s) {
            if (s.selection.rootClass() != null && !root && !taskLinked) return null;
            state = new Depth(s);
            DEPTH.set(state);
        }
        int depth = state.depth++;
        long parent = state.parent;
        Zone zone = null;
        if (depth <= s.selection.depth()) {
            long count = s.entered.getAndUpdate(n -> n < s.selection.budget() ? n + 1 : n);
            if (count < s.selection.budget()) {
                long id = count + 1;
                IN_SINK.set(Boolean.TRUE);
                try {
                    zone = s.sink.begin(new Span(generation, id, parent, depth, s.frameId, taskLinked ? task.link.id() : 0, System.nanoTime(), label));
                    if (zone != null) {
                        state.parent = id;
                        s.open.incrementAndGet();
                    } else s.errors.incrementAndGet();
                } catch (RuntimeException | LinkageError failure) {
                    s.errors.incrementAndGet();
                } finally { IN_SINK.remove(); }
            } else {
                s.dropped.incrementAndGet();
                s.stopReason.compareAndSet(null, "event budget");
            }
        } else s.depthExcluded.incrementAndGet();
        return new Token(state, parent, zone);
    }

    public static void exit(Object value, boolean exceptional) {
        if (!(value instanceof Token token) || token.closed) return;
        token.closed = true;
        Depth state = token.state;
        Session s = state.session;
        try {
            if (token.zone != null) {
                IN_SINK.set(Boolean.TRUE);
                try {
                    token.zone.end(exceptional, System.nanoTime());
                    s.completed.incrementAndGet();
                    if (exceptional) s.exceptional.incrementAndGet();
                } catch (RuntimeException | LinkageError failure) {
                    s.errors.incrementAndGet();
                } finally {
                    s.open.decrementAndGet();
                    IN_SINK.remove();
                }
            }
        } finally {
            state.parent = token.parent;
            if (--state.depth == 0 && DEPTH.get() == state) DEPTH.remove();
        }
    }

    // An observed RHI frame ID is not a causal dependency for arbitrary worker calls.
    public static void frameBegin(long generation, long frameId) {
        Session s = active;
        if (s == null || s.generation != generation || IN_SINK.get() != null || !s.observing()) return;
        s.frameId = frameId;
        IN_SINK.set(Boolean.TRUE);
        try { s.sink.frameBegin(frameId, System.nanoTime()); }
        catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
        finally { IN_SINK.remove(); }
    }

    public static void frame(long generation) {
        Session s = active;
        if (s == null || s.generation != generation || IN_SINK.get() != null || !s.observing()) return;
        long now = System.nanoTime();
        long count = s.frames.incrementAndGet();
        IN_SINK.set(Boolean.TRUE);
        try { s.sink.frame(new Frame(generation, s.frameId, count, now)); }
        catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
        finally { IN_SINK.remove(); }
        s.presented(now, count);
    }

    public static Object drawContext(long generation, Object pass, Object pipeline) {
        Session s = active;
        if (!accepts(s, generation) || !s.options.gpu()) return null;
        DrawContext context = new DrawContext(s, pass, pipeline, DRAW.get());
        DRAW.set(context);
        return context;
    }

    public static void drawContextExit(Object value) {
        if (!(value instanceof DrawContext context) || DRAW.get() != context) return;
        if (context.previous == null) DRAW.remove(); else DRAW.set(context.previous);
    }

    public static boolean gpuEnabled(long generation) {
        Session s = active;
        if (!accepts(s, generation) || !s.options.gpu() || !s.selection.threadFilter().matches(Thread.currentThread())) return false;
        Depth state = DEPTH.get();
        return s.selection.rootClass() == null || (state != null && state.session == s && state.parent != 0);
    }

    public static void gpuPass(Object pass, Object descriptor, long generation) {
        Session s = active;
        if (!accepts(s, generation) || !s.options.gpu()) return;
        IN_SINK.set(Boolean.TRUE);
        try { s.sink.gpuPass(pass, descriptor); }
        catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
        finally { IN_SINK.remove(); }
    }

    public static Object jsEnter(long generation, String method, Object runtime) {
        Session s = active;
        if (!accepts(s, generation) || s.options.jsProfiles() == 0 || !s.selection.threadFilter().matches(Thread.currentThread())) return null;
        if (JS.get() != null) { s.jsNested.incrementAndGet(); return null; }
        Depth depth = DEPTH.get();
        long parent = depth != null && depth.session == s ? depth.parent : 0;
        TaskToken task = TASK.get();
        long taskId = task != null && task.session == s ? task.link.id() : 0;
        if (s.selection.rootClass() != null && parent == 0 && taskId == 0) return null;
        long sequence = s.jsIds.getAndUpdate(n -> n < s.selection.budget() ? n + 1 : n);
        if (sequence >= s.selection.budget()) { s.jsDropped.incrementAndGet(); return null; }
        s.jsOpen.incrementAndGet();
        IN_SINK.set(Boolean.TRUE);
        boolean opened = false;
        try {
            Zone zone = s.sink.jsBegin(new JsExecution(generation, sequence + 1, parent, s.frameId,
                    taskId, Thread.currentThread().threadId(), method, runtime));
            if (zone == null) return null;
            JsToken token = new JsToken(s, zone);
            JS.set(token);
            opened = true;
            return token;
        } catch (RuntimeException | LinkageError failure) {
            s.errors.incrementAndGet();
            return null;
        } finally {
            if (!opened) s.jsOpen.decrementAndGet();
            IN_SINK.remove();
        }
    }

    public static void jsExit(Object value, boolean exceptional) {
        if (!(value instanceof JsToken token) || JS.get() != token) return;
        long end = System.nanoTime();
        IN_SINK.set(Boolean.TRUE);
        try { token.zone.end(exceptional, end); }
        catch (RuntimeException | LinkageError failure) { token.session.errors.incrementAndGet(); }
        finally {
            JS.remove();
            token.session.jsOpen.decrementAndGet();
            IN_SINK.remove();
        }
    }

    public static Object gpuEnter(long generation, String label, String operation, Object commandBuffer, int[] arguments, boolean graphicsQueue, boolean timestamp) {
        Session s = active;
        if (!accepts(s, generation) || !s.options.gpu() || !s.selection.threadFilter().matches(Thread.currentThread())) return null;
        Depth state = DEPTH.get();
        long parent = state != null && state.session == s ? state.parent : 0;
        if (s.selection.rootClass() != null && parent == 0) return null;
        long sequence = s.gpuIds.getAndUpdate(n -> n < s.selection.budget() ? n + 1 : n);
        if (sequence >= s.selection.budget()) {
            s.gpuDropped.incrementAndGet();
            s.stopReason.compareAndSet(null, "GPU event budget");
            return null;
        }
        DrawContext draw = DRAW.get();
        if (draw != null && draw.session != s) draw = null;
        IN_SINK.set(Boolean.TRUE);
        try {
            Zone zone = s.sink.gpuBegin(new GpuRegion(generation, sequence + 1, parent,
                    s.frameId, System.nanoTime(), label, operation, arguments, commandBuffer,
                    draw == null ? null : draw.pipeline, draw == null ? null : draw.pass, graphicsQueue, timestamp));
            if (zone == null) return null;
            s.gpuOpen.incrementAndGet();
            return new GpuToken(s, zone);
        } catch (RuntimeException | LinkageError failure) {
            s.errors.incrementAndGet();
            return null;
        } finally { IN_SINK.remove(); }
    }

    public static void gpuExit(Object value, boolean exceptional) {
        if (!(value instanceof GpuToken token) || token.closed) return;
        token.closed = true;
        IN_SINK.set(Boolean.TRUE);
        try { token.zone.end(exceptional, System.nanoTime()); }
        catch (RuntimeException | LinkageError failure) { token.session.errors.incrementAndGet(); }
        finally {
            token.session.gpuOpen.decrementAndGet();
            IN_SINK.remove();
        }
    }

    public static void gpuBinding(long generation, String operation, Object commandBuffer, int bindPoint, long handle) {
        Session s = active;
        if (!accepts(s, generation) || !s.options.gpu()) return;
        IN_SINK.set(Boolean.TRUE);
        try { s.sink.gpuBinding(operation, commandBuffer, bindPoint, handle); }
        catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
        finally { IN_SINK.remove(); }
    }

    public static void gpuCommandBuffer(Object commandBuffer, long generation) {
        Session s = active;
        if (!accepts(s, generation) || !s.options.gpu()) return;
        IN_SINK.set(Boolean.TRUE);
        try { s.sink.gpuCommandBuffer(commandBuffer); }
        catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
        finally { IN_SINK.remove(); }
    }

    public static void gpuEnqueued(long generation, Object submission, Object commandBuffer, int stage) {
        Session s = active;
        if (s == null || s.generation != generation || !s.options.gpu() || IN_SINK.get() != null
                || (s.options.trigger() != null && s.triggerMark == null)) return;
        IN_SINK.set(Boolean.TRUE);
        try { s.sink.gpuEnqueued(submission, commandBuffer, stage); }
        catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
        finally { IN_SINK.remove(); }
    }

    public static void gpuSemaphore(long generation, Object submission, int stage, long semaphore, long value, long stageMask, boolean signal) {
        Session s = active;
        if (s == null || s.generation != generation || !s.options.gpu() || IN_SINK.get() != null
                || (s.options.trigger() != null && s.triggerMark == null)) return;
        IN_SINK.set(Boolean.TRUE);
        try { s.sink.gpuSemaphore(submission, stage, semaphore, value, stageMask, signal); }
        catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
        finally { IN_SINK.remove(); }
    }

    public static void gpuSubmitResult(long generation, Object submission, Object queue, int result) {
        Session s = active;
        if (s == null || s.generation != generation || !s.options.gpu() || IN_SINK.get() != null
                || (s.options.trigger() != null && s.triggerMark == null)) return;
        IN_SINK.set(Boolean.TRUE);
        try { s.sink.gpuSubmitResult(submission, queue, result); }
        catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
        finally { IN_SINK.remove(); }
    }

    public static void gpuBackendClosed(long generation, Object backend) {
        Session s = active;
        if (s == null || s.generation != generation || !s.options.gpu() || IN_SINK.get() != null) return;
        IN_SINK.set(Boolean.TRUE);
        try { s.sink.gpuBackendClosed(backend); }
        catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
        finally { IN_SINK.remove(); }
    }

    public static void taskReserved(Object identity, long generation) {
        reserveTask(identity, generation);
    }

    private static boolean reserveTask(Object identity, long generation) {
        Session s = active;
        if (!accepts(s, generation)) return false;
        Depth depth = DEPTH.get();
        long parent = depth != null && depth.session == s ? depth.parent : 0;
        TaskToken current = TASK.get();
        if (s.selection.rootClass() != null && parent == 0 && (current == null || current.session != s)) return false;
        synchronized (s.pendingTasks) {
            if (active != s || !s.accepting()) return false;
            if (s.pendingTasks.size() >= MAX_PENDING_TASKS || s.taskIds.get() >= s.selection.budget()) {
                s.taskDropped.incrementAndGet(); return false;
            }
            TaskLink link = new TaskLink(generation, s.taskIds.incrementAndGet(), parent, s.frameId,
                    Thread.currentThread().threadId(), System.nanoTime());
            s.pendingTasks.put(identity, link);
            if (s.knownTasks.size() < MAX_PENDING_TASKS) s.knownTasks.put(identity, link);
            else s.taskIdentityDropped.incrementAndGet();
            return true;
        }
    }

    public static Runnable wrapScriptTask(long generation, Runnable delegate) {
        if (delegate == null || !accepts(active, generation)) return delegate;
        ScriptTask task = new ScriptTask(generation, delegate);
        return reserveTask(task, generation) ? task : delegate;
    }

    public static void scriptTaskSubmitted(long generation, Object task, boolean accepted) {
        if (!accepted && task instanceof ScriptTask wrapper && wrapper.generation == generation)
            taskCancelled(task, generation);
    }

    private static final class ScriptTask implements Runnable {
        final long generation;
        final Runnable delegate;
        ScriptTask(long generation, Runnable delegate) { this.generation = generation; this.delegate = delegate; }
        @Override public void run() {
            Object token = taskDispatched(generation, this);
            boolean exceptional = true;
            try {
                delegate.run();
                exceptional = false;
            } finally { taskFinished(token, exceptional); }
        }
    }

    public static Object taskDispatched(long generation, Object identity) {
        Session s = active;
        if (!accepts(s, generation)) return null;
        TaskLink link;
        synchronized (s.pendingTasks) {
            if (active != s) return null;
            link = s.pendingTasks.remove(identity);
        }
        if (link == null) return null;
        TaskToken token = new TaskToken(s, link, System.nanoTime(), TASK.get());
        TASK.set(token);
        s.taskDispatched.incrementAndGet();
        s.taskOpen.incrementAndGet();
        return token;
    }

    public static void taskFinished(Object value, boolean exceptional) {
        if (!(value instanceof TaskToken token) || token.closed) return;
        token.closed = true;
        Session s = token.session;
        try {
            if (active == s) emitTask(s, new TaskExecution(token.link, Thread.currentThread().threadId(),
                    token.dispatchNanos, System.nanoTime(), exceptional ? TaskOutcome.EXCEPTION : TaskOutcome.RETURNED));
            s.taskCompleted.incrementAndGet();
        } finally {
            s.taskOpen.decrementAndGet();
            if (TASK.get() == token) {
                if (token.previous == null) TASK.remove(); else TASK.set(token.previous);
            }
        }
    }

    public static void taskCancelled(Object identity, long generation) {
        Session s = active;
        if (s == null || s.generation != generation || IN_SINK.get() != null) return;
        TaskLink link;
        synchronized (s.pendingTasks) { link = s.pendingTasks.remove(identity); }
        if (link == null) return;
        s.taskCancelled.incrementAndGet();
        if (active == s) emitTask(s, new TaskExecution(link, -1, -1, System.nanoTime(), TaskOutcome.CANCELLED_BEFORE_DISPATCH));
    }

    public static Object taskAwaitBegin(long generation, Object identity) {
        Session s = active;
        if (!accepts(s, generation)) return null;
        TaskLink link;
        synchronized (s.pendingTasks) { link = s.knownTasks.get(identity); }
        long id = s.awaitIds.incrementAndGet();
        if (id > s.selection.budget()) { s.awaitDropped.incrementAndGet(); return null; }
        Depth depth = DEPTH.get();
        long parent = depth != null && depth.session == s ? depth.parent : 0;
        s.taskOpen.incrementAndGet();
        return new AwaitToken(s, id, link == null ? 0 : link.id(), parent, s.frameId,
                Thread.currentThread().threadId(), System.nanoTime());
    }

    public static void taskAwaitEnd(Object token, boolean exceptional) {
        if (!(token instanceof AwaitToken t) || t.closed) return;
        t.closed = true;
        Session s = t.session;
        long end = System.nanoTime();
        try {
            if (active != s) return;
            IN_SINK.set(Boolean.TRUE);
            try { s.sink.taskAwait(new TaskAwait(s.generation, t.id, t.task, t.parent, t.frame,
                    t.thread, t.start, end, exceptional)); }
            catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
            finally { IN_SINK.remove(); }
        } finally { s.taskOpen.decrementAndGet(); }
    }

    private static final class AwaitToken {
        final Session session;
        final long id, task, parent, frame, thread, start;
        boolean closed;
        AwaitToken(Session session, long id, long task, long parent, long frame, long thread, long start) {
            this.session = session; this.id = id; this.task = task; this.parent = parent;
            this.frame = frame; this.thread = thread; this.start = start;
        }
    }

    private static void emitTask(Session s, TaskExecution execution) {
        IN_SINK.set(Boolean.TRUE);
        try { s.sink.task(execution); }
        catch (RuntimeException | LinkageError failure) { s.errors.incrementAndGet(); }
        finally { IN_SINK.remove(); }
    }

    private static boolean accepts(Session s, long generation) {
        return s != null && s.generation == generation && IN_SINK.get() == null && s.accepting();
    }

    private static final class Depth {
        final Session session;
        int depth;
        long parent;
        Depth(Session session) { this.session = session; }
    }
    private static final class Token {
        final Depth state;
        final long parent;
        final Zone zone;
        boolean closed;
        Token(Depth state, long parent, Zone zone) { this.state = state; this.parent = parent; this.zone = zone; }
    }
    private record JsToken(Session session, Zone zone) {}
    private static final class GpuToken {
        final Session session;
        final Zone zone;
        boolean closed;
        GpuToken(Session session, Zone zone) { this.session = session; this.zone = zone; }
    }
    private static final class TaskToken {
        final Session session;
        final TaskLink link;
        final long dispatchNanos;
        final TaskToken previous;
        boolean closed;
        TaskToken(Session session, TaskLink link, long dispatchNanos, TaskToken previous) {
            this.session = session; this.link = link; this.dispatchNanos = dispatchNanos; this.previous = previous;
        }
    }
    private static final class Session {
        final long generation;
        final Selection selection;
        final CaptureOptions options;
        final Sink sink;
        final long startNanos = System.nanoTime();
        volatile TriggerMark triggerMark;
        private long previousFrameNanos, previousFrameThread, previousFrameId = -1;
        private boolean previousFrameSeen;
        final AtomicReference<String> stopReason = new AtomicReference<>();
        volatile long frameId = -1;
        final IdentityHashMap<Object, TaskLink> pendingTasks = new IdentityHashMap<>();
        // TaskScope.Task has identity equality. Completed tasks may still be awaited by their holder.
        final WeakHashMap<Object, TaskLink> knownTasks = new WeakHashMap<>();
        final AtomicLong jsIds = new AtomicLong(), jsDropped = new AtomicLong(), jsNested = new AtomicLong(), jsOpen = new AtomicLong();
        final AtomicLong awaitIds = new AtomicLong(), awaitDropped = new AtomicLong(), taskIdentityDropped = new AtomicLong();
        final AtomicLong taskIds = new AtomicLong(), taskDispatched = new AtomicLong(), taskCompleted = new AtomicLong(),
                taskCancelled = new AtomicLong(), taskDropped = new AtomicLong(), taskUnresolved = new AtomicLong(), taskOpen = new AtomicLong();
        final AtomicLong entered = new AtomicLong(), completed = new AtomicLong(),
                exceptional = new AtomicLong(), dropped = new AtomicLong(), errors = new AtomicLong(),
                open = new AtomicLong(), frames = new AtomicLong(), depthExcluded = new AtomicLong(),
                gpuOpen = new AtomicLong(), gpuIds = new AtomicLong(), gpuDropped = new AtomicLong();
        Session(long generation, Selection selection, CaptureOptions options, Sink sink) {
            this.generation = generation; this.selection = selection; this.options = options; this.sink = sink;
        }
        String mode() {
            TriggerMark mark = triggerMark;
            return options.trigger() == null ? "immediate" : mark == null ? "armed" : "triggered:" + mark.reason()
                    + ", triggerFrame=" + mark.frame() + ", triggerNs=" + mark.nanos()
                    + ", postFrames=" + Math.max(0, frames.get() - mark.presented());
        }
        boolean observing() {
            if (stopReason.get() != null) return false;
            TriggerMark mark = triggerMark;
            boolean armed = options.trigger() != null && mark == null;
            long origin = mark == null ? startNanos : mark.nanos();
            int limit = armed ? options.trigger().armSeconds() : options.seconds();
            if (System.nanoTime() - origin >= limit * 1_000_000_000L) {
                stopReason.compareAndSet(null, armed ? "arm timeout (no trigger)" : "time limit");
                return false;
            }
            return true;
        }
        boolean accepting() {
            return (options.trigger() == null || triggerMark != null) && observing();
        }
        synchronized boolean trigger(long now, long interval, String reason) {
            if (active != this || options.trigger() == null || triggerMark != null || !observing()) return false;
            TriggerMark mark = new TriggerMark(generation, frameId, frames.get(), now, interval,
                    options.trigger().frameThresholdNanos(), options.trigger().preSeconds(), options.seconds(), reason);
            IN_SINK.set(Boolean.TRUE);
            try { sink.triggered(mark); }
            catch (RuntimeException | LinkageError failure) { errors.incrementAndGet(); }
            finally { IN_SINK.remove(); }
            triggerMark = mark;
            return true;
        }
        synchronized void presented(long now, long count) {
            long thread = Thread.currentThread().threadId();
            TriggerMark mark = triggerMark;
            if (options.trigger() != null && mark == null) {
                long interval = now - previousFrameNanos;
                boolean consecutive = previousFrameSeen && previousFrameThread == thread
                        && frameId >= 0 && frameId != previousFrameId && interval > 0;
                previousFrameNanos = now;
                previousFrameThread = thread;
                previousFrameId = frameId;
                previousFrameSeen = true;
                if (consecutive && interval >= options.trigger().frameThresholdNanos()) trigger(now, interval, "frame threshold");
                return;
            }
            long postCount = mark == null ? count : count - mark.presented();
            if (options.frames() > 0 && postCount >= options.frames())
                stopReason.compareAndSet(null, "frame limit");
        }
    }
}

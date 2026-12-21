/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiAnimationCommandSession;
import combatant.client.render.engine.renderer.ui.runtime.core.UiFloatTimeline;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.runtime.animation.transport.AnimationCommandMailbox;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Owner-side exchange for a single acknowledged script publication. Only the detached endpoint
 * crosses to the V8 lane; neither native target capabilities nor the router cross threads.
 * A new committed tree requires a new session. Closing discards queued packets and returns
 * receipt ownership; native playback itself remains document-owned.
 */
public final class UiScriptAnimationSession implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final UiScriptRenderResult.Publication publication;
    private final UiAnimationCommandSession router;
    private final Endpoint endpoint;
    private final int slots;
    private UiRuntime runtime;
    private BooleanSupplier current;
    private boolean closed;

    /** Lane-facing capability: no native owner, target or borrowed buffer is exposed. */
    public static final class Endpoint {
        private final long sessionId;
        private final AnimationCommandMailbox exchange;
        private volatile boolean failed;

        private Endpoint(long sessionId, AnimationCommandMailbox exchange) {
            this.sessionId = sessionId;
            this.exchange = exchange;
        }

        public long sessionId() { return sessionId; }
        public boolean isClosed() { return failed || exchange.isClosed(); }
        void fail() { failed = true; }
        public int maxInputBytes() { return exchange.maxInputBytes(); }
        public int maxOutputBytes() { return exchange.maxOutputBytes(); }

        /** Packet bytes are copied before returning; zero indicates backpressure. */
        public long offer(AnimationCommandMailbox.Kind kind, ByteBuffer source) {
            if (failed) throw new IllegalStateException("Animation endpoint failed");
            return exchange.offer(kind, source);
        }

        /** Destination remains producer-owned. A too-small destination does not consume a reply. */
        public AnimationCommandMailbox.Poll poll(ByteBuffer destination, AnimationCommandMailbox.Response response) {
            if (failed) return AnimationCommandMailbox.Poll.CLOSED;
            return exchange.poll(destination, response);
        }
    }

    UiScriptAnimationSession(UiRuntime runtime, UiScriptRenderResult.Publication publication,
                             BooleanSupplier current, Thread lane, int routes, int commands,
                             int slots, int inputBytes, int outputBytes) {
        this.runtime = Objects.requireNonNull(runtime);
        this.publication = Objects.requireNonNull(publication);
        this.current = Objects.requireNonNull(current);
        this.slots = slots;
        Objects.requireNonNull(lane);
        if (publication.generation() <= 0 || publication.instance() <= 0 || publication.revision() <= 0
                || !current.getAsBoolean()) throw new IllegalStateException("No acknowledged animation publication");
        router = new UiAnimationCommandSession(routes, commands);
        try {
            endpoint = new Endpoint(router.sessionId(), router.openMailbox(lane, slots, inputBytes, outputBytes));
        } catch (RuntimeException | Error failure) {
            router.close();
            throw failure;
        }
    }

    public UiScriptRenderResult.Publication publication() { return publication; }

    /** Owner obtains this once and passes only the endpoint to the designated lane. */
    public Endpoint endpoint() { requireCurrent(); return endpoint; }

    /** Trusted Java admission for a property in this document's current native tree. */
    public UiAnimationCommandSession.Address registerScalarTarget(UiNode node, String property, long nowNanos) {
        requireCurrent();
        return router.registerScalarTarget(runtime, node, property, nowNanos);
    }

    /** Trusted Java admission for the ordered targets of a compiled timeline. */
    public UiAnimationCommandSession.Address registerTimelineTargets(List<UiFloatTimeline.Target> targets, long nowNanos) {
        requireCurrent();
        return router.registerTimelineTargets(runtime, targets, nowNanos);
    }

    boolean isCurrent() {
        requireOwner();
        if (closed) return false;
        if (endpoint.isClosed() || !current.getAsBoolean()) {
            close();
            return false;
        }
        return true;
    }

    /** Called at an owner boundary before layout; no V8 execution or callbacks on this thread. */
    int pump(long nowNanos) {
        if (!isCurrent()) return 0;
        try {
            return router.pumpMailbox(slots, nowNanos);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    private void requireCurrent() {
        if (!isCurrent()) throw new IllegalStateException("Animation publication retired");
    }

    private void requireOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Animation document owner required");
    }

    @Override public void close() {
        requireOwner();
        if (closed) return;
        closed = true;
        try {
            router.close();
        } finally {
            runtime = null;
            current = null;
        }
    }
}

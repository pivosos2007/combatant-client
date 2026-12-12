/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.events;

import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureExecution;
import combatant.client.util.logging.DebugLog;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

/**
 * Dispatches {@link EventHandler} methods registered to an event type or its superclass.
 * Handlers of the concrete type run before handlers of each superclass, with
 * descending priority within each type. Ownership gating and failure reporting are
 * supplied via {@link ListenerPolicy} so the bus stays decoupled from feature types.
 */
public final class EventBus {
    private static final Subscriber[] EMPTY_SUBSCRIBERS = new Subscriber[0];
    private static final Comparator<Subscriber> PRIORITY =
            Comparator.comparingInt((Subscriber sub) -> sub.priority).reversed();

    /**
     * Controls listener precheck/dispatch gating and failure reporting for a registered listener.
     */
    public record ListenerPolicy(
            BooleanSupplier precheckActive,
            BooleanSupplier dispatchActive,
            BiConsumer<String, Throwable> failureHandler
    ) {
        public ListenerPolicy {
            Objects.requireNonNull(precheckActive, "precheckActive");
            Objects.requireNonNull(dispatchActive, "dispatchActive");
            Objects.requireNonNull(failureHandler, "failureHandler");
        }

        /** Default policy for standalone services isolated through {@link FailureExecution}. */
        public static ListenerPolicy isolated(Object owner) {
            Objects.requireNonNull(owner, "owner");
            String componentName = owner.getClass().getSimpleName();
            return new ListenerPolicy(
                    () -> true,
                    () -> ErrorHandler.canRun(owner),
                    (phase, cause) -> FailureExecution.reportComponent(
                            owner, componentName, phase, cause, FailureBoundary.ISOLATE)
            );
        }
    }

    private final Object lock = new Object();

    private final Reference2ObjectOpenHashMap<Class<?>, Subscriber[]> exactHandlers = new Reference2ObjectOpenHashMap<>();
    /*
     * Registration mutates exactHandlers under lock and invalidates dispatchCache.
     * Flattened subscriber arrays are immutable once published, so dispatch can read
     * cached arrays without acquiring the registration lock.
     */
    private final ConcurrentHashMap<Class<?>, Subscriber[]> dispatchCache = new ConcurrentHashMap<>();
    private final Reference2ObjectOpenHashMap<Object, Subscriber[]> ownerIndex = new Reference2ObjectOpenHashMap<>();

    private static Subscriber[] append(Subscriber[] old, Subscriber sub) {
        Subscriber[] next = Arrays.copyOf(old, old.length + 1);
        next[old.length] = sub;
        return next;
    }

    private static Subscriber[] remove(Subscriber[] old, Subscriber sub) {
        int index = -1;
        for (int i = 0; i < old.length; i++) {
            if (old[i] == sub) {
                index = i;
                break;
            }
        }

        if (index < 0) return old;
        if (old.length == 1) return EMPTY_SUBSCRIBERS;

        Subscriber[] next = new Subscriber[old.length - 1];
        System.arraycopy(old, 0, next, 0, index);
        System.arraycopy(old, index + 1, next, index, old.length - index - 1);
        return next;
    }

    private static void sortSubscribers(Subscriber[] subscribers) {
        Arrays.sort(subscribers, PRIORITY);
    }

    /** Registers a standalone listener under the default isolated component policy. */
    public AutoCloseable register(Object listener) {
        if (listener == null) return () -> {};
        return register(listener, ListenerPolicy.isolated(listener));
    }

    /** Registers a listener with explicit gating and failure-reporting callbacks. */
    public AutoCloseable register(Object listener, ListenerPolicy policy) {
        if (listener == null) return () -> {};
        Objects.requireNonNull(policy, "policy");

        synchronized (lock) {
            if (ownerIndex.containsKey(listener)) return () -> unregister(listener);

            Subscriber[] subs = scan(listener, policy);
            if (subs.length == 0) return () -> {};

            ownerIndex.put(listener, subs);
            for (Subscriber sub : subs) {
                Subscriber[] old = exactHandlers.get(sub.eventType);
                if (old == null) old = EMPTY_SUBSCRIBERS;
                Subscriber[] next = append(old, sub);
                sortSubscribers(next);
                exactHandlers.put(sub.eventType, next);
            }

            dispatchCache.clear();
        }
        return () -> unregister(listener);
    }

    public void unregister(Object listener) {
        if (listener == null) return;

        synchronized (lock) {
            Subscriber[] subs = ownerIndex.remove(listener);
            if (subs == null || subs.length == 0) return;

            for (Subscriber sub : subs) {
                Subscriber[] old = exactHandlers.get(sub.eventType);
                if (old == null || old.length == 0) continue;

                Subscriber[] next = remove(old, sub);
                if (next.length == 0) {
                    exactHandlers.remove(sub.eventType);
                } else {
                    exactHandlers.put(sub.eventType, next);
                }
            }

            dispatchCache.clear();
        }
    }

    /**
     * Returns whether the event type or any of its superclasses has a subscriber
     * whose precheck gate is active. Does not invoke subscribers.
     */
    public boolean hasListeners(Class<? extends Event> eventType) {
        for (Subscriber sub : subscribersFor(eventType)) {
            if (sub.policy.precheckActive().getAsBoolean()) return true;
        }
        return false;
    }

    /**
     * Dispatches an event to matching subscribers on the calling thread.
     * If the client runtime gate is closed, returns the event without dispatching.
     *
     * @return the same event instance, or {@code null} for null input
     */
    public <T extends Event> T post(T event) {
        if (event == null) return null;
        if (!RuntimeGate.canRunClientLogic()) return event;

        Subscriber[] subscribers = subscribersFor(event.getClass());
        dispatch(event, subscribers);
        return event;
    }

    private static void dispatch(Event event, Subscriber[] subscribers) {
        for (Subscriber sub : subscribers) {
            if (!sub.policy.dispatchActive().getAsBoolean()) continue;

            try {
                sub.invoker.invoke(event);
            } catch (Throwable t) {
                FailureBoundary.requireRecoverable(t);
                sub.policy.failureHandler().accept("event " + sub.describe(), t);
            }
        }
    }

    public void clear() {
        synchronized (lock) {
            exactHandlers.clear();
            dispatchCache.clear();
            ownerIndex.clear();
        }
    }

    public int listenerCount() {
        synchronized (lock) {
            return ownerIndex.size();
        }
    }

    private Subscriber[] scan(Object listener, ListenerPolicy policy) {
        List<Subscriber> out = new ArrayList<>();
        Class<?> cls = listener.getClass();

        for (Method method : cls.getDeclaredMethods()) {
            if (!method.isAnnotationPresent(EventHandler.class)) continue;

            Class<?>[] params = method.getParameterTypes();
            if (params.length != 1) continue;
            if (!Event.class.isAssignableFrom(params[0])) continue;

            EventHandler meta = method.getAnnotation(EventHandler.class);
            method.setAccessible(true);

            @SuppressWarnings("unchecked")
            Class<? extends Event> eventType = (Class<? extends Event>) params[0];

            EventInvoker invoker = createInvoker(listener, method);
            out.add(new Subscriber(listener, policy, method, invoker, eventType, meta.priority()));
        }

        return out.toArray(Subscriber[]::new);
    }

    private EventInvoker createInvoker(Object listener, Method method) {
        method.setAccessible(true);
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            MethodHandle handle = lookup.unreflect(method).bindTo(listener)
                    .asType(MethodType.methodType(void.class, Event.class));
            return event -> {
                handle.invokeExact(event);
            };
        } catch (Throwable t) {
            DebugLog.error("Failed to create MethodHandle event invoker, falling back to reflection: %s", t,
                    listener.getClass().getName() + "#" + method.getName());
            return event -> method.invoke(listener, event);
        }
    }

    private Subscriber[] subscribersFor(Class<?> eventType) {
        if (eventType == null) return EMPTY_SUBSCRIBERS;

        Subscriber[] cached = dispatchCache.get(eventType);
        if (cached != null) return cached;

        synchronized (lock) {
            cached = dispatchCache.get(eventType);
            if (cached != null) return cached;

            Subscriber[] built = buildFlattenedSubscribers(eventType);
            dispatchCache.put(eventType, built);
            return built;
        }
    }

    private Subscriber[] buildFlattenedSubscribers(Class<?> eventType) {
        int total = 0;

        Class<?> type = eventType;
        while (type != null && Event.class.isAssignableFrom(type)) {
            Subscriber[] exact = exactHandlers.get(type);
            if (exact != null) total += exact.length;
            type = type.getSuperclass();
        }

        if (total == 0) return EMPTY_SUBSCRIBERS;

        Subscriber[] out = new Subscriber[total];
        int offset = 0;

        type = eventType;
        while (type != null && Event.class.isAssignableFrom(type)) {
            Subscriber[] exact = exactHandlers.get(type);
            if (exact != null && exact.length > 0) {
                System.arraycopy(exact, 0, out, offset, exact.length);
                offset += exact.length;
            }
            type = type.getSuperclass();
        }

        return out;
    }

    @FunctionalInterface
    private interface EventInvoker {
        void invoke(Event event) throws Throwable;
    }

    private static final class Subscriber {
        final Object owner;
        final ListenerPolicy policy;
        final Method method;
        final EventInvoker invoker;
        final Class<? extends Event> eventType;
        final int priority;
        final String description;

        Subscriber(Object owner,
                   ListenerPolicy policy,
                   Method method,
                   EventInvoker invoker,
                   Class<? extends Event> eventType,
                   int priority) {
            this.owner = owner;
            this.policy = policy;
            this.method = method;
            this.invoker = invoker;
            this.eventType = eventType;
            this.priority = priority;
            this.description = owner.getClass().getName() + "#" + method.getName();
        }

        String describe() {
            return description;
        }
    }
}

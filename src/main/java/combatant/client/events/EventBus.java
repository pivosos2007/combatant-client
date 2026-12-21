/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.events;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureExecution;

import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.util.logging.DebugLog;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

/**
 * Dispatches {@link EventHandler} methods registered to an event type or its superclass.
 * Handlers of the concrete type run before handlers of each superclass, with
 * descending priority within each type. Callers supply the owner active gate,
 * isolation key and failure boundary at registration; dispatch runs on the posting thread.
 */
public final class EventBus {
    private static final Subscriber[] EMPTY_SUBSCRIBERS = new Subscriber[0];
    private static final Comparator<Subscriber> PRIORITY =
            Comparator.comparingInt((Subscriber sub) -> sub.priority).reversed();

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

    public void register(Object listener) {
        register(listener, listener, null, null, FailureBoundary.ISOLATE);
    }

    /** Registers a listener gated by an {@link OwnerScope}'s lifetime and failure reporting. */
    public void register(OwnerScope owner, Object listener) {
        if (owner == null) {
            register(listener);
            return;
        }
        register(listener, owner, owner::isActive,
                (phase, cause) -> {
                    Throwable actual = FailureBoundary.unwrap(cause);
                    RuntimeException runtime = actual instanceof RuntimeException r
                            ? r : new IllegalStateException("Event handler failed: " + phase, actual);
                    owner.reportFailure(phase, runtime);
                },
                FailureBoundary.ISOLATE);
    }

    /**
     * Registers a listener with an explicit isolation key, active gate, failure reporter, and boundary.
     */
    public void register(Object listener,
                         Object isolationKey,
                         BooleanSupplier activeGate,
                         BiConsumer<String, Throwable> failureReporter,
                         FailureBoundary boundary) {
        if (listener == null) return;
        Object key = isolationKey != null ? isolationKey : listener;
        FailureBoundary effectiveBoundary = boundary != null ? boundary : FailureBoundary.ISOLATE;

        synchronized (lock) {
            if (ownerIndex.containsKey(listener)) return;

            Subscriber[] subs = scan(listener, key, activeGate, failureReporter, effectiveBoundary);
            if (subs.length == 0) return;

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
    }

    public void unregister(Object listener) {
        if (listener == null) return;

        synchronized (lock) {
            Subscriber[] subs = ownerIndex.remove(listener);
            if (subs == null || subs.length == 0) return;

            for (Subscriber sub : subs) {
                sub.active = false;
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
     * Returns whether {@link #post(Event)} could currently dispatch the event type or
     * one of its superclasses to a subscriber. Applies the same runtime, module and
     * isolation gates as dispatch; it does not invoke subscribers.
     */
    public boolean hasListeners(Class<? extends Event> eventType) {
        if (!RuntimeGate.canRunClientLogic()) return false;
        for (Subscriber sub : subscribersFor(eventType)) {
            if (canDispatch(sub)) return true;
        }
        return false;
    }

    /**
     * Dispatches an event to matching subscribers on the calling thread.
     * If the client runtime gate is closed, returns the event without dispatching.
     * Failure handling follows the subscriber's registered isolation boundary.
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

    private static boolean canDispatch(Subscriber sub) {
        if (!sub.active) return false;
        if (sub.activeGate != null && !sub.activeGate.getAsBoolean()) return false;
        if (sub.boundary == FailureBoundary.ISOLATE && !ErrorHandler.canRun(sub.isolationKey)) return false;
        return true;
    }

    private static void dispatch(Event event, Subscriber[] subscribers) {
        for (Subscriber sub : subscribers) {
            if (!RuntimeGate.canRunClientLogic()) break;
            if (!canDispatch(sub)) continue;

            try {
                sub.invoker.invoke(event);
            } catch (Throwable t) {
                handleFailure(sub, t);
            }
        }
    }

    private static void handleFailure(Subscriber sub, Throwable cause) {
        FailureBoundary.requireRecoverable(cause);
        if (sub.failureReporter != null) {
            sub.failureReporter.accept("event " + sub.describe(), cause);
        } else if (sub.boundary == FailureBoundary.ISOLATE) {
            FailureExecution.reportComponent(sub.isolationKey, sub.owner.getClass().getSimpleName(),
                    "event " + sub.describe(), cause, FailureBoundary.ISOLATE);
        } else {
            // Non-isolated listeners may not have reversible state. Do not quarantine
            // an entire shared service or claim that its state has been recovered.
            Throwable actual = FailureBoundary.unwrap(cause);
            DebugLog.error("Event handler failed: %s", actual, sub.describe());
            if (actual instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException("Unisolated event handler failed: " + sub.describe(), actual);
        }
    }

    public void clear() {
        synchronized (lock) {
            for (Subscriber[] subs : ownerIndex.values()) {
                for (Subscriber sub : subs) {
                    sub.active = false;
                }
            }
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

    private Subscriber[] scan(Object listener,
                              Object isolationKey,
                              BooleanSupplier activeGate,
                              BiConsumer<String, Throwable> failureReporter,
                              FailureBoundary boundary) {
        List<Subscriber> out = new ArrayList<>();
        Set<HandlerSignature> seen = new HashSet<>();

        for (Class<?> cls = listener.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (Method method : cls.getDeclaredMethods()) {
                if (!Modifier.isPrivate(method.getModifiers())
                        && !seen.add(new HandlerSignature(method.getName(), Arrays.asList(method.getParameterTypes())))) {
                    continue;
                }
                if (method.isBridge() || method.isSynthetic()) continue;
                if (!method.isAnnotationPresent(EventHandler.class)) continue;

                Class<?>[] params = method.getParameterTypes();
                if (params.length != 1) {
                    throw new IllegalArgumentException("@EventHandler requires exactly one Event parameter: "
                            + describe(listener, method));
                }
                if (!Event.class.isAssignableFrom(params[0])) {
                    throw new IllegalArgumentException("@EventHandler parameter must be an Event subclass: "
                            + describe(listener, method));
                }
                if (method.getReturnType() != void.class) {
                    throw new IllegalArgumentException("@EventHandler method must return void: "
                            + describe(listener, method));
                }
                if (Modifier.isAbstract(method.getModifiers())) {
                    throw new IllegalArgumentException("@EventHandler method must not be abstract: "
                            + describe(listener, method));
                }

                EventHandler meta = method.getAnnotation(EventHandler.class);
                method.setAccessible(true);

                @SuppressWarnings("unchecked")
                Class<? extends Event> eventType = (Class<? extends Event>) params[0];

                EventInvoker invoker = createInvoker(listener, method);
                out.add(new Subscriber(listener, isolationKey, activeGate, failureReporter,
                        boundary, method, invoker, eventType, meta.priority()));
            }
        }

        return out.toArray(Subscriber[]::new);
    }

    private record HandlerSignature(String name, List<Class<?>> parameterTypes) {
    }

    private static String describe(Object listener, Method method) {
        return listener.getClass().getName() + "#" + method.getName();
    }

    private EventInvoker createInvoker(Object listener, Method method) {
        method.setAccessible(true);
        boolean isStatic = Modifier.isStatic(method.getModifiers());
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            // Adapt the method handle once to the Event signature used by invokeExact.
            MethodHandle raw = lookup.unreflect(method);
            MethodHandle handle = (isStatic ? raw : raw.bindTo(listener))
                    .asType(MethodType.methodType(void.class, Event.class));
            return event -> {
                handle.invokeExact(event);
            };
        } catch (Throwable t) {
            DebugLog.error("Failed to create MethodHandle event invoker, falling back to reflection: %s", t,
                    listener.getClass().getName() + "#" + method.getName());
            Object target = isStatic ? null : listener;
            return event -> method.invoke(target, event);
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
        final Object isolationKey;
        final BooleanSupplier activeGate;
        final BiConsumer<String, Throwable> failureReporter;
        final FailureBoundary boundary;
        final Method method;
        final EventInvoker invoker;
        final Class<? extends Event> eventType;
        final int priority;
        final String description;
        volatile boolean active = true;

        Subscriber(Object owner,
                   Object isolationKey,
                   BooleanSupplier activeGate,
                   BiConsumer<String, Throwable> failureReporter,
                   FailureBoundary boundary,
                   Method method,
                   EventInvoker invoker,
                   Class<? extends Event> eventType,
                   int priority) {
            this.owner = owner;
            this.isolationKey = isolationKey;
            this.activeGate = activeGate;
            this.failureReporter = failureReporter;
            this.boundary = boundary;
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

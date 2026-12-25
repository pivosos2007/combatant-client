/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on LiquidBounce
 * (https://github.com/CCBlueX/LiquidBounce).
 * Copyright (c) 2015-2026 CCBlueX.
 *
 * LiquidBounce portions are licensed under GPLv3-or-later.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.util.time;

import net.minecraft.util.Mth;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.Modules;
import combatant.client.runtime.RuntimeGate;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Arbitrates temporary timer-speed requests. Greater priority wins; ties prefer the newest
 * request. Submitting for an existing provider replaces its request using normal map key equality.
 *
 * <p>Request mutation, selection and expiry are serialized on this instance. Lifetimes advance
 * on game-tick callbacks, not elapsed wall time. World replacement and disconnect reset every
 * outstanding request so state cannot outlive the level that produced it.</p>
 */
public final class TimerController {
    public static final TimerController INSTANCE = new TimerController();

    public static final int NOT_IMPORTANT = 0;
    public static final int NORMAL = 100;
    public static final int IMPORTANT_FOR_USAGE_1 = 1000;
    public static final int IMPORTANT_FOR_USAGE_2 = 2000;
    public static final int IMPORTANT_FOR_PLAYER_LIFE = 10000;

    private final Map<Object, Request> requests = new LinkedHashMap<>();
    private long sequence;

    private TimerController() {
    }

    /** @return the shared controller's selected multiplier, or 1 without requests */
    public static float getTimerSpeed() {
        return INSTANCE.activeTimerSpeed();
    }

    /** Submits or replaces a shared request with the default interval of one tick.
     * @param timerSpeed multiplier, normalized by {@link #request}
     * @param priority arbitration priority; greater values win
     * @param provider request key; null shares the reserved {@code TimerController.class} key
     */
    public static void requestTimerSpeed(float timerSpeed, int priority, Object provider) {
        requestTimerSpeed(timerSpeed, priority, provider, 1);
    }

    /** Submits or replaces a shared request.
     * @param timerSpeed multiplier, normalized by {@link #request}
     * @param priority arbitration priority; greater values win
     * @param provider request key; null shares the reserved {@code TimerController.class} key
     * @param resetAfterTicks interval defined by {@link #request}
     */
    public static void requestTimerSpeed(float timerSpeed, int priority, Object provider, int resetAfterTicks) {
        INSTANCE.request(provider, timerSpeed, priority, resetAfterTicks);
    }

    /** Removes a shared request using the same key as submission.
     * @param provider request key, including the null alias
     */
    public static void clear(Object provider) {
        INSTANCE.clearProvider(provider);
    }

    private static float sanitize(float timerSpeed) {
        if (Float.isNaN(timerSpeed) || Float.isInfinite(timerSpeed)) {
            return 1.0f;
        }
        return Math.clamp(timerSpeed, 0.1f, 20.0f);
    }

    private static boolean isProviderActive(Object provider) {
        Module module = null;
        if (provider instanceof Module instance) {
            module = instance;
        } else if (provider instanceof Class<?> type && Module.class.isAssignableFrom(type)) {
            module = Modules.get((Class<? extends Module>) type);
        }
        return module == null || module.isEnabled();
    }

    /** Advances all lifetimes once; the event payload is unused. */
    @EventHandler(priority = 10000)
    public void onTick(GameTickEvent event) {
        tick();
    }

    /** Drops requests belonging to a level or connection that is being left. */
    @EventHandler
    public void onWorldChange(WorldChangeEvent event) {
        reset();
    }

    /**
     * Replaces the request for the normalized key and renews its lifetime. A request survives
     * {@code max(0, resetAfterTicks)} subsequent callbacks and expires on the following callback,
     * even if another request has higher priority.
     * @param provider request key; null shares the reserved {@code TimerController.class} key
     * @param timerSpeed finite multiplier clamped to [0.1, 20], or 1 for non-finite inputs
     * @param priority arbitration priority; greater values win
     * @param resetAfterTicks number of subsequent callbacks the request survives
     */
    public synchronized void request(Object provider, float timerSpeed, int priority, int resetAfterTicks) {
        Object key = providerKey(provider);
        float speed = sanitize(timerSpeed);
        long ticks = Math.max(0L, resetAfterTicks) + 1L;
        requests.put(key, new Request(speed, priority, ticks, ++sequence));
    }

    /** Removes the current request for the normalized provider key.
     * @param provider request key; null shares the reserved {@code TimerController.class} key
     */
    public synchronized void clearProvider(Object provider) {
        requests.remove(providerKey(provider));
    }

    private static Object providerKey(Object provider) {
        return provider != null ? provider : TimerController.class;
    }

    /** Removes every outstanding request without changing the submission sequence. */
    public synchronized void reset() {
        requests.clear();
    }

    /** Selects without advancing expiry.
     * @return the winning multiplier, or 1 when no requests remain
     */
    public synchronized float activeTimerSpeed() {
        if (!RuntimeGate.canRunClientLogic()) {
            return 1.0f;
        }
        Request best = null;
        for (Map.Entry<Object, Request> entry : requests.entrySet()) {
            if (!isProviderActive(entry.getKey())) {
                continue;
            }
            Request request = entry.getValue();
            if (best == null
                    || request.priority > best.priority
                    || (request.priority == best.priority && request.sequence > best.sequence)) {
                best = request;
            }
        }
        return best != null ? best.timerSpeed : 1.0f;
    }

    synchronized void tick() {
        Iterator<Map.Entry<Object, Request>> iterator = requests.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Object, Request> entry = iterator.next();
            if (!isProviderActive(entry.getKey())) {
                // Skip without removing: isEnabled() is transiently false while a
                // module recovers from FAILED/QUARANTINED state; its request resumes.
                continue;
            }
            Request request = entry.getValue();
            request.remainingTicks--;
            if (request.remainingTicks <= 0) {
                iterator.remove();
            }
        }
    }

    private static final class Request {
        final float timerSpeed;
        final int priority;
        final long sequence;
        long remainingTicks;

        Request(float timerSpeed, int priority, long remainingTicks, long sequence) {
            this.timerSpeed = timerSpeed;
            this.priority = priority;
            this.remainingTicks = remainingTicks;
            this.sequence = sequence;
        }
    }
}

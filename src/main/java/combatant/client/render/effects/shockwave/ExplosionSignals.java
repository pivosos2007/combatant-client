/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.effects.shockwave;

import java.util.ArrayList;
import java.util.List;

public final class ExplosionSignals {
    public static final long WINDOW_MS = 150;
    private static final int CAPACITY = 96;
    private static final double MATCH_DISTANCE_SQ = 1.25 * 1.25;
    public enum Source { PACKET, SOUND, PARTICLE }
    public record Signal(double x, double y, double z, float power, long time, Source source) {
        boolean valid() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                    && Math.abs(x) <= 3.1e7 && Math.abs(y) <= 3.1e7 && Math.abs(z) <= 3.1e7
                    && Float.isFinite(power) && power > 0.0f;
        }
    }
    private static final class Group {
        Signal signal;
        final long firstTime;
        int sources;
        boolean emitted;
        Group(Signal signal) {
            this.signal = signal;
            firstTime = signal.time;
            sources = 1 << signal.source.ordinal();
        }
    }
    private final List<Group> groups = new ArrayList<>();

    public void accept(Signal signal) {
        if (!signal.valid()) return;
        int bit = 1 << signal.source.ordinal();
        Group closest = null;
        double best = MATCH_DISTANCE_SQ;
        for (Group group : groups) {
            if ((group.sources & bit) != 0 || Math.abs(signal.time - group.firstTime) > WINDOW_MS) continue;
            double dx = signal.x - group.signal.x, dy = signal.y - group.signal.y, dz = signal.z - group.signal.z;
            double distance = dx * dx + dy * dy + dz * dz;
            if (distance <= best) {
                closest = group;
                best = distance;
            }
        }
        if (closest != null) {
            closest.sources |= bit;
            if (signal.source.ordinal() < closest.signal.source.ordinal()) closest.signal = signal;
        } else {
            if (groups.size() >= CAPACITY) groups.remove(0);
            groups.add(new Group(signal));
        }
    }

    public List<Signal> drain(long now) {
        if (groups.isEmpty()) return List.of();
        List<Signal> ready = new ArrayList<>();
        for (Group group : groups) {
            if (!group.emitted && (group.signal.source == Source.PACKET || now - group.firstTime >= WINDOW_MS)) {
                ready.add(group.signal);
                group.emitted = true;
            }
        }
        groups.removeIf(group -> group.emitted && now - group.firstTime > WINDOW_MS * 2);
        return ready;
    }

    public void clear() { groups.clear(); }
}

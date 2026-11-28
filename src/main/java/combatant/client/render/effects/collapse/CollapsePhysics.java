/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.collapse;

public final class CollapsePhysics {
    public static final double STEP = 1.0 / 60.0;
    private static final double DRAG = Math.exp(-0.85 * STEP);
    private static final double EPSILON = 1e-7;
    private CollapsePhysics() {}

    public interface Collision {
        double clip(double x, double y, double z, double half, int axis, double movement);
        boolean intersects(double x, double y, double z, double half);
    }

    public static final class Body {
        public double x, y, z, vx, vy, vz, angle, spin;
        public final double half;
        public boolean sleeping, released, dead;
        private int restSteps;

        public Body(double x, double y, double z, double half, double vx, double vy, double vz, double spin) {
            this.x = x; this.y = y; this.z = z; this.half = half;
            this.vx = vx; this.vy = vy; this.vz = vz; this.spin = spin;
        }

        public void release(Collision world) {
            released = true;
            for (int i = 0; i < 8 && world.intersects(x, y, z, half); i++) y += Math.max(0.03, half);
        }

        public void step(Collision world, double restitution) {
            if (!released || dead || sleeping) return;
            vx *= DRAG; vz *= DRAG;
            vy = (vy - 12.5 * STEP) * DRAG;
            double dx = vx * STEP, dz = vz * STEP, dy = vy * STEP;
            double moveX = world.clip(x, y, z, half, 0, dx);
            x += moveX;
            if (Math.abs(moveX - dx) > EPSILON) vx *= -restitution * 0.7;
            double moveZ = world.clip(x, y, z, half, 2, dz);
            z += moveZ;
            if (Math.abs(moveZ - dz) > EPSILON) vz *= -restitution * 0.7;
            double moveY = world.clip(x, y, z, half, 1, dy);
            y += moveY;
            boolean ground = dy < 0 && Math.abs(moveY - dy) > EPSILON;
            if (ground) {
                vy = -vy * restitution;
                if (vy < 0.55) vy = 0;
                vx *= 0.62; vz *= 0.62; spin *= 0.55;
            } else if (Math.abs(moveY - dy) > EPSILON) {
                vy *= -0.25;
            }
            angle += spin * STEP;
            if (ground && vx*vx + vy*vy + vz*vz < 0.09) {
                if (++restSteps >= 7) {
                    sleeping = true;
                    vx = vy = vz = spin = 0;
                }
            } else restSteps = 0;
        }

        public void wakeIfUnsupported(Collision world) {
            if (sleeping && world.clip(x, y, z, half, 1, -0.015) < -0.014) {
                sleeping = false;
                restSteps = 0;
            }
        }
    }

    public static double waveRelease(double y, double minY, double maxY, double duration, boolean topDown) {
        double t = Math.max(0, Math.min(1, (y - minY) / Math.max(1e-6, maxY - minY)));
        return duration * (topDown ? 1 - t : t);
    }

    public static double shrink(double age, double life) {
        double t = Math.max(0, Math.min(1, (life - age) / 0.6));
        return t * t * (3 - 2 * t);
    }

    public static double clipBox(double x, double y, double z, double half, int axis, double delta,
                                 double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if (axis != 0 && (x + half <= minX + EPSILON || x - half >= maxX - EPSILON)) return delta;
        if (axis != 1 && (y + half <= minY + EPSILON || y - half >= maxY - EPSILON)) return delta;
        if (axis != 2 && (z + half <= minZ + EPSILON || z - half >= maxZ - EPSILON)) return delta;
        double p = axis == 0 ? x : axis == 1 ? y : z;
        double min = axis == 0 ? minX : axis == 1 ? minY : minZ;
        double max = axis == 0 ? maxX : axis == 1 ? maxY : maxZ;
        if (delta > 0 && p + half <= min + EPSILON) return Math.min(delta, Math.max(0, min - p - half));
        if (delta < 0 && p - half >= max - EPSILON) return Math.max(delta, Math.min(0, max - p + half));
        return delta;
    }
}

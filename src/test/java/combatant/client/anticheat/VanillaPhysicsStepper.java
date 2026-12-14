/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Zero-mixin pure-Java vanilla player physics stepper mirroring {@code PlayerMovementSimulation}.
 */
public final class VanillaPhysicsStepper {
    public static final double GRAVITY = 0.08;
    public static final double VERTICAL_DRAG = 0.98;
    public static final float DEFAULT_SLIPPERINESS = 0.6f;

    private Vec3 pos;
    private Vec3 vel;
    private float yaw;
    private float pitch;
    private boolean onGround;
    private boolean sprinting;
    private boolean sneaking;
    private double groundY;
    private float slipperiness;
    private int airTicks;
    private double fallDistance;

    public record StepResult(
            Vec3 position,
            Vec3 velocity,
            boolean onGround,
            int airTicks,
            double fallDistance
    ) {
    }

    public VanillaPhysicsStepper() {
        this(new Vec3(0.0, 64.0, 0.0), 64.0);
    }

    public VanillaPhysicsStepper(Vec3 initialPos, double groundY) {
        this.pos = initialPos;
        this.vel = Vec3.ZERO;
        this.yaw = 0.0f;
        this.pitch = 0.0f;
        this.onGround = initialPos.y <= groundY + 1.0E-6;
        this.sprinting = false;
        this.sneaking = false;
        this.groundY = groundY;
        this.slipperiness = DEFAULT_SLIPPERINESS;
        this.airTicks = 0;
        this.fallDistance = 0.0;
    }

    public void reset(Vec3 position, Vec3 velocity, boolean onGround, double groundY) {
        this.pos = position;
        this.vel = velocity;
        this.onGround = onGround;
        this.groundY = groundY;
        this.airTicks = onGround ? 0 : this.airTicks;
        this.fallDistance = 0.0;
    }

    public void applyKnockback(Vec3 knockback) {
        if (knockback == null) {
            return;
        }
        this.vel = knockback;
        if (knockback.y > 0.0) {
            this.onGround = false;
        }
    }

    public StepResult step(float forward, float sideways, boolean jump, boolean sneak, boolean sprint, float yaw) {
        this.yaw = yaw;
        this.sneaking = sneak;
        this.sprinting = sprint && !sneak;

        StepResult result = predictNext(
                pos,
                vel,
                onGround,
                groundY,
                slipperiness,
                airTicks,
                fallDistance,
                forward,
                sideways,
                jump,
                sneak,
                this.sprinting,
                yaw
        );
        this.pos = result.position();
        this.vel = result.velocity();
        this.onGround = result.onGround();
        this.airTicks = result.airTicks();
        this.fallDistance = result.fallDistance();
        return result;
    }

    public static StepResult predictNext(
            Vec3 prevPos,
            Vec3 prevVel,
            boolean wasOnGround,
            double groundY,
            float slipperiness,
            int prevAirTicks,
            double prevFallDistance,
            float forward,
            float sideways,
            boolean jump,
            boolean sneak,
            boolean sprint,
            float yaw
    ) {
        double vx = prevVel.x;
        double vy = prevVel.y;
        double vz = prevVel.z;

        if (vx * vx + vz * vz < 9.0E-6) {
            vx = 0.0;
            vz = 0.0;
        }
        if (Math.abs(vy) < 0.003) {
            vy = 0.0;
        }

        boolean effectiveSprint = sprint && !sneak;
        if (wasOnGround && jump) {
            vy = 0.42;
            if (effectiveSprint) {
                float rad = yaw * ((float) Math.PI / 180.0f);
                vx -= Mth.sin(rad) * 0.2;
                vz += Mth.cos(rad) * 0.2;
            }
        }

        float fwd = forward * 0.98f;
        float strafe = sideways * 0.98f;
        if (sneak) {
            fwd *= 0.3f;
            strafe *= 0.3f;
        }

        float baseSpeed = effectiveSprint ? 0.13f : 0.1f;
        float speed = wasOnGround
                ? baseSpeed * (0.21600002f / (slipperiness * slipperiness * slipperiness))
                : (effectiveSprint ? 0.025999999f : 0.02f);

        Vec3 inputAccel = movementInputToVelocity(new Vec3(strafe, 0.0, fwd), speed, yaw);
        vx += inputAccel.x;
        vz += inputAccel.z;

        double nextX = prevPos.x + vx;
        double nextY = prevPos.y + vy;
        double nextZ = prevPos.z + vz;

        boolean nextOnGround;
        if (nextY <= groundY) {
            nextY = groundY;
            nextOnGround = true;
            vy = 0.0;
        } else {
            nextOnGround = false;
        }

        int nextAirTicks = nextOnGround ? 0 : prevAirTicks + 1;
        double nextFall = nextOnGround ? 0.0 : prevFallDistance + Math.max(0.0, prevPos.y - nextY);

        if (!nextOnGround) {
            vy = (vy - GRAVITY) * VERTICAL_DRAG;
        }

        float friction = wasOnGround ? slipperiness * 0.91f : 0.91f;
        vx *= friction;
        vz *= friction;

        return new StepResult(
                new Vec3(nextX, nextY, nextZ),
                new Vec3(vx, vy, vz),
                nextOnGround,
                nextAirTicks,
                nextFall
        );
    }

    public static Vec3 movementInputToVelocity(Vec3 input, float speed, float yaw) {
        double distSq = input.lengthSqr();
        if (distSq < 1.0E-7) {
            return Vec3.ZERO;
        }
        Vec3 normalized = distSq > 1.0 ? input.normalize() : input;
        Vec3 scaled = normalized.scale(speed);
        float sin = Mth.sin(yaw * ((float) Math.PI / 180.0f));
        float cos = Mth.cos(yaw * ((float) Math.PI / 180.0f));
        return new Vec3(
                scaled.x * cos - scaled.z * sin,
                scaled.y,
                scaled.z * cos + scaled.x * sin
        );
    }

    public Vec3 position() {
        return pos;
    }

    public Vec3 velocity() {
        return vel;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public void setPitch(float pitch) {
        this.pitch = pitch;
    }

    public boolean onGround() {
        return onGround;
    }

    public boolean sprinting() {
        return sprinting;
    }

    public boolean sneaking() {
        return sneaking;
    }

    public double groundY() {
        return groundY;
    }

    public float slipperiness() {
        return slipperiness;
    }

    public void setSlipperiness(float slipperiness) {
        this.slipperiness = slipperiness;
    }

    public int airTicks() {
        return airTicks;
    }

    public double fallDistance() {
        return fallDistance;
    }
}

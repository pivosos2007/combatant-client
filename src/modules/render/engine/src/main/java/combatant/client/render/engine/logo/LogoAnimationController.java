/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.logo;

/** Time is supplied by the host in seconds; snapshots include all state needed to resume evaluation. */
public final class LogoAnimationController {
    public enum State { INTRO, IDLE, HOVER, ACTIVATION, COOLDOWN }
    public record Frame(float reveal, float emission, float tiltX, float tiltY, float light, State state) {}
    public record Snapshot(double time, double remainder, double intro, float emission, float tiltX, float tiltY,
                           float targetX, float targetY, float hoverAmount, boolean hover, boolean paused, double activation) {}

    public enum Easing { SMOOTH, SMOOTHER }
    public record Motion(double attack, double decay, double hoverResponse, Easing easing) {
        public static final Motion DEFAULT = new Motion(21,5.5,10,Easing.SMOOTH);
        public Motion {
            if (!(attack>=1 && attack<=100 && decay>=1 && decay<=100 && hoverResponse>=1 && hoverResponse<=100) || easing==null)
                throw new IllegalArgumentException("Invalid logo motion profile");
        }
    }
    private final Motion motion;
    public LogoAnimationController() { this(Motion.DEFAULT); }
    public LogoAnimationController(Motion motion) { this.motion=java.util.Objects.requireNonNull(motion); }

    private static final double STEP = 1.0 / 120.0;
    private static final double INTRO_SECONDS = 1.2;
    private double time, remainder, intro, activation;
    private float emission, tiltX, tiltY, targetX, targetY, hoverAmount;
    private boolean hover, paused;

    public void restartIntro() { intro = 0; }
    public void skipIntro() { intro = INTRO_SECONDS; }
    public void pause(boolean value) { paused = value; }
    public void activate() { activation = 0.24; }
    public void hover(boolean value, float x, float y) {
        hover = value;
        targetX = value ? clamp(y, -1, 1) * -.09f : 0;
        targetY = value ? clamp(x, -1, 1) * .12f : 0;
    }
    public void advance(double seconds) {
        if (paused || !Double.isFinite(seconds) || seconds <= 0) return;
        remainder += seconds;
        // Once transient targets have settled, advance long idle intervals without an unbounded loop.
        if (remainder > 10.0) {
            for (int i=0; i<1200; i++) step();
            remainder -= 10.0;
            double ticks = Math.floor(remainder / STEP);
            double elapsed = ticks * STEP;
            time += elapsed;
            remainder -= elapsed;
            emission *= (float)Math.exp(-motion.decay * elapsed);
            tiltX = targetX + (tiltX-targetX)*(float)Math.exp(-motion.hoverResponse*elapsed);
            tiltY = targetY + (tiltY-targetY)*(float)Math.exp(-motion.hoverResponse*elapsed);
            float hoverTarget = hover ? 1 : 0;
            hoverAmount = hoverTarget + (hoverAmount-hoverTarget)*(float)Math.exp(-motion.hoverResponse*elapsed);
        }
        while (remainder + 1e-12 >= STEP) {
            remainder -= STEP;
            step();
        }
    }
    private void step() {
        time += STEP;
        intro = Math.min(INTRO_SECONDS, intro + STEP);
        activation = Math.max(0, activation - STEP);
        float pulse = (float) (Math.exp(-Math.pow((intro - .84) / .115, 2)) * (intro < INTRO_SECONDS ? 1 : 0));
        float target = Math.max(activation > 0 ? 1 : 0, pulse);
        emission = approach(emission, target, target > emission ? motion.attack : motion.decay);
        tiltX = approach(tiltX, targetX, motion.hoverResponse);
        tiltY = approach(tiltY, targetY, motion.hoverResponse);
        hoverAmount = approach(hoverAmount, hover ? 1 : 0, motion.hoverResponse);
    }
    double elapsedSeconds() { return time; }

    public Frame frame() {
        State state = activation > 0 ? State.ACTIVATION : intro < INTRO_SECONDS ? State.INTRO
                : emission > .015 ? State.COOLDOWN : hover ? State.HOVER : State.IDLE;
        float t = clamp((float) (intro / .48), 0, 1);
        float reveal = motion.easing==Easing.SMOOTHER ? t*t*t*(t*(t*6-15)+10) : t*t*(3-2*t);
        float sweep = (float) (Math.exp(-Math.pow((intro-.65)/.18,2)) * (intro < INTRO_SECONDS ? 1 : 0));
        return new Frame(reveal, .035f + emission * .965f, tiltX, tiltY,
                .12f*(float)Math.sin(time*.45) + sweep + hoverAmount * .13f, state);
    }
    public Snapshot snapshot() { return new Snapshot(time, remainder, intro, emission, tiltX, tiltY, targetX, targetY, hoverAmount, hover, paused, activation); }
    public void restore(Snapshot s) {
        time=s.time; remainder=s.remainder; intro=s.intro; emission=s.emission; tiltX=s.tiltX; tiltY=s.tiltY;
        targetX=s.targetX; targetY=s.targetY; hoverAmount=s.hoverAmount; hover=s.hover; paused=s.paused; activation=s.activation;
    }
    /** Seeks the uninterrupted intro/idle timeline; interactive events can be replayed from a snapshot. */
    public void seek(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("seconds");
        restore(new Snapshot(0,0,0,0,0,0,0,0,0,false,false,0));
        advance(seconds);
    }
    private static float approach(float a, float b, double speed) { return a+(b-a)*(float)(1-Math.exp(-speed*STEP)); }
    private static float clamp(float v, float lo, float hi) { return Float.isFinite(v) ? Math.max(lo,Math.min(hi,v)) : 0; }
}

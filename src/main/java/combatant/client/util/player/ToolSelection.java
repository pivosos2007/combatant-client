/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

/**
 * Stateful, allocation-free selector over caller-supplied hotbar scores.
 *
 * <p>For each decision call {@link #reset(float, int, float, float)}, then
 * {@link #offer(int, float, float, boolean)} once per candidate in ascending slot order,
 * then {@link #result()}. Instances are not thread-safe.</p>
 *
 * <p>The running winner changes only when an effective score exceeds the current winning
 * score plus {@code 1e-4f}, starting at the baseline. Once a winner exists, the held slot
 * takes precedence if its score is at least the winning score minus that tolerance.
 * These are float comparisons, not an exact maximum or a strict total ordering.
 * The durability guard excludes candidates before either comparison.</p>
 */
public final class ToolSelection {

    /** Sentinel indicating that no winner passed the baseline comparison. */
    public static final int NONE = -1;

    /** Base attack damage used by the scoring proxy, before item modifiers. */
    public static final double HAND_DAMAGE = 1.0;
    /** Base attack speed used by the scoring proxy, before item modifiers. */
    public static final double HAND_ATTACK_SPEED = 4.0;

    private static final float EPSILON = 1.0e-4f;

    private int selectedSlot;
    private float minDurability;
    private float preferredBonus;

    private int bestSlot;
    private float bestScore;
    private boolean selectedQualifies;
    private float selectedScore;

    /**
     * Starts a new decision and clears all prior candidate observations.
     * @param baseline       initial score to exceed by the comparison tolerance
     * @param selectedSlot   slot currently held; it receives the tolerance-based preference
     * @param minDurability  fraction in [0, 1]; candidates at or below it are skipped, 0 disables the guard
     * @param preferredBonus fractional multiplier increment for preferred candidates (0.5 = +50%)
     */
    public void reset(float baseline, int selectedSlot, float minDurability, float preferredBonus) {
        this.selectedSlot = selectedSlot;
        this.minDurability = minDurability;
        this.preferredBonus = preferredBonus;
        this.bestSlot = NONE;
        this.bestScore = baseline;
        this.selectedQualifies = false;
        this.selectedScore = 0.0f;
    }

    /**
     * Considers one candidate, using its preferred-adjusted score for both comparisons.
     * @param slot candidate hotbar slot; offer each slot at most once per decision
     * @param score unadjusted score in the same units as the baseline
     * @param durabilityLeft fraction in [0, 1]; use 1 for items that cannot break
     * @param preferred whether to apply the configured score bonus
     */
    public void offer(int slot, float score, float durabilityLeft, boolean preferred) {
        if (minDurability > 0.0f && durabilityLeft <= minDurability) return;
        float effective = preferred ? score * (1.0f + preferredBonus) : score;

        if (slot == selectedSlot) {
            selectedQualifies = true;
            selectedScore = effective;
        }
        if (effective > bestScore + EPSILON) {
            bestScore = effective;
            bestSlot = slot;
        }
    }

    /**
     * Returns the selected candidate without changing the decision state.
     * @return held slot if it qualifies for the tie preference, otherwise the running winner,
     *         or {@link #NONE} if no candidate exceeded the initial threshold
     */
    public int result() {
        if (bestSlot == NONE) return NONE;
        if (selectedQualifies && selectedScore >= bestScore - EPSILON) return selectedSlot;
        return bestSlot;
    }

    /** Melee damage per second proxy: total damage times total attack speed. */
    public static float weaponScore(double bonusDamage, double bonusAttackSpeed) {
        double damage = HAND_DAMAGE + bonusDamage;
        double speed = Math.max(0.0, HAND_ATTACK_SPEED + bonusAttackSpeed);
        return (float) (damage * speed);
    }

    /** Attack speed of a vanilla sword; a charged hit is scored as if it came at that rate. */
    private static final double CHARGED_HIT_SPEED = 1.6;

    /** Score of the weapon already in hand with a fully charged cooldown: its next hit needs no wait. */
    public static float chargedHitScore(double bonusDamage) {
        return (float) ((HAND_DAMAGE + bonusDamage) * CHARGED_HIT_SPEED);
    }

    /** Fraction of durability left; items without durability count as fully intact. */
    public static float durabilityLeft(int damage, int maxDamage) {
        if (maxDamage <= 0) return 1.0f;
        return Math.max(0.0f, Math.min(1.0f, (maxDamage - damage) / (float) maxDamage));
    }
}

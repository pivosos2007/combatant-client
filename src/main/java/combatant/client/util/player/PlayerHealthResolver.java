/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/**
 * Resolves observed entity health with an optional player-list scoreboard override.
 * This is a client-side estimate, not a server-authoritative health query. Call on
 * the client thread while the entity and its world are stable. Entity health and
 * attribute values are assumed to be finite.
 */
public enum PlayerHealthResolver {
    ;

    private static final float TAB_OVERRIDE_DELTA = 2.0f;

    private static final HealthSnapshot EMPTY = new HealthSnapshot(0.0f, 1.0f, 0.0f, false);

    /**
     * Reads entity health and absorption; players also qualify for a list-score override.
     * @param entity observed entity, or null
     * @return the resolved health snapshot, or zero health and a maximum of one for null
     */
    public static HealthSnapshot resolve(LivingEntity entity) {
        if (entity instanceof Player player) return resolve(player);
        if (entity == null) return EMPTY;
        return resolveObservation(entity.getHealth(), entity.getAbsorptionAmount(), entity.getMaxHealth(),
                false, Float.NaN);
    }

    /**
     * Resolves a player's health from entity data and, when available, the current world's
     * player-list objective. Dead players never use that objective.
     * @param player observed player, or null
     * @return the resolved health snapshot, or zero health and a maximum of one for null
     */
    public static HealthSnapshot resolve(Player player) {
        if (player == null) return EMPTY;
        float health = player.getHealth();
        float absorption = player.getAbsorptionAmount();
        float maximum = player.getMaxHealth();
        boolean alive = player.isAlive();
        float tabHealth = alive ? getTabListHealth(player) : Float.NaN;
        return resolveObservation(health, absorption, maximum, alive, tabHealth);
    }

    /** Returns the resolved total health, including absorption when known. */
    public static float totalHealth(LivingEntity entity) {
        return resolve(entity).totalHealth();
    }

    /** Returns the resolved maximum used for health presentation, not necessarily the entity attribute. */
    public static float maxHealth(LivingEntity entity) {
        return resolve(entity).maxHealth();
    }

    /**
     * Applies the same source-selection rule to captured observations without reading the world.
     * @param health entity health in health points
     * @param absorption entity absorption in health points
     * @param maximum entity maximum health, excluding absorption
     * @param alive whether the player qualifies for a scoreboard override
     * @param tabHealth nonnegative list score, or a non-finite sentinel for no usable score
     * @return a snapshot based on entity data or the accepted list score, never their sum
     */
    static HealthSnapshot resolveObservation(float health, float absorption, float maximum,
                                             boolean alive, float tabHealth) {
        float entityHealth = Math.max(0.0f, health);
        float entityAbsorption = Math.max(0.0f, absorption);
        float entityTotal = entityHealth + entityAbsorption;
        if (alive && Float.isFinite(tabHealth) &&
                ((entityHealth <= 0.0f && tabHealth > 0.0f)
                        || Math.abs(entityTotal - tabHealth) >= TAB_OVERRIDE_DELTA)) {
            return new HealthSnapshot(tabHealth, Math.max(Math.max(1.0f, maximum), tabHealth), 0.0f, true);
        }
        return new HealthSnapshot(entityTotal, Math.max(1.0f, maximum + entityAbsorption),
                entityAbsorption, false);
    }

    /**
     * Reads a health-style LIST objective only from the client's current world, and only for
     * a player belonging to that world. The profile lookup precedes the name-only fallback.
     * @return a score floored at zero, or NaN when no qualifying observation exists
     */
    private static float getTabListHealth(Player player) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc == null ? null : mc.level;
        if (level == null || player.level() != level) return Float.NaN;
        var profile = player.getGameProfile();
        if (profile == null) return Float.NaN;

        Scoreboard scoreboard = level.getScoreboard();
        if (scoreboard == null) {
            return Float.NaN;
        }

        Objective objective = scoreboard.getDisplayObjective(DisplaySlot.LIST);
        if (!isHealthObjective(objective)) {
            return Float.NaN;
        }

        ReadOnlyScoreInfo score = scoreboard.getPlayerScoreInfo(ScoreHolder.fromGameProfile(profile), objective);
        if (score == null) {
            String name = profile.name();
            if (name == null || name.isBlank()) {
                return Float.NaN;
            }
            score = scoreboard.getPlayerScoreInfo(ScoreHolder.forNameOnly(name), objective);
        }

        return score == null ? Float.NaN : Math.max(0.0f, score.value());
    }

    /** Accepts objectives rendered as hearts or backed by the health criterion. */
    private static boolean isHealthObjective(Objective objective) {
        if (objective == null) {
            return false;
        }
        return objective.getRenderType() == ObjectiveCriteria.RenderType.HEARTS
                || objective.getCriteria() == ObjectiveCriteria.HEALTH;
    }

    /**
     * Resolved health observation in health points. The list score cannot distinguish
     * base health from absorption, so a list-derived snapshot reports zero separate absorption.
     * @param totalHealth entity health plus absorption, or the accepted list score
     * @param maxHealth entity maximum plus absorption, floored at one; for a list-derived
     *                  snapshot, the greater of one, the entity maximum and the score
     * @param absorption separately known absorption, zero when using the list score
     * @param fromTabList whether the list score replaced the entity observation
     */
    public record HealthSnapshot(float totalHealth, float maxHealth, float absorption, boolean fromTabList) {
    }
}

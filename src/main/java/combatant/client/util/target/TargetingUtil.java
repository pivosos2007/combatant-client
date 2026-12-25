/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.target;

import combatant.client.config.values.EnumValue;
import combatant.client.config.values.TargetFilterFlag;
import combatant.client.config.values.TargetFilterValue;
import combatant.client.config.values.TargetFilters;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import combatant.client.features.module.modules.combat.AntiBot;
import combatant.client.features.relations.CategoryRules;
import combatant.client.features.relations.CategoryType;
import combatant.client.features.relations.EntityFilters;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.player.PlayerHealthResolver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Centralized target selection helpers.
 */
public enum TargetingUtil {
    ;

    public static LivingEntity findBestTarget(Minecraft mc, TargetingSettings settings) {
        List<LivingEntity> list = findTargets(mc, settings);
        if (list.isEmpty()) return null;
        return list.get(0);
    }

    public static <T> T selectPreferredTarget(List<T> candidates, T preferred, T previous,
                                              Predicate<? super T> eligible) {
        if (preferred != null && candidates.contains(preferred) && eligible.test(preferred)) return preferred;
        if (previous != null && candidates.contains(previous) && eligible.test(previous)) return previous;
        for (T candidate : candidates) {
            if (eligible.test(candidate)) return candidate;
        }
        return null;
    }

    /**
     * Resolves the shared TargetManager target for target-oriented UI/render features.
     * Source selection and the optional player-only filter live here so consumers do not
     * drift into slightly different target semantics.
     */
    public static LivingEntity resolveManagedTarget(boolean includeCrosshair, boolean playersOnly) {
        LivingEntity target = TargetManager.getTarget(includeCrosshair);
        if (target == null) return null;
        if (playersOnly && !(target instanceof Player)) return null;
        return target;
    }

    public static boolean isValidRange(double range) {
        return Double.isFinite(range) && range > 0.0;
    }

    public static boolean isWithinFov(double angleDegrees, float fovDegrees) {
        if (!Double.isFinite(angleDegrees) || angleDegrees < 0.0) {
            return false;
        }
        if (fovDegrees >= 180f) {
            return true;
        }
        if (!Float.isFinite(fovDegrees) || fovDegrees <= 0f) {
            return false;
        }
        return angleDegrees <= fovDegrees * 0.5;
    }

    public static double sanitizeSortKey(double key) {
        return Double.isNaN(key) || key == Double.NEGATIVE_INFINITY ? Double.POSITIVE_INFINITY : key;
    }

    public static boolean isHostilePlayerCategory(CategoryType category) {
        return category != null
                && category != CategoryType.FRIEND
                && category != CategoryType.STAFF
                && category != CategoryType.BEDWARS_SELF;
    }

    public static boolean isHostileCombatCandidate(LivingEntity living) {
        if (!isValidCombatTarget(living) || AntiBot.shouldIgnore(living)) {
            return false;
        }
        if (living instanceof Player player) {
            return isHostilePlayerCategory(CategoryRules.determine(player.getGameProfile().name()));
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            return disposition(living, mc.player) != TargetFilters.Disposition.FRIENDLY;
        }
        return true;
    }

    public static List<LivingEntity> findTargets(Minecraft mc, TargetingSettings settings) {
        if (mc == null || mc.level == null || mc.player == null || mc.getConnection() == null || settings == null) return List.of();
        if (!mc.player.isAlive() || mc.player.isRemoved() || mc.player.isSpectator()) return List.of();

        double range = settings.range();
        if (!isValidRange(range)) return List.of();
        Vec3 center = mc.player.position();
        Vec3 eyes = mc.player.getEyePosition();
        if (center == null || eyes == null
                || !Double.isFinite(center.x) || !Double.isFinite(center.y) || !Double.isFinite(center.z)
                || !Double.isFinite(eyes.x) || !Double.isFinite(eyes.y) || !Double.isFinite(eyes.z)) {
            return List.of();
        }
        AABB search = new AABB(
                center.x - range, center.y - range, center.z - range,
                center.x + range, center.y + range, center.z + range
        );

        List<Entity> entities = mc.level.getEntities(mc.player, search, e -> e instanceof LivingEntity);
        List<LivingEntity> out = new ArrayList<>();
        double maxDistSq = range * range;
        float fov = settings.fov();

        for (Entity e : entities) {
            LivingEntity living = (LivingEntity) e;
            if (!matchesFilters(mc, living, settings.filters())) continue;
            if (settings.visibleOnly() && !mc.player.hasLineOfSight(living)) continue;

            double distSq = distanceToEntityBoxSq(eyes, living);
            if (!Double.isFinite(distSq) || distSq > maxDistSq) continue;

            if (fov < 180f || !Float.isFinite(fov) || fov <= 0f) {
                float angle = RotationUtil.directionAngleTo(mc.player, living);
                if (!isWithinFov(angle, fov)) continue;
            }

            out.add(living);
        }

        sortTargets(out, settings.priority(), mc);
        return out;
    }

    public static boolean matchesFilters(Minecraft mc, LivingEntity living, TargetFilterValue filters) {
        if (mc == null || mc.player == null || filters == null || living == mc.player
                || !isValidCombatTarget(living) || AntiBot.shouldIgnore(living)) return false;
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(living.getType());
        boolean marked = id != null && EntityFilters.get().isMarkedEntity(id.toString());
        Player player = living instanceof Player p ? p : null;
        return filters.accepts(player != null,
                player == null ? CategoryType.DEFAULT : CategoryRules.determine(player.getGameProfile().name()),
                player != null && isNaked(player),
                player == null ? disposition(living, mc.player) : TargetFilters.Disposition.FRIENDLY,
                marked, living.isInvisible());
    }

    public static TargetFilters.Disposition disposition(LivingEntity entity, Player observer) {
        if (entity.isAlliedTo(observer)) {
            return TargetFilters.Disposition.FRIENDLY;
        }
        if (entity instanceof Mob mob && (mob.getTarget() == observer || mob.isAggressive())) {
            return TargetFilters.Disposition.HOSTILE;
        }
        if (entity instanceof NeutralMob neutral && neutral.isAngry()) return TargetFilters.Disposition.HOSTILE;
        if (entity instanceof TamableAnimal tame && tame.isTame()) return TargetFilters.Disposition.FRIENDLY;
        if (entity instanceof NeutralMob) return TargetFilters.Disposition.NEUTRAL;
        return entity instanceof Enemy ? TargetFilters.Disposition.HOSTILE : TargetFilters.Disposition.FRIENDLY;
    }

    public static boolean isValidCombatTarget(LivingEntity living) {
        if (living == null) return false;
        if (living instanceof AbstractClientPlayer) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getConnection() == null) return false;
        }
        if (!living.isAlive() || living.isRemoved()) return false;
        if (living.isSpectator()) return false;
        if (!living.isPickable()) return false;
        if (!living.isAttackable() || living.isInvulnerable()) return false;
        return !(living instanceof Player player) || !player.isSleeping();
    }

    public static boolean isNaked(Player player) {
        if (player == null) return false;
        return player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                && player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                && player.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
                && player.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    }

    static void sortTargets(List<LivingEntity> targets, TargetPriority priority, Minecraft mc) {
        if (targets == null || targets.size() <= 1) {
            return;
        }
        TargetPriority resolved = priority != null ? priority : TargetPriority.DISTANCE;
        Map<LivingEntity, Double> keys = new IdentityHashMap<>(targets.size());
        Vec3 eyes = mc != null && mc.player != null ? mc.player.getEyePosition() : null;
        for (LivingEntity target : targets) {
            double rawKey = switch (resolved) {
                case HEALTH -> PlayerHealthResolver.totalHealth(target);
                case HURT_TIME -> target.hurtTime;
                case ANGLE -> mc != null && mc.player != null ? RotationUtil.directionAngleTo(mc.player, target) : Double.POSITIVE_INFINITY;
                case AGE -> -(double) target.tickCount;
                case DISTANCE -> eyes != null ? distanceToEntityBoxSq(eyes, target) : Double.POSITIVE_INFINITY;
            };
            keys.put(target, sanitizeSortKey(rawKey));
        }
        targets.sort(Comparator.comparingDouble(entity -> keys.getOrDefault(entity, Double.POSITIVE_INFINITY)));
    }

    public static double distanceToEntityBoxSq(Vec3 from, Entity e) {
        if (from == null || e == null) {
            return Double.MAX_VALUE;
        }
        AABB box = e.getBoundingBox();
        return boxDistanceSq(box, from);
    }

    public static double distanceToBoxSq(Vec3 from, AABB box) {
        return boxDistanceSq(box, from);
    }

    private static double boxDistanceSq(AABB box, Vec3 p) {
        if (box == null || p == null
                || !Double.isFinite(p.x) || !Double.isFinite(p.y) || !Double.isFinite(p.z)
                || !Double.isFinite(box.minX) || !Double.isFinite(box.minY) || !Double.isFinite(box.minZ)
                || !Double.isFinite(box.maxX) || !Double.isFinite(box.maxY) || !Double.isFinite(box.maxZ)) {
            return Double.MAX_VALUE;
        }
        double dx = 0.0;
        if (p.x < box.minX) dx = box.minX - p.x;
        else if (p.x > box.maxX) dx = p.x - box.maxX;

        double dy = 0.0;
        if (p.y < box.minY) dy = box.minY - p.y;
        else if (p.y > box.maxY) dy = p.y - box.maxY;

        double dz = 0.0;
        if (p.z < box.minZ) dz = box.minZ - p.z;
        else if (p.z > box.maxZ) dz = p.z - box.maxZ;

        double distSq = dx * dx + dy * dy + dz * dz;
        return Double.isFinite(distSq) ? distSq : Double.MAX_VALUE;
    }

    public enum TargetPriority implements EnumValue.IdProvider {
        DISTANCE("distance"),
        HEALTH("health"),
        HURT_TIME("hurt_time"),
        ANGLE("angle"),
        AGE("age");

        private final String id;

        TargetPriority(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    public record TargetingSettings(
            double range,
            float fov,
            TargetFilterValue filters,
            boolean visibleOnly,
            TargetPriority priority
    ) {
        public TargetingSettings(double range, float fov, TargetFilterValue filters, TargetPriority priority) {
            this(range, fov, filters, filters.get(TargetFilterFlag.VISIBLE_ONLY), priority);
        }

        public TargetingSettings(double range, float fov, boolean playersOnly, boolean ignoreFriends,
                                 boolean ignoreStaff, boolean ignoreEnemies, boolean ignoreNaked,
                                 boolean ignoreEntities, boolean visibleOnly, TargetPriority priority) {
            this(range, fov, legacyFilters(playersOnly, ignoreFriends, ignoreStaff, ignoreEnemies,
                    ignoreNaked, ignoreEntities), visibleOnly, priority);
        }

        private static TargetFilterValue legacyFilters(boolean playersOnly, boolean ignoreFriends,
                                                    boolean ignoreStaff, boolean ignoreEnemies,
                                                    boolean ignoreNaked, boolean ignoreEntities) {
            return TargetFilterValue.builder("targets", false)
                    .defaultTo(TargetFilterFlag.PLAYERS_ONLY, playersOnly)
                    .defaultTo(TargetFilterFlag.IGNORE_FRIENDS, ignoreFriends)
                    .defaultTo(TargetFilterFlag.IGNORE_STAFF, ignoreStaff)
                    .defaultTo(TargetFilterFlag.IGNORE_ENEMIES, ignoreEnemies)
                    .defaultTo(TargetFilterFlag.IGNORE_NAKED, ignoreNaked)
                    .defaultTo(TargetFilterFlag.IGNORE_MARKED, ignoreEntities)
                    .build();
        }
    }
}

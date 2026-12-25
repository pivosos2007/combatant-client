/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;

import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.world.WorldRenderContributions;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.features.module.*;
import combatant.client.features.module.Module;
import combatant.client.mixins.accessors.PersistentProjectileEntityAccessor;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.TextureStorage;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiItemComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRoundedTextureComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.helpers.MatteHudStyle;
import combatant.client.render.helpers.ScreenProjection;
import combatant.client.util.target.TargetManager;
import combatant.client.util.projectile.ProjectileFlightStep;
import combatant.client.util.projectile.PearlTrajectoryPredictor;
import combatant.client.util.projectile.ProjectileTrajectory;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.text.FastFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.hurtingprojectile.Fireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge;
import net.minecraft.world.entity.projectile.throwableitemprojectile.*;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

@ModuleInfo(id = "predictions", displayName = "Predictions", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.ESP,
        description = "module.predictions.description")
@HudPlacement(HudAnchor.BEFORE_MISC_OVERLAYS)
public class Predictions extends Module implements WorldRenderContributions.Contributor, HudRenderContributions.Contributor, HudRenderContributions.Foreground {
    private static final BooleanGroupValue.Member OPTION_ARROW = BooleanGroupValue.Member.of("arrow", true);
    private static final BooleanGroupValue.Member OPTION_TRIDENT = BooleanGroupValue.Member.of("trident", true);
    private static final BooleanGroupValue.Member OPTION_FIREBALL = BooleanGroupValue.Member.of("fireball", true);
    private static final BooleanGroupValue.Member OPTION_WIND_CHARGE = BooleanGroupValue.Member.of("wind_charge", true);
    private static final BooleanGroupValue.Member OPTION_FIREWORK = BooleanGroupValue.Member.of("firework", true);
    private static final BooleanGroupValue.Member OPTION_SNOWBALL = BooleanGroupValue.Member.of("snowball", true);
    private static final BooleanGroupValue.Member OPTION_EGG = BooleanGroupValue.Member.of("egg", true);
    private static final BooleanGroupValue.Member OPTION_POTION_SPLASH = BooleanGroupValue.Member.of("potion_splash", true);
    private static final BooleanGroupValue.Member OPTION_POTION_LINGERING = BooleanGroupValue.Member.of("potion_lingering", true);
    private static final String SETTING_LINE_COLOR = "line_color";
    private static final String SETTING_PEARL_CUSTOM_COLOR = "pearl_custom_color";
    private static final String SETTING_PEARL_COLOR = "pearl_color";
    private static final String SETTING_MAX_SIM_TICKS = "max_sim_ticks";
    private static final String SETTING_PEARL_MAX_SIM_TICKS = "pearl_max_ticks";
    private static final String SETTING_MAX_PROJECTILES = "max_projectiles";
    private static final String SETTING_PEARL_MAX_PROJECTILES = "pearl_max_projectiles";
    private static final String SETTING_SHOW_TIMER_PLATE = "show_plate";
    private static final String SETTING_AIM_TRAJECTORY = "aim_trajectory";
    private static final String SETTING_AIM_INDICATOR = "aim_indicator";
    private static final String SETTING_TARGETHUD_ON_AIM = "targethud_on_aim";
    private static final String SETTING_GLOW_WALLS = "glow_walls";
    private static final String SETTING_TNT_TIMER = "tnt_timer";
    private static final String SETTING_TNT_COLOR = "tnt_color";
    private static final String SETTING_PROJECTILES = "projectiles";

    private static final int HIT_SELF_COLOR = 0xFFFF4444;
    private static final int HIT_ENTITY_COLOR = 0xFFFFCC44;
    private static final int GLOW_SUBSTEPS = 10;
    private static final float GLOW_CORE_SIZE = 0.085f;
    private static final float GLOW_SOFT_SIZE = 0.16f;
    private static final float GLOW_CORE_ALPHA = 0.74f;
    private static final float GLOW_SOFT_ALPHA = 0.32f;
    private static final float AIM_TRAJECTORY_LINE_WIDTH = 1.0f;
    private static final float AIM_TRAJECTORY_DASH_LENGTH = 0.17f;
    private static final float AIM_TRAJECTORY_DASH_GAP = 0.105f;
    private static final float AIM_TRAJECTORY_ALPHA_MIN = 0.08f;
    private static final float AIM_TRAJECTORY_ALPHA_MAX = 0.58f;
    private static final double AIM_TRAJECTORY_MIN_CAMERA_DISTANCE_SQ = 0.64;
    private static final double AIM_SMOOTH_RATE = 19.0;
    private static final double AIM_SMOOTH_MAX_DT = 0.05;
    private static final double AIM_SMOOTH_SNAP_DISTANCE_SQ = 9.0;
    private static final float IMPACT_CORE_SIZE = 0.24f;
    private static final float IMPACT_SOFT_SIZE = 0.48f;
    private static final float IMPACT_CORE_ALPHA = 0.95f;
    private static final float IMPACT_SOFT_ALPHA = 0.42f;
    private static final double IMPACT_BOX_EXPAND = 0.03;
    private static final int ENTITY_HIT_FILL_ALPHA = 34;
    private static final int ENTITY_HIT_LINE_ALPHA = 170;
    private static final float ENTITY_HIT_LINE_WIDTH = 1.5f;
    private static final float PLATE_RADIUS = 3.6f;
    private static final float PLATE_TEXT_SCALE = 0.84f;
    private static final float PLATE_HEIGHT = 19.0f;
    private static final float PLATE_PAD_X = 3.6f;
    private static final float PLATE_ICON_SIZE = 15.0f;
    private static final float PLATE_ICON_TEXT_GAP = 3.6f;
    private static final float PLATE_TEXT_OFFSET_Y = 0.0f;
    private static final float TRAJECTORY_LINE_WIDTH = 1.35f;
    private static final float TRAJECTORY_LINE_ALPHA_START = 0.16f;
    private static final float TRAJECTORY_LINE_ALPHA_END = 0.78f;
    private static final float ENTITY_HIT_OUTLINE_WIDTH = 1.2f;
    private static final float IMPACT_DECAL_RADIUS = 0.38f;
    private static final float IMPACT_DECAL_EDGE_SOFTNESS = 0.018f;
    private static final float IMPACT_DECAL_STROKE_WIDTH = 0.022f;
    private static final float IMPACT_DECAL_PATTERN_SCALE = 22.0f;
    private static final float IMPACT_DECAL_FILL_ALPHA = 0.07f;
    private static final float IMPACT_DECAL_STROKE_ALPHA = 0.90f;
    private static final float IMPACT_DECAL_PATTERN_STRENGTH = 0.68f;
    private static final float IMPACT_DECAL_QUAD_PADDING = 1.16f;
    private static final double IMPACT_DECAL_OFFSET = 0.004;
    private static final float AIM_DECAL_RADIUS = 0.48f;
    private static final float AIM_DECAL_EDGE_SOFTNESS = 0.014f;
    private static final float AIM_DECAL_LINE_WIDTH = 0.020f;
    private static final float AIM_DECAL_PRIMARY_ALPHA = 0.90f;
    private static final float AIM_DECAL_SECONDARY_ALPHA = 0.54f;
    private static final float AIM_DECAL_FILL_ALPHA = 0.035f;
    private static final float AIM_DECAL_QUAD_PADDING = 1.15f;
    private static final double AIM_DECAL_OFFSET = 0.0045;

    private final Minecraft mc = Minecraft.getInstance();

    @SettingId(SETTING_LINE_COLOR) private final RGBColorValue lineColorValue = new RGBColorValue("pred_line_color", "#11C7C7");
    @SettingId(SETTING_PEARL_CUSTOM_COLOR) private final BooleanValue pearlColorToggle = new BooleanValue("pred_pearl_custom_color", false);
    @SettingId(SETTING_PEARL_COLOR) private final RGBColorValue pearlColorValue =
            new RGBColorValue("pred_pearl_color", "#C68CFF").visibleWhen(pearlColorToggle::get);
    @SettingId(SETTING_MAX_SIM_TICKS) private final NumberValue<Integer> maxSimTicks =
            new NumberValue<Integer>("pred_max_ticks", 120, 20, 600);
    @SettingId(SETTING_PEARL_MAX_SIM_TICKS) private final NumberValue<Integer> pearlMaxSimTicks =
            new NumberValue<Integer>("pred_pearl_max_ticks", 160, 20, 1000);
    @SettingId(SETTING_MAX_PROJECTILES) private final NumberValue<Integer> maxProjectiles =
            new NumberValue<Integer>("pred_max_projectiles", 48, 1, 256);
    @SettingId(SETTING_PEARL_MAX_PROJECTILES) private final NumberValue<Integer> pearlMaxProjectiles =
            new NumberValue<Integer>("pred_pearl_max_projectiles", 12, 1, 128);
    @SettingId(SETTING_SHOW_TIMER_PLATE) private final BooleanValue showTimerPlateValue = new BooleanValue("pred_show_timer_plate", true);
    @SettingId(SETTING_AIM_TRAJECTORY) private final BooleanValue aimTrajectoryValue = new BooleanValue("pred_aim_trajectory", true);
    @SettingId(SETTING_AIM_INDICATOR) private final BooleanValue aimIndicatorValue = new BooleanValue("pred_aim_indicator", false);
    @SettingId(SETTING_TARGETHUD_ON_AIM) private final BooleanValue targetHudOnAimValue = new BooleanValue("pred_targethud_on_aim", false);
    @SettingId(SETTING_GLOW_WALLS) private final BooleanValue glowWallsValue = new BooleanValue("pred_glow_walls", false);
    @SettingId(SETTING_TNT_TIMER) private final BooleanValue tntTimerValue = new BooleanValue("pred_tnt_timer", true);
    @SettingId(SETTING_TNT_COLOR) private final RGBColorValue tntColorValue =
            new RGBColorValue("pred_tnt_color", "#FF5555").visibleWhen(tntTimerValue::get);
    @SettingId(SETTING_PROJECTILES) private final BooleanGroupValue kindToggles = new BooleanGroupValue("pred_kind_toggles", List.of(OPTION_ARROW, OPTION_TRIDENT, OPTION_FIREBALL, OPTION_WIND_CHARGE, OPTION_FIREWORK, OPTION_SNOWBALL, OPTION_EGG, OPTION_POTION_SPLASH, OPTION_POTION_LINGERING));

    private ItemStack tntTimerIcon = ItemStack.EMPTY;
    private final List<TimerPlate> timerPlates = new ArrayList<>();
    private final List<PrimedTnt> cachedTnt = new ArrayList<>();
    private ClientLevel cachedTntLevel;
    private long cachedTntTick = Long.MIN_VALUE;
    private static final double[] TNT_SCREEN = new double[3];
    private static final String[] TIME_CACHE = new String[6000];
    private ClientLevel cachedProjectileLevel;
    private long cachedProjectileTick = Long.MIN_VALUE;
    private List<TrajectoryResult> cachedProjectileResults = Collections.emptyList();
    private List<Vec3> smoothedAimPoints = List.of();
    private Vec3 smoothedAimHitPos;
    private Vec3 smoothedAimNormal;
    private Kind smoothedAimKind;
    private Entity smoothedAimEntity;
    private long lastAimSmoothNanos;

    private static boolean canHitPredictedEntity(Entity projectile, Entity entity, AABB collisionBox) {
        if (projectile == null || entity == null || !entity.isAlive() || !entity.canBeHitByProjectile()) {
            return false;
        }

        if (projectile instanceof Projectile projectileEntity) {
            Entity owner = projectileEntity.getOwner();
            if (owner != null && !hasPredictedLeftOwner(owner, entity, collisionBox)) {
                return !owner.isPassengerOfSameVehicle(entity);
            }
        }

        return true;
    }

    private static boolean hasPredictedLeftOwner(Entity owner, Entity entity, AABB collisionBox) {
        if (owner == null || collisionBox == null) {
            return true;
        }
        return owner.getRootVehicle()
                .getSelfAndPassengers()
                .filter(Entity::isPickable)
                .noneMatch(passenger -> collisionBox.intersects(passenger.getBoundingBox()));
    }

    private static void addGradientLine(MeshBuilder mesh, Vec3 from, Vec3 to, int startColor, int endColor) {
        if (mesh == null || from == null || to == null) return;
        mesh.ensureLineCapacity();
        int i1 = mesh.vec3(from.x, from.y, from.z).colorArgb(startColor).next();
        int i2 = mesh.vec3(to.x, to.y, to.z).colorArgb(endColor).next();
        mesh.line(i1, i2);
    }

    private static Vec3 resolveDecalNormal(Vec3 normal) {
        return normal == null || normal.lengthSqr() < 1.0E-6
                ? new Vec3(0.0, 1.0, 0.0)
                : normal.normalize();
    }

    private static Vec3 resolveDecalTangent(Vec3 normal, Vec3 preferredDirection) {
        Vec3 useNormal = resolveDecalNormal(normal);
        if (preferredDirection != null && preferredDirection.lengthSqr() > 1.0E-6) {
            Vec3 projected = preferredDirection.subtract(useNormal.scale(preferredDirection.dot(useNormal)));
            if (projected.lengthSqr() > 1.0E-6) {
                return projected.normalize();
            }
        }

        Vec3 axis = Math.abs(useNormal.y) < 0.95
                ? new Vec3(0.0, 1.0, 0.0)
                : new Vec3(1.0, 0.0, 0.0);
        Vec3 tangent = useNormal.cross(axis);
        return tangent.lengthSqr() < 1.0E-6
                ? new Vec3(1.0, 0.0, 0.0)
                : tangent.normalize();
    }

    private static Vec3 impactDirection(TrajectoryResult result) {
        if (result == null || result.points() == null || result.points().size() < 2) return null;
        List<Vec3> points = result.points();
        Vec3 direction = points.getLast().subtract(points.get(points.size() - 2));
        return direction.lengthSqr() > 1.0E-6 ? direction.normalize() : null;
    }

    private static void addImpactDecal(MeshBuilder mesh, Vec3 center, Vec3 normal, Vec3 preferredDirection,
                                       float radius, int argb) {
        addDecalQuad(
                mesh, center, normal, preferredDirection, radius, IMPACT_DECAL_QUAD_PADDING, IMPACT_DECAL_OFFSET, argb,
                1.0f / IMPACT_DECAL_QUAD_PADDING, IMPACT_DECAL_EDGE_SOFTNESS, IMPACT_DECAL_STROKE_WIDTH, IMPACT_DECAL_PATTERN_SCALE,
                IMPACT_DECAL_FILL_ALPHA, IMPACT_DECAL_STROKE_ALPHA, IMPACT_DECAL_PATTERN_STRENGTH, 0.0f
        );
    }

    private static void addAimDecal(MeshBuilder mesh, Vec3 center, Vec3 normal, Vec3 preferredDirection,
                                    float radius, int argb, float pulse) {
        addDecalQuad(
                mesh, center, normal, preferredDirection, radius, AIM_DECAL_QUAD_PADDING, AIM_DECAL_OFFSET, argb,
                1.0f / AIM_DECAL_QUAD_PADDING, AIM_DECAL_EDGE_SOFTNESS, AIM_DECAL_LINE_WIDTH, pulse,
                AIM_DECAL_PRIMARY_ALPHA, AIM_DECAL_SECONDARY_ALPHA, AIM_DECAL_FILL_ALPHA, 0.0f
        );
    }

    private static void addDecalQuad(MeshBuilder mesh, Vec3 center, Vec3 normal, Vec3 preferredDirection,
                                     float radius, float quadPadding, double offset, int argb,
                                     float p0, float p1, float p2, float p3,
                                     float q0, float q1, float q2, float q3) {
        if (mesh == null || center == null || radius <= 0.0f) return;

        Vec3 useNormal = resolveDecalNormal(normal);
        Vec3 tangent = resolveDecalTangent(useNormal, preferredDirection);
        Vec3 bitangent = useNormal.cross(tangent);
        if (bitangent.lengthSqr() < 1.0E-6) return;
        bitangent = bitangent.normalize();

        Vec3 offsetCenter = center.add(useNormal.scale(offset));
        float quadRadius = radius * quadPadding;
        Vec3 tangentScaled = tangent.scale(quadRadius);
        Vec3 bitangentScaled = bitangent.scale(quadRadius);
        Vec3 p00 = offsetCenter.subtract(tangentScaled).subtract(bitangentScaled);
        Vec3 p10 = offsetCenter.add(tangentScaled).subtract(bitangentScaled);
        Vec3 p11 = offsetCenter.add(tangentScaled).add(bitangentScaled);
        Vec3 p01 = offsetCenter.subtract(tangentScaled).add(bitangentScaled);

        mesh.ensureQuadCapacity();
        int i1 = addDecalVertex(mesh, p00, 0.0f, 0.0f, argb, p0, p1, p2, p3, q0, q1, q2, q3);
        int i2 = addDecalVertex(mesh, p10, 1.0f, 0.0f, argb, p0, p1, p2, p3, q0, q1, q2, q3);
        int i3 = addDecalVertex(mesh, p11, 1.0f, 1.0f, argb, p0, p1, p2, p3, q0, q1, q2, q3);
        int i4 = addDecalVertex(mesh, p01, 0.0f, 1.0f, argb, p0, p1, p2, p3, q0, q1, q2, q3);
        mesh.quad(i1, i2, i3, i4);
    }

    private static int addDecalVertex(MeshBuilder mesh, Vec3 pos, float u, float v, int argb,
                                      float p0, float p1, float p2, float p3,
                                      float q0, float q1, float q2, float q3) {
        return mesh.vec3(pos.x, pos.y, pos.z)
                .vec2(u, v)
                .colorArgb(argb)
                .vec4(p0, p1, p2, p3)
                .vec4(q0, q1, q2, q3)
                .next();
    }

    private static Vec3 resolveImpactNormal(HitResult hit, Vec3 velocity) {
        if (hit instanceof net.minecraft.world.phys.BlockHitResult blockHit) {
            return Vec3.atLowerCornerOf(blockHit.getDirection().getUnitVec3i());
        }
        if (velocity != null && velocity.lengthSqr() > 1.0E-6) {
            return velocity.normalize();
        }
        return new Vec3(0.0, 1.0, 0.0);
    }

    private static double partialStepProgress(Vec3 from, Vec3 hitPos, double segmentLengthSq) {
        if (from == null || hitPos == null || segmentLengthSq <= 1.0E-6) {
            return 1.0;
        }
        return Math.clamp(from.distanceTo(hitPos) / Math.sqrt(segmentLengthSq), 0.0, 1.0);
    }

    private static Vec3 resolveEntityImpactNormal(AABB box, Vec3 hitPos, Vec3 fallbackVelocity) {
        if (box == null || hitPos == null) {
            return resolveImpactNormal(null, fallbackVelocity);
        }

        double dxMin = Math.abs(hitPos.x - box.minX);
        double dxMax = Math.abs(box.maxX - hitPos.x);
        double dyMin = Math.abs(hitPos.y - box.minY);
        double dyMax = Math.abs(box.maxY - hitPos.y);
        double dzMin = Math.abs(hitPos.z - box.minZ);
        double dzMax = Math.abs(box.maxZ - hitPos.z);

        double best = dxMin;
        Vec3 normal = new Vec3(-1.0, 0.0, 0.0);
        if (dxMax < best) {
            best = dxMax;
            normal = new Vec3(1.0, 0.0, 0.0);
        }
        if (dyMin < best) {
            best = dyMin;
            normal = new Vec3(0.0, -1.0, 0.0);
        }
        if (dyMax < best) {
            best = dyMax;
            normal = new Vec3(0.0, 1.0, 0.0);
        }
        if (dzMin < best) {
            best = dzMin;
            normal = new Vec3(0.0, 0.0, -1.0);
        }
        if (dzMax < best) {
            normal = new Vec3(0.0, 0.0, 1.0);
        }
        return normal;
    }

    private static void addBillboardQuad(MeshBuilder mesh, double cx, double cy, double cz,
                                         float size, Quaternionf camRot, int argb) {
        Vector3f right = new Vector3f(1.0f, 0.0f, 0.0f).rotate(camRot).mul(size);
        Vector3f up = new Vector3f(0.0f, 1.0f, 0.0f).rotate(camRot).mul(size);

        double p1x = cx - right.x() - up.x();
        double p1y = cy - right.y() - up.y();
        double p1z = cz - right.z() - up.z();
        double p2x = cx + right.x() - up.x();
        double p2y = cy + right.y() - up.y();
        double p2z = cz + right.z() - up.z();
        double p3x = cx + right.x() + up.x();
        double p3y = cy + right.y() + up.y();
        double p3z = cz + right.z() + up.z();
        double p4x = cx - right.x() + up.x();
        double p4y = cy - right.y() + up.y();
        double p4z = cz - right.z() + up.z();

        mesh.ensureQuadCapacity();
        int i1 = mesh.vec3(p1x, p1y, p1z).vec2(0.0, 1.0).colorArgb(argb).next();
        int i2 = mesh.vec3(p2x, p2y, p2z).vec2(1.0, 1.0).colorArgb(argb).next();
        int i3 = mesh.vec3(p3x, p3y, p3z).vec2(1.0, 0.0).colorArgb(argb).next();
        int i4 = mesh.vec3(p4x, p4y, p4z).vec2(0.0, 0.0).colorArgb(argb).next();
        mesh.quad(i1, i2, i3, i4);
    }

    private static void addFilledBox(Renderer3D renderer, AABB box, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        double minX = box.minX;
        double minY = box.minY;
        double minZ = box.minZ;
        double maxX = box.maxX;
        double maxY = box.maxY;
        double maxZ = box.maxZ;

        renderer.quad(minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ, r, g, b, a);
        renderer.quad(minX, maxY, minZ, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ, r, g, b, a);
        renderer.quad(minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ, r, g, b, a);
        renderer.quad(minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ, maxX, minY, minZ, r, g, b, a);
        renderer.quad(maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ, maxX, minY, maxZ, r, g, b, a);
        renderer.quad(minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ, r, g, b, a);
    }

    private static void addOutlineBox(Renderer3D renderer, AABB box, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        double minX = box.minX;
        double minY = box.minY;
        double minZ = box.minZ;
        double maxX = box.maxX;
        double maxY = box.maxY;
        double maxZ = box.maxZ;

        renderer.line(minX, minY, minZ, maxX, minY, minZ, r, g, b, a);
        renderer.line(maxX, minY, minZ, maxX, minY, maxZ, r, g, b, a);
        renderer.line(maxX, minY, maxZ, minX, minY, maxZ, r, g, b, a);
        renderer.line(minX, minY, maxZ, minX, minY, minZ, r, g, b, a);

        renderer.line(minX, maxY, minZ, maxX, maxY, minZ, r, g, b, a);
        renderer.line(maxX, maxY, minZ, maxX, maxY, maxZ, r, g, b, a);
        renderer.line(maxX, maxY, maxZ, minX, maxY, maxZ, r, g, b, a);
        renderer.line(minX, maxY, maxZ, minX, maxY, minZ, r, g, b, a);

        renderer.line(minX, minY, minZ, minX, maxY, minZ, r, g, b, a);
        renderer.line(maxX, minY, minZ, maxX, maxY, minZ, r, g, b, a);
        renderer.line(maxX, minY, maxZ, maxX, maxY, maxZ, r, g, b, a);
        renderer.line(minX, minY, maxZ, minX, maxY, maxZ, r, g, b, a);
    }

    private static int multiplyAlpha(int argb, float alphaMultiplier) {
        int baseAlpha = (argb >>> 24) & 0xFF;
        int alpha = Math.max(0, Math.min(255, Math.round(baseAlpha * Math.max(0.0f, alphaMultiplier))));
        return (argb & 0x00FFFFFF) | (alpha << 24);
    }

    private static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }

    private static Kind kindFromParams(ItemStack stack) {
        if (stack == null) return Kind.ARROW;
        if (stack.is(Items.TRIDENT)) return Kind.TRIDENT;
        if (stack.is(Items.SPLASH_POTION)) return Kind.POTION_SPLASH;
        if (stack.is(Items.LINGERING_POTION)) return Kind.POTION_LINGERING;
        if (stack.is(Items.SNOWBALL)) return Kind.SNOWBALL;
        if (stack.is(Items.EGG)) return Kind.EGG;
        if (stack.is(Items.FIREWORK_ROCKET)) return Kind.FIREWORK;
        if (stack.is(Items.WIND_CHARGE)) return Kind.WIND_CHARGE;
        if (stack.is(Items.FIRE_CHARGE)) return Kind.FIREBALL;
        if (stack.is(Items.ENDER_PEARL)) return Kind.PEARL_ENTITY;
        return Kind.ARROW;
    }

    private static Kind kindFromProjectile(Entity entity) {
        if (entity instanceof ThrownTrident) return Kind.TRIDENT;
        if (entity instanceof AbstractThrownPotion potion) {
            return potion.getItem().is(Items.LINGERING_POTION) ? Kind.POTION_LINGERING : Kind.POTION_SPLASH;
        }
        if (entity instanceof Snowball) return Kind.SNOWBALL;
        if (entity instanceof ThrownEgg) return Kind.EGG;
        if (entity instanceof FireworkRocketEntity) return Kind.FIREWORK;
        if (entity instanceof WindCharge) return Kind.WIND_CHARGE;
        if (entity instanceof Fireball) return Kind.FIREBALL;
        if (entity instanceof ThrownEnderpearl) return Kind.PEARL_ENTITY;
        return Kind.ARROW;
    }

    @Override
    public void onDisable() {
        TargetManager.clear(this);
        resetAimSmoothing();
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || mc.level == null) {
            TargetManager.clear(this);
            resetAimSmoothing();
            return;
        }

        List<TrajectoryResult> results = simulateProjectiles(tickDelta);
        // The aim simulation only feeds the aim trajectory, the aim indicator and the aim-driven target HUD.
        boolean aimNeeded = aimTrajectoryValue.get() || aimIndicatorValue.get() || targetHudOnAimValue.get();
        AimPrediction rawAim = aimNeeded && mc.player != null ? computeAimPrediction(mc.player, tickDelta) : null;
        AimPrediction aim = smoothAimPrediction(rawAim);
        updatePredictionTarget(aim);

        int baseColor = lineColorValue.getArgb();
        if (aimTrajectoryValue.get()) {
            renderAimTrajectory(renderer, tickDelta, baseColor, aim);
        }
        if (aimIndicatorValue.get()) {
            renderAimIndicatorWorld(renderer, tickDelta, aim);
        }

        if (results.isEmpty()) return;

        renderLineTrajectories(renderer, results, baseColor);
        renderImpactEffects(renderer, results, baseColor, tickDelta);
    }

    @Override
    public void renderHud(UiDrawContext renderer, TextRenderer textRenderer, net.minecraft.client.gui.GuiGraphicsExtractor ctx, float tickDelta) {
        if (!isEnabled() || mc.level == null) return;

        boolean showPlate = showTimerPlateValue.get();
        timerPlates.clear();
        List<TrajectoryResult> results = showPlate ? simulateProjectiles(tickDelta) : Collections.emptyList();
        if (showPlate && !results.isEmpty()) {
            for (TrajectoryResult res : results) {
                if (res.points.isEmpty() || (res.kind == Kind.PEARL_ENTITY && res.impactPos == null)) continue;
                Vec3 end = res.points.getLast();
                Vec3 screen = ScreenProjection.worldToScreen(end, tickDelta);
                if (screen == null) continue;
                drawTimerPlate(renderer, textRenderer, res, (float) screen.x, (float) screen.y);
            }
        }

        if (tntTimerValue.get()) {
            drawTntTimers(renderer, textRenderer, tickDelta);
        }

    }

    @Override
    public void renderHudForeground(UiDrawContext renderer, TextRenderer textRenderer, net.minecraft.client.gui.GuiGraphicsExtractor ctx, float tickDelta) {
        if (!isEnabled() || mc.level == null) return;
        if (timerPlates.isEmpty()) return;

        int seed = 0;
        List<TimerPlate> plates = timerPlates.isEmpty() ? List.of() : new ArrayList<>(timerPlates);
        for (TimerPlate plate : plates) {
            if (plate.iconStack().isEmpty()) continue;
            CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.at(
                    plate.iconStack(),
                    plate.iconX(),
                    plate.iconY(),
                    plate.iconScale(),
                    seed++,
                    UiItemComponent.ITEM_OVERLAY_NONE,
                    null
            ));
        }
        if (!plates.isEmpty()) {
            TextRenderer tr = BuiltinFontCatalog.ONEST_MEDIUM.renderer(textRenderer);
            tr.begin(PLATE_TEXT_SCALE);
            RenderColor white = new RenderColor(0xFFFFFFFF);
            for (TimerPlate plate : plates) {
                tr.render(plate.text(), plate.textX(), plate.textY(), white, false);
            }
            tr.end();
        }
    }

    /**
     * Thrown-projectile trajectories only depend on entity positions/velocities and world blocks, all of
     * which advance per game tick, so the whole simulation (a ray clip plus an entity sweep per simulated
     * tick per projectile) is done once per tick and shared by the world and HUD passes instead of being
     * redone every frame in both.
     */
    private List<TrajectoryResult> simulateProjectiles(float tickDelta) {
        ClientLevel world = mc.level;
        if (world == null) return Collections.emptyList();

        long tick = world.getGameTime();
        if (world == cachedProjectileLevel && tick == cachedProjectileTick) {
            return cachedProjectileResults;
        }
        List<TrajectoryResult> computed = computeProjectileTrajectories(world, tickDelta);
        cachedProjectileLevel = world;
        cachedProjectileTick = tick;
        cachedProjectileResults = computed;
        return computed;
    }

    private static boolean isPredictedProjectile(Entity e) {
        return e instanceof ThrownEnderpearl
                || e instanceof AbstractArrow
                || e instanceof Fireball
                || e instanceof WindCharge
                || e instanceof FireworkRocketEntity
                || e instanceof Snowball
                || e instanceof ThrownEgg
                || e instanceof AbstractThrownPotion;
    }

    private List<TrajectoryResult> computeProjectileTrajectories(ClientLevel world, float tickDelta) {
        List<TrajectoryResult> out = new ArrayList<>();

        // Sorting every rendered entity by distance (with a fresh distanceToSqr per comparison) was the
        // hot spot; only projectile types can ever produce a trajectory, so filter before sorting. The
        // sort is stable, so the relative order of projectiles is unchanged.
        List<Entity> candidates = ClientWorldView.of(world).liveObservedEntities(Entity.class, Predictions::isPredictedProjectile);
        if (candidates.isEmpty()) return out;
        Player self = mc.player;
        if (self != null && candidates.size() > 1) {
            double[] distances = new double[candidates.size()];
            for (int i = 0; i < distances.length; i++) distances[i] = candidates.get(i).distanceToSqr(self);
            Integer[] order = new Integer[distances.length];
            for (int i = 0; i < order.length; i++) order[i] = i;
            java.util.Arrays.sort(order, (a, b) -> Double.compare(distances[a], distances[b]));
            List<Entity> sorted = new ArrayList<>(order.length);
            for (Integer index : order) sorted.add(candidates.get(index));
            candidates = sorted;
        }
        int limit = Math.max(1, maxProjectiles.get());
        int processed = 0;
        int pearlProcessed = 0;

        for (Entity e : candidates) {
            if (!e.isAlive()) continue;
            if (!(e instanceof ThrownEnderpearl)) continue;
            if (pearlProcessed >= pearlMaxProjectiles.get()) break;

            TrajectoryResult res = simulateEntity(e, Kind.PEARL_ENTITY, tickDelta);
            if (res != null) out.add(res);
            pearlProcessed++;
        }

        for (Entity e : candidates) {
            if (!e.isAlive()) continue;
            if (e instanceof ThrownEnderpearl) continue;
            if (processed >= limit) break;

            switch (e) {
                case ThrownTrident trident -> {
                    if (isKindDisabled(OPTION_TRIDENT)) continue;
                    if (trident.isNoPhysics() || isInGround(trident)) continue;
                    TrajectoryResult res = simulateEntity(trident, Kind.TRIDENT, tickDelta);
                    if (res != null) out.add(res);
                    processed++;
                }
                case AbstractArrow arrow -> {
                    if (isKindDisabled(OPTION_ARROW)) continue;
                    if (arrow.isNoPhysics() || isInGround(arrow)) continue;
                    TrajectoryResult res = simulateEntity(arrow, Kind.ARROW, tickDelta);
                    if (res != null) out.add(res);
                    processed++;
                }
                case Fireball fireball -> {
                    if (isKindDisabled(OPTION_FIREBALL)) continue;
                    TrajectoryResult res = simulateEntity(fireball, Kind.FIREBALL, tickDelta);
                    if (res != null) out.add(res);
                    processed++;
                }
                case WindCharge windCharge -> {
                    if (isKindDisabled(OPTION_WIND_CHARGE)) continue;
                    TrajectoryResult res = simulateEntity(windCharge, Kind.WIND_CHARGE, tickDelta);
                    if (res != null) out.add(res);
                    processed++;
                }
                case FireworkRocketEntity firework -> {
                    if (isKindDisabled(OPTION_FIREWORK)) continue;
                    TrajectoryResult res = simulateEntity(firework, Kind.FIREWORK, tickDelta);
                    if (res != null) out.add(res);
                    processed++;
                }
                case Snowball snowball -> {
                    if (isKindDisabled(OPTION_SNOWBALL)) continue;
                    TrajectoryResult res = simulateEntity(snowball, Kind.SNOWBALL, tickDelta);
                    if (res != null) out.add(res);
                    processed++;
                }
                case ThrownEgg egg -> {
                    if (isKindDisabled(OPTION_EGG)) continue;
                    TrajectoryResult res = simulateEntity(egg, Kind.EGG, tickDelta);
                    if (res != null) out.add(res);
                    processed++;
                }
                case AbstractThrownPotion potion -> {
                    boolean lingering = potion.getItem().is(Items.LINGERING_POTION);
                    boolean splash = potion.getItem().is(Items.SPLASH_POTION) || !lingering;
                    if (lingering && isKindDisabled(OPTION_POTION_LINGERING)) continue;
                    if (splash && isKindDisabled(OPTION_POTION_SPLASH)) continue;
                    Kind kind = lingering ? Kind.POTION_LINGERING : Kind.POTION_SPLASH;
                    TrajectoryResult res = simulateEntity(potion, kind, tickDelta);
                    if (res != null) out.add(res);
                    processed++;
                }
                default -> {
                }
            }
        }

        return out;
    }

    private TrajectoryResult simulateEntity(Entity e, Kind kind, float tickDelta) {
        ClientLevel world = mc.level;
        if (world == null) return null;

        if (e instanceof ThrownEnderpearl pearl) {
            return pearlResult(PearlTrajectoryPredictor.observed(pearl, Math.max(1, pearlMaxSimTicks.get())));
        }
        Vec3 pos = e.position();
        Vec3 vel = e.getDeltaMovement();

        List<Vec3> points = new ArrayList<>();
        points.add(pos);

        double t = 0.0;
        int maxTicks = Math.max(1, maxSimTicks.get());
        int hitColor = 0;
        long impactTick = world.getGameTime();
        Vec3 impactPos = null;
        Vec3 impactNormal = null;
        Entity hitEntity = null;
        boolean hitBlock = false;

        for (int i = 0; i < maxTicks; i++) {
            Vec3 segmentStart = pos;
            ProjectileFlightStep.Step step = ProjectileFlightStep.observed(e, vel, e.isInWater());
            if (step == null) {
                Vec3 legacyVelocity = vel.scale(0.99).add(0.0, -e.getGravity(), 0.0);
                step = new ProjectileFlightStep.Step(legacyVelocity, legacyVelocity);
            }
            Vec3 simulatedVelocity = step.displacement();
            Vec3 simulatedPos = pos.add(simulatedVelocity);
            double segmentLengthSq = segmentStart.distanceToSqr(simulatedPos);

            HitResult hit = world.clip(new ClipContext(
                    segmentStart,
                    simulatedPos,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    e
            ));

            EntityCollision entityCollision = getEntityCollision(e, segmentStart, simulatedPos);
            boolean hasBlockHit = hit.getType() != HitResult.Type.MISS;
            boolean useEntityHit = entityCollision != null
                    && (!hasBlockHit || segmentStart.distanceToSqr(entityCollision.hitPos()) <= segmentStart.distanceToSqr(hit.getLocation()));

            if (useEntityHit) {
                hitColor = (entityCollision.entity() == mc.player) ? HIT_SELF_COLOR : HIT_ENTITY_COLOR;
                Vec3 entityHitPos = entityCollision.hitPos();
                t += partialStepProgress(segmentStart, entityHitPos, segmentLengthSq);
                points.add(entityHitPos);
                impactTick = world.getGameTime() + (long) Math.ceil(t);
                impactPos = entityHitPos;
                impactNormal = entityCollision.hitNormal();
                hitEntity = entityCollision.entity();
                break;
            } else if (hasBlockHit) {
                Vec3 blockHitPos = hit.getLocation();
                t += partialStepProgress(segmentStart, blockHitPos, segmentLengthSq);
                points.add(blockHitPos);
                impactTick = world.getGameTime() + (long) Math.ceil(t);
                impactPos = blockHitPos;
                impactNormal = resolveImpactNormal(hit, simulatedVelocity);
                hitBlock = true;
                break;
            }

            pos = simulatedPos;
            vel = step.nextVelocity();
            t += 1.0;
            points.add(pos);
            impactTick = world.getGameTime() + (long) Math.ceil(t);
        }

        ItemStack icon = switch (kind) {
            case PEARL_ENTITY -> new ItemStack(Items.ENDER_PEARL);
            case TRIDENT -> new ItemStack(Items.TRIDENT);
            case FIREBALL -> new ItemStack(Items.FIRE_CHARGE);
            case WIND_CHARGE -> new ItemStack(Items.WIND_CHARGE);
            case FIREWORK -> new ItemStack(Items.FIREWORK_ROCKET);
            case SNOWBALL -> new ItemStack(Items.SNOWBALL);
            case EGG -> new ItemStack(Items.EGG);
            case POTION_SPLASH -> new ItemStack(Items.SPLASH_POTION);
            case POTION_LINGERING -> new ItemStack(Items.LINGERING_POTION);
            default -> new ItemStack(Items.ARROW);
        };

        int color = hitColor;
        if (color == 0 && kind == Kind.PEARL_ENTITY && pearlColorToggle.get()) {
            color = pearlColorValue.getArgb();
        }

        return new TrajectoryResult(points, t, impactTick, icon, color, kind, impactPos, impactNormal, hitEntity, hitBlock);
    }

    private EntityCollision getEntityCollision(Entity movingEntity, Vec3 startPos, Vec3 endPos) {
        Vec3 direction = endPos.subtract(startPos);
        if (direction.lengthSqr() == 0.0) {
            return null;
        }

        AABB projectileBox = movingEntity.getBoundingBox().move(startPos.subtract(movingEntity.position()));
        AABB collisionBox = projectileBox.expandTowards(direction).inflate(0.5);
        EntityHitResult hitResult = ProjectileUtil.getEntityHitResult(
                movingEntity,
                startPos,
                endPos,
                collisionBox,
                entity -> canHitPredictedEntity(movingEntity, entity, collisionBox)
                        && entity instanceof LivingEntity
                        && !(entity instanceof ItemEntity)
                        && !(entity instanceof ExperienceOrb)
                        && entity != movingEntity,
                direction.lengthSqr()
        );
        if (hitResult == null) {
            return null;
        }

        return new EntityCollision(
                hitResult.getEntity(),
                hitResult.getLocation(),
                resolveEntityImpactNormal(hitResult.getEntity().getBoundingBox(), hitResult.getLocation(), direction)
        );
    }

    private TrajectoryResult pearlResult(ProjectileTrajectory trajectory) {
        if (trajectory.samples().size() < 2) return null;
        var points = trajectory.samples().stream().map(ProjectileTrajectory.Sample::position).toList();
        var last = trajectory.samples().getLast();
        var impact = trajectory.impact();
        Entity hitEntity = null;
        Vec3 normal = null;
        if (impact != null && impact.face() != null) {
            var face = impact.face();
            normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        } else if (impact != null && impact.entity() != null && mc.level != null) {
            Entity entity = mc.level.getEntity(impact.entity().networkId());
            if (entity != null && !entity.isRemoved()
                    && ClientWorldView.of(mc.level).identity(entity).equals(impact.entity())) {
                hitEntity = entity;
                normal = resolveEntityImpactNormal(entity.getBoundingBox(), impact.position(), last.velocity());
            }
        }
        int color = hitEntity == null ? (pearlColorToggle.get() ? pearlColorValue.getArgb() : 0)
                : hitEntity == mc.player ? HIT_SELF_COLOR : HIT_ENTITY_COLOR;
        return new TrajectoryResult(points, last.elapsedTicks(),
                impact == null ? -1L : trajectory.observation().gameTick() + (long) Math.ceil(impact.elapsedTicks()),
                new ItemStack(Items.ENDER_PEARL), color, Kind.PEARL_ENTITY,
                impact == null ? null : impact.position(), normal, hitEntity,
                trajectory.termination() == ProjectileTrajectory.Termination.HIT_BLOCK);
    }

    private AimPrediction computeAimPrediction(Player player, float tickDelta) {
        InteractionHand hand = selectedAimHand(player);
        if (hand == null) return null;
        ItemStack stack = player.getItemInHand(hand);
        TrajectoryResult result;
        if (stack.is(Items.ENDER_PEARL)) {
            result = pearlResult(PearlTrajectoryPredictor.nominal(player, player.getYRot(), player.getXRot(),
                    Math.max(1, pearlMaxSimTicks.get())));
            // This presentation requires a real impact for its marker/TargetHUD.
            if (result == null || result.impactPos() == null) return null;
        } else {
            Projectile projectile = createHeldProjectile(player, tickDelta, hand, stack);
            if (projectile == null) return null;
            result = simulateEntity(projectile, kindFromProjectile(projectile), tickDelta);
        }
        if (result == null || result.points().isEmpty()) {
            return null;
        }

        Vec3 hitPos = result.impactPos() != null ? result.impactPos() : result.points().getLast();
        Entity hitEntity = result.hitEntity();
        Vec3 anchorPos;
        if (hitEntity instanceof LivingEntity living) {
            anchorPos = living.getPosition(tickDelta).add(0.0, living.getBbHeight() * 0.5, 0.0);
        } else if (hitEntity != null) {
            anchorPos = hitEntity.getBoundingBox().getCenter();
        } else {
            anchorPos = hitPos;
        }

        return new AimPrediction(hitEntity, hitPos, anchorPos, result.impactNormal(), result.iconStack(), result);
    }

    private AimPrediction smoothAimPrediction(AimPrediction raw) {
        if (raw == null || raw.trajectory() == null || raw.trajectory().points().isEmpty()) {
            resetAimSmoothing();
            return null;
        }

        long now = System.nanoTime();
        List<Vec3> rawPoints = raw.trajectory().points();
        boolean snap = smoothedAimPoints.isEmpty()
                || smoothedAimKind != raw.trajectory().kind()
                || smoothedAimEntity != raw.entity()
                || smoothedAimPoints.getFirst().distanceToSqr(rawPoints.getFirst()) > AIM_SMOOTH_SNAP_DISTANCE_SQ;

        if (snap) {
            smoothedAimPoints = List.copyOf(rawPoints);
            smoothedAimHitPos = raw.hitPos();
            smoothedAimNormal = raw.hitNormal();
            smoothedAimKind = raw.trajectory().kind();
            smoothedAimEntity = raw.entity();
            lastAimSmoothNanos = now;
            return raw;
        }

        double dt = lastAimSmoothNanos == 0L
                ? (1.0 / 60.0)
                : Math.min(AIM_SMOOTH_MAX_DT, Math.max(1.0 / 240.0, (now - lastAimSmoothNanos) * 1.0E-9));
        lastAimSmoothNanos = now;
        double alpha = 1.0 - Math.exp(-AIM_SMOOTH_RATE * dt);

        List<Vec3> nextPoints = new ArrayList<>(rawPoints.size());
        int count = rawPoints.size();
        for (int i = 0; i < count; i++) {
            double t = count <= 1 ? 0.0 : i / (double) (count - 1);
            Vec3 previous = samplePathByIndex(smoothedAimPoints, t);
            Vec3 current = rawPoints.get(i);
            double pointAlpha = Math.clamp(alpha * (0.92 + 0.18 * t), 0.0, 1.0);
            nextPoints.add(previous.lerp(current, pointAlpha));
        }

        Vec3 nextHit = smoothedAimHitPos == null
                ? raw.hitPos()
                : smoothedAimHitPos.lerp(raw.hitPos(), Math.clamp(alpha * 1.08, 0.0, 1.0));
        Vec3 nextNormal = smoothNormal(smoothedAimNormal, raw.hitNormal(), alpha);
        if (!nextPoints.isEmpty()) {
            nextPoints.set(nextPoints.size() - 1, nextHit);
        }

        smoothedAimPoints = List.copyOf(nextPoints);
        smoothedAimHitPos = nextHit;
        smoothedAimNormal = nextNormal;
        smoothedAimKind = raw.trajectory().kind();
        smoothedAimEntity = raw.entity();

        TrajectoryResult rawTrajectory = raw.trajectory();
        TrajectoryResult smoothedTrajectory = new TrajectoryResult(
                smoothedAimPoints,
                rawTrajectory.flightTicks(),
                rawTrajectory.impactTick(),
                rawTrajectory.iconStack(),
                rawTrajectory.argb(),
                rawTrajectory.kind(),
                nextHit,
                nextNormal,
                rawTrajectory.hitEntity(),
                rawTrajectory.hitBlock()
        );
        return new AimPrediction(raw.entity(), nextHit, raw.anchorPos(), nextNormal, raw.displayStack(), smoothedTrajectory);
    }

    private static Vec3 samplePathByIndex(List<Vec3> points, double t) {
        if (points == null || points.isEmpty()) return Vec3.ZERO;
        if (points.size() == 1) return points.getFirst();

        double scaled = Math.clamp(t, 0.0, 1.0) * (points.size() - 1);
        int index = Math.min(points.size() - 2, Math.max(0, (int) Math.floor(scaled)));
        double local = scaled - index;
        return points.get(index).lerp(points.get(index + 1), local);
    }

    private static Vec3 smoothNormal(Vec3 previous, Vec3 current, double alpha) {
        if (current == null || current.lengthSqr() < 1.0E-6) return previous;
        Vec3 normalizedCurrent = current.normalize();
        if (previous == null || previous.lengthSqr() < 1.0E-6) return normalizedCurrent;
        Vec3 mixed = previous.normalize().lerp(normalizedCurrent, Math.clamp(alpha, 0.0, 1.0));
        return mixed.lengthSqr() < 1.0E-6 ? normalizedCurrent : mixed.normalize();
    }

    private void resetAimSmoothing() {
        smoothedAimPoints = List.of();
        smoothedAimHitPos = null;
        smoothedAimNormal = null;
        smoothedAimKind = null;
        smoothedAimEntity = null;
        lastAimSmoothNanos = 0L;
    }

    private InteractionHand selectedAimHand(Player player) {
        if (isAimUsable(player, player.getItemInHand(InteractionHand.MAIN_HAND), InteractionHand.MAIN_HAND)) {
            return InteractionHand.MAIN_HAND;
        }
        return isAimUsable(player, player.getItemInHand(InteractionHand.OFF_HAND), InteractionHand.OFF_HAND)
                ? InteractionHand.OFF_HAND : null;
    }

    private Projectile createHeldProjectile(Player player, float tickDelta, InteractionHand hand, ItemStack handStack) {
        if (mc.level == null) return null;

        Projectile projectile = null;
        float speed = 0.0f;
        float roll = 0.0f;

        if (handStack.is(Items.SNOWBALL)) {
            projectile = new Snowball(mc.level, player, handStack);
            speed = 1.5f;
        } else if (handStack.is(Items.EGG)) {
            projectile = new ThrownEgg(mc.level, player, handStack);
            speed = 1.5f;
        } else if (handStack.is(Items.SPLASH_POTION) || handStack.is(Items.LINGERING_POTION)) {
            projectile = handStack.is(Items.LINGERING_POTION)
                    ? new ThrownLingeringPotion(mc.level, player, handStack)
                    : new ThrownSplashPotion(mc.level, player, handStack);
            speed = 0.5f;
            roll = -20.0f;
        } else if (handStack.is(Items.EXPERIENCE_BOTTLE)) {
            projectile = new ThrownExperienceBottle(mc.level, player, handStack);
            speed = 0.7f;
            roll = -20.0f;
        } else if (handStack.is(Items.WIND_CHARGE)) {
            projectile = new WindCharge(player, mc.level, player.position().x, player.getEyePosition().y, player.position().z);
            speed = 1.5f;
        } else if (handStack.is(Items.FIRE_CHARGE)) {
            projectile = new SmallFireball(mc.level, player, Vec3.ZERO);
            speed = 1.0f;
        } else if (handStack.is(Items.TRIDENT) && player.isUsingItem() && player.getUsedItemHand() == hand) {
            projectile = new ThrownTrident(mc.level, player, handStack);
            speed = 2.5f;
        } else if (handStack.is(Items.BOW) && player.isUsingItem() && player.getUsedItemHand() == hand) {
            float pull = BowItem.getPowerForTime(player.getTicksUsingItem());
            if (pull <= 0.0f) {
                return null;
            }
            ItemStack arrowStack = new ItemStack(Items.ARROW);
            projectile = new net.minecraft.world.entity.projectile.arrow.Arrow(mc.level, player, arrowStack, handStack);
            speed = 3.0f * pull;
        } else if (handStack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(handStack)) {
            ItemStack arrowStack = new ItemStack(Items.ARROW);
            projectile = new net.minecraft.world.entity.projectile.arrow.Arrow(mc.level, player, arrowStack, handStack);
            speed = 3.15f;
        }

        if (projectile == null) {
            return null;
        }

        Vec3 eye = player.getEyePosition(tickDelta);
        projectile.absSnapTo(eye.x, eye.y, eye.z);
        float viewPitch = player.getViewXRot(tickDelta);
        float viewYaw = player.getViewYRot(tickDelta);
        setHeldProjectileVelocity(projectile, player, viewPitch, viewYaw, roll, speed);
        return projectile;
    }

    private void setHeldProjectileVelocity(Projectile projectile, Entity shooter, float pitch, float yaw, float roll, float speed) {
        float x = -Mth.sin(yaw * ((float) Math.PI / 180.0f)) * Mth.cos(pitch * ((float) Math.PI / 180.0f));
        float y = -Mth.sin((pitch + roll) * ((float) Math.PI / 180.0f));
        float z = Mth.cos(yaw * ((float) Math.PI / 180.0f)) * Mth.cos(pitch * ((float) Math.PI / 180.0f));

        Vec3 velocity = new Vec3(x, y, z).normalize().scale(speed);
        projectile.setDeltaMovement(velocity);

        Vec3 movement = shooter.getKnownMovement();
        projectile.setDeltaMovement(projectile.getDeltaMovement().add(movement.x, shooter.onGround() ? 0.0 : movement.y, movement.z));
    }

    private boolean isAimUsable(Player player, ItemStack stack, InteractionHand hand) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }

        if (stack.is(Items.BOW) || stack.is(Items.TRIDENT)) {
            return player.isUsingItem() && player.getUsedItemHand() == hand && player.getUseItem() == stack;
        }

        if (stack.is(Items.CROSSBOW)) {
            return net.minecraft.world.item.CrossbowItem.isCharged(stack);
        }

        return stack.is(Items.ENDER_PEARL)
                || stack.is(Items.SNOWBALL)
                || stack.is(Items.EGG)
                || stack.is(Items.SPLASH_POTION)
                || stack.is(Items.LINGERING_POTION)
                || stack.is(Items.EXPERIENCE_BOTTLE)
                || stack.is(Items.FIRE_CHARGE)
                || stack.is(Items.WIND_CHARGE);
    }

    private boolean isKindDisabled(BooleanGroupValue.Member key) {
        // Ender pearls are always shown; caller must skip check for them.
        return !kindToggles.get(key);
    }

    private boolean isInGround(AbstractArrow arrow) {
        if (arrow == null) return false;
        try {
            return ((PersistentProjectileEntityAccessor) arrow).combatant$isInGround();
        } catch (Throwable t) {
            return false;
        }
    }

    private void drawTimerPlate(UiDrawContext renderer, TextRenderer textRenderer, TrajectoryResult res, float sx, float sy) {
        double seconds = res.flightTicks / 20.0;
        if (seconds <= 0.0) return;

        ItemStack iconStack = useItemIcon(res.kind) ? resolveTimerItem(res.kind) : ItemStack.EMPTY;
        Identifier iconId = iconStack.isEmpty() ? resolveTimerIcon(res.kind) : null;
        drawTimerPlate(renderer, textRenderer, formatTime(seconds), sx, sy, res.argb, iconStack, iconId);
    }

    private void drawTntTimers(UiDrawContext renderer, TextRenderer textRenderer, float tickDelta) {
        ClientLevel world = mc.level;
        if (world == null) return;

        long tick = world.getGameTime();
        if (world != cachedTntLevel || tick != cachedTntTick) {
            cachedTnt.clear();
            for (Entity entity : world.entitiesForRendering()) {
                if (entity instanceof PrimedTnt tnt) cachedTnt.add(tnt);
            }
            cachedTntLevel = world;
            cachedTntTick = tick;
        }
        if (cachedTnt.isEmpty()) return;

        int plateColor = tntColorValue.getArgb();
        double[] screen = TNT_SCREEN;
        for (int i = 0, n = cachedTnt.size(); i < n; i++) {
            PrimedTnt tnt = cachedTnt.get(i);
            if (!tnt.isAlive() || tnt.isRemoved()) continue;

            int fuse = tnt.getFuse();
            if (fuse < 0) continue;

            double lx = Mth.lerp((double) tickDelta, tnt.xo, tnt.getX());
            double ly = Mth.lerp((double) tickDelta, tnt.yo, tnt.getY());
            double lz = Mth.lerp((double) tickDelta, tnt.zo, tnt.getZ());
            if (!ScreenProjection.project(lx, ly + tnt.getBbHeight() + 0.5, lz, screen)) continue;

            double seconds = Math.max(0.0, (fuse - tickDelta) / 20.0);
            drawTimerPlate(
                    renderer,
                    textRenderer,
                    formatTime(seconds),
                    (float) screen[0],
                    (float) screen[1],
                    plateColor,
                    tntTimerIcon(),
                    null
            );
        }
    }

    private ItemStack tntTimerIcon() {
        if (tntTimerIcon.isEmpty()) {
            tntTimerIcon = new ItemStack(Items.TNT);
        }
        return tntTimerIcon;
    }

    private void drawTimerPlate(UiDrawContext renderer,
                                TextRenderer textRenderer,
                                String txt,
                                float sx,
                                float sy,
                                int argb,
                                ItemStack iconStack,
                                Identifier iconId) {
        if (txt == null || txt.isEmpty()) return;

        TextRenderer tr = BuiltinFontCatalog.ONEST_MEDIUM.renderer(textRenderer);
        float textW = (float) tr.getWidth(txt) * PLATE_TEXT_SCALE;
        float contentW = PLATE_ICON_SIZE + PLATE_ICON_TEXT_GAP + textW;
        float plateW = PLATE_PAD_X * 2.0f + contentW;
        float plateX = sx - plateW * 0.5f;
        float plateY = sy;

        MatteHudStyle.drawEspMattePlate(
                renderer,
                plateX,
                plateY,
                plateW,
                PLATE_HEIGHT,
                PLATE_RADIUS,
                1.0f
        );

        float iconX = plateX + PLATE_PAD_X;
        float iconY = plateY + (PLATE_HEIGHT - PLATE_ICON_SIZE) * 0.5f;
        float iconScale = PLATE_ICON_SIZE / 16.0f;
        if (iconStack == null || iconStack.isEmpty()) {
            iconStack = ItemStack.EMPTY;
            drawTimerIcon(iconId, iconX, iconY, PLATE_ICON_SIZE);
        }

        float textX = iconX + PLATE_ICON_SIZE + PLATE_ICON_TEXT_GAP;
        float textH = (float) tr.getHeight() * PLATE_TEXT_SCALE;
        float textY = plateY + (PLATE_HEIGHT - textH) * 0.5f + PLATE_TEXT_OFFSET_Y;
        timerPlates.add(new TimerPlate(textX, textY, txt, iconX, iconY, iconScale, iconStack));
    }

    private void drawTimerIcon(Identifier iconId, float x, float y, float size) {
        if (iconId == null) return;
        CombatantRenderSystem.ui().drawContext().submit(UiRoundedTextureComponent.roundedTexRect(
                x,
                y,
                size,
                size,
                1.5f,
                1.0f,
                0,
                0,
                1,
                1,
                0xFFFFFFFF,
                iconId
        ));
    }

    private boolean useItemIcon(Kind kind) {
        return kind == Kind.SNOWBALL
                || kind == Kind.EGG
                || kind == Kind.FIREBALL
                || kind == Kind.FIREWORK
                || kind == Kind.WIND_CHARGE;
    }

    private ItemStack resolveTimerItem(Kind kind) {
        return switch (kind) {
            case SNOWBALL -> new ItemStack(Items.SNOWBALL);
            case EGG -> new ItemStack(Items.EGG);
            case FIREBALL -> new ItemStack(Items.FIRE_CHARGE);
            case FIREWORK -> new ItemStack(Items.FIREWORK_ROCKET);
            case WIND_CHARGE -> new ItemStack(Items.WIND_CHARGE);
            default -> ItemStack.EMPTY;
        };
    }

    private Identifier resolveTimerIcon(Kind kind) {
        return switch (kind) {
            case PEARL_ENTITY -> Identifier.fromNamespaceAndPath("combatant", "textures/timers/pearl.png");
            case TRIDENT -> Identifier.fromNamespaceAndPath("combatant", "textures/timers/trident.png");
            case POTION_SPLASH, POTION_LINGERING ->
                    Identifier.fromNamespaceAndPath("combatant", "textures/timers/potion.png");
            case ARROW -> Identifier.fromNamespaceAndPath("combatant", "textures/timers/arrow.png");
            case FIREBALL, FIREWORK, WIND_CHARGE, SNOWBALL, EGG -> null;
        };
    }

    private void renderAimTrajectory(Renderer3D renderer, float tickDelta, int baseColor, AimPrediction pred) {
        Player player = mc.player;
        if (player == null || pred == null || pred.trajectory() == null) return;

        List<Vec3> points = pred.trajectory().points();
        if (points.size() < 2) return;

        boolean walls = glowWallsValue.get();
        RenderPipeline pipeline = walls
                ? WorldRenderPipelines.WORLD_COLORED_LINES_LIQUID_BLEND
                : WorldRenderPipelines.WORLD_COLORED_LINES_LIQUID_IGNORE;
        Renderer3D.DepthMode depthMode = walls ? Renderer3D.DepthMode.MAIN : Renderer3D.DepthMode.PRE_DEPTH;

        float prevWidth = RenderState.lineWidth;
        RenderState.lineWidth = AIM_TRAJECTORY_LINE_WIDTH;
        try {
            MeshBuilder mesh = renderer.batch(pipeline, depthMode);
            if (mesh == null) return;

            int color = pred.entity() != null
                    ? HIT_ENTITY_COLOR
                    : pred.trajectory().argb() != 0 ? pred.trajectory().argb() : baseColor;
            Vec3 cameraPos = RenderState.cameraPos != null ? RenderState.cameraPos : player.getEyePosition(tickDelta);
            addDashedAimPath(mesh, points, cameraPos, color);
        } finally {
            RenderState.lineWidth = prevWidth;
        }
    }

    private static void addDashedAimPath(MeshBuilder mesh, List<Vec3> points, Vec3 cameraPos, int color) {
        if (mesh == null || points == null || points.size() < 2) return;

        double totalLength = 0.0;
        for (int i = 1; i < points.size(); i++) {
            totalLength += points.get(i - 1).distanceTo(points.get(i));
        }
        if (totalLength <= 1.0E-6) return;

        double patternLength = AIM_TRAJECTORY_DASH_LENGTH + AIM_TRAJECTORY_DASH_GAP;
        double travelled = 0.0;
        for (int i = 1; i < points.size(); i++) {
            Vec3 from = points.get(i - 1);
            Vec3 to = points.get(i);
            double segmentLength = from.distanceTo(to);
            if (segmentLength <= 1.0E-6) continue;

            double local = 0.0;
            while (local < segmentLength - 1.0E-6) {
                double phase = (travelled + local) % patternLength;
                boolean inDash = phase < AIM_TRAJECTORY_DASH_LENGTH;
                double phaseRemaining = inDash
                        ? AIM_TRAJECTORY_DASH_LENGTH - phase
                        : patternLength - phase;
                double run = Math.min(segmentLength - local, Math.max(1.0E-5, phaseRemaining));

                if (inDash) {
                    double t0 = local / segmentLength;
                    double t1 = (local + run) / segmentLength;
                    Vec3 p0 = from.lerp(to, t0);
                    Vec3 p1 = from.lerp(to, t1);
                    if (cameraPos == null
                            || (p0.distanceToSqr(cameraPos) >= AIM_TRAJECTORY_MIN_CAMERA_DISTANCE_SQ
                            && p1.distanceToSqr(cameraPos) >= AIM_TRAJECTORY_MIN_CAMERA_DISTANCE_SQ)) {
                        float progress0 = (float) ((travelled + local) / totalLength);
                        float progress1 = (float) ((travelled + local + run) / totalLength);
                        float alpha0 = aimTrajectoryAlpha(progress0);
                        float alpha1 = aimTrajectoryAlpha(progress1);
                        addGradientLine(mesh, p0, p1, multiplyAlpha(color, alpha0), multiplyAlpha(color, alpha1));
                    }
                }
                local += run;
            }
            travelled += segmentLength;
        }
    }

    private static float aimTrajectoryAlpha(float progress) {
        float t = Math.clamp(progress, 0.0f, 1.0f);
        float headFade = Easing.SMOOTHSTEP.applyClampedIeee(Math.clamp(t / 0.14f, 0.0f, 1.0f));
        float tailFade = Easing.SMOOTHSTEP.applyClampedIeee(Math.clamp((1.0f - t) / 0.12f, 0.0f, 1.0f));
        float body = Mth.lerp(Easing.OUT_CUBIC.applyClampedIeee(t), AIM_TRAJECTORY_ALPHA_MIN, AIM_TRAJECTORY_ALPHA_MAX);
        return body * headFade * tailFade;
    }

    private void renderAimIndicatorWorld(Renderer3D renderer, float tickDelta, AimPrediction pred) {
        if (pred == null || mc.level == null) return;

        boolean walls = glowWallsValue.get();
        RenderPipeline pipeline = walls
                ? WorldRenderPipelines.WORLD_AIM_DECAL
                : WorldRenderPipelines.WORLD_AIM_DECAL_DEPTH;
        Renderer3D.DepthMode depthMode = walls ? Renderer3D.DepthMode.NONE : Renderer3D.DepthMode.PRE_DEPTH;
        MeshBuilder mesh = renderer.batch(pipeline, depthMode);
        if (mesh == null) return;

        int color = pred.entity() != null ? HIT_ENTITY_COLOR : lineColorValue.getArgb();
        float pulseTime = (mc.level.getGameTime() + tickDelta) * 0.075f;
        float pulse01 = (float) ((Math.sin(pulseTime) + 1.0) * 0.5);
        float pulse = 0.965f + 0.035f * Easing.SMOOTHSTEP.applyClampedIeee(pulse01);
        Vec3 normal = pred.hitNormal() != null ? pred.hitNormal() : new Vec3(0.0, 1.0, 0.0);
        Vec3 incoming = impactDirection(pred.trajectory());
        addAimDecal(mesh, pred.hitPos(), normal, incoming, AIM_DECAL_RADIUS * pulse, color, pulse01);
    }

    private void updatePredictionTarget(AimPrediction pred) {
        if (!targetHudOnAimValue.get()) {
            TargetManager.clear(this);
            return;
        }

        if (pred != null && pred.entity() instanceof LivingEntity living && living.isAlive() && !living.isRemoved()) {
            TargetManager.publish(this, living, TargetManager.Source.PREDICTION, 250);
            return;
        }

        TargetManager.clear(this);
    }

    private String formatTime(double seconds) {
        long tenths = Math.round(seconds * 10.0);
        if (seconds >= 0.0 && tenths < TIME_CACHE.length) {
            String cached = TIME_CACHE[(int) tenths];
            if (cached == null) {
                cached = FastFormat.oneDecimal(seconds).replace('.', ',') + " s";
                TIME_CACHE[(int) tenths] = cached;
            }
            return cached;
        }
        return FastFormat.oneDecimal(seconds).replace('.', ',') + " s";
    }

    private void renderGlowTrajectories(Renderer3D renderer, List<TrajectoryResult> results, int baseColor) {
        boolean walls = glowWallsValue.get();
        RenderPipeline pipeline = walls
                ? WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE
                : WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE_LIQUID_IGNORE;
        Renderer3D.DepthMode depthMode = walls ? Renderer3D.DepthMode.MAIN : Renderer3D.DepthMode.PRE_DEPTH;
        MeshBuilder mesh = renderer.batchTextured(pipeline, TextureStorage.BLOOM, depthMode);
        if (mesh == null) return;

        Quaternionf camRot = RenderState.cameraRotation;
        for (TrajectoryResult res : results) {
            List<Vec3> points = res.points();
            if (points.size() < 2) continue;

            int color = res.argb() != 0 ? res.argb() : baseColor;
            int totalSegments = points.size() - 1;

            for (int i = 1; i < points.size(); i++) {
                Vec3 from = points.get(i - 1);
                Vec3 to = points.get(i);

                for (int step = 0; step <= GLOW_SUBSTEPS; step++) {
                    float stepT = step / (float) GLOW_SUBSTEPS;
                    Vec3 pos = from.lerp(to, stepT);
                    float segmentProgress = ((i - 1) + stepT) / Math.max(1.0f, totalSegments);
                    float strength = 0.45f + 0.55f * Easing.OUT_CUBIC.applyClampedIeee(segmentProgress);
                    float sizeBoost = 0.92f + 0.25f * strength;

                    addBillboardQuad(
                            mesh,
                            pos.x, pos.y, pos.z,
                            GLOW_CORE_SIZE * sizeBoost,
                            camRot,
                            multiplyAlpha(color, GLOW_CORE_ALPHA * strength)
                    );
                    addBillboardQuad(
                            mesh,
                            pos.x, pos.y, pos.z,
                            GLOW_SOFT_SIZE * sizeBoost,
                            camRot,
                            multiplyAlpha(color, GLOW_SOFT_ALPHA * strength)
                    );
                }
            }
        }
    }

    private void renderLineTrajectories(Renderer3D renderer, List<TrajectoryResult> results, int baseColor) {
        boolean walls = glowWallsValue.get();
        RenderPipeline pipeline = walls
                ? WorldRenderPipelines.WORLD_COLORED_LINES_LIQUID_BLEND
                : WorldRenderPipelines.WORLD_COLORED_LINES_LIQUID_IGNORE;
        Renderer3D.DepthMode depthMode = walls ? Renderer3D.DepthMode.MAIN : Renderer3D.DepthMode.PRE_DEPTH;

        float prevWidth = RenderState.lineWidth;
        RenderState.lineWidth = TRAJECTORY_LINE_WIDTH;
        try {
            MeshBuilder mesh = renderer.batch(pipeline, depthMode);
            if (mesh == null) return;

            for (TrajectoryResult res : results) {
                List<Vec3> points = res.points();
                if (points.size() < 2) continue;

                int color = res.argb() != 0 ? res.argb() : baseColor;
                int totalSegments = points.size() - 1;
                for (int i = 1; i < points.size(); i++) {
                    Vec3 from = points.get(i - 1);
                    Vec3 to = points.get(i);

                    float startT = (i - 1) / (float) totalSegments;
                    float endT = i / (float) totalSegments;
                    float startAlpha = Mth.lerp(Easing.OUT_CUBIC.applyClampedIeee(startT), TRAJECTORY_LINE_ALPHA_START, TRAJECTORY_LINE_ALPHA_END);
                    float endAlpha = Mth.lerp(Easing.OUT_CUBIC.applyClampedIeee(endT), TRAJECTORY_LINE_ALPHA_START, TRAJECTORY_LINE_ALPHA_END);

                    addGradientLine(mesh, from, to, multiplyAlpha(color, startAlpha), multiplyAlpha(color, endAlpha));
                }
            }
        } finally {
            RenderState.lineWidth = prevWidth;
        }
    }

    private void renderImpactEffects(Renderer3D renderer, List<TrajectoryResult> results, int baseColor, float tickDelta) {
        boolean walls = glowWallsValue.get();
        RenderPipeline decalPipeline = walls
                ? WorldRenderPipelines.WORLD_DECAL_SDF
                : WorldRenderPipelines.WORLD_DECAL_SDF_DEPTH;
        Renderer3D.DepthMode decalDepthMode = walls ? Renderer3D.DepthMode.NONE : Renderer3D.DepthMode.PRE_DEPTH;
        float prevWidth = RenderState.lineWidth;
        RenderState.lineWidth = ENTITY_HIT_OUTLINE_WIDTH;
        try {
            MeshBuilder decalMesh = renderer.batch(decalPipeline, decalDepthMode);
            for (TrajectoryResult res : results) {
                Vec3 impact = res.impactPos();
                if (impact != null && decalMesh != null) {
                    int color = res.argb() != 0 ? res.argb() : baseColor;
                    float pulseTime = (mc.level.getGameTime() + tickDelta) * 0.085f;
                    float pulse = 0.85f + 0.15f * Easing.SMOOTHSTEP.applyClampedIeee((float) ((Math.sin(pulseTime) + 1.0) * 0.5));
                    Vec3 normal = res.impactNormal() != null ? res.impactNormal() : new Vec3(0.0, 1.0, 0.0);
                    addImpactDecal(decalMesh, impact, normal, impactDirection(res), IMPACT_DECAL_RADIUS * pulse, color);
                }

                if (res.hitEntity() != null && res.hitEntity().isAlive()) {
                    int color = res.argb() != 0 ? res.argb() : baseColor;
                    AABB box = res.hitEntity().getBoundingBox().inflate(IMPACT_BOX_EXPAND);
                    addFilledBox(renderer, box, withAlpha(color, ENTITY_HIT_FILL_ALPHA));
                    addOutlineBox(renderer, box, withAlpha(color, ENTITY_HIT_LINE_ALPHA));
                }
            }
        } finally {
            RenderState.lineWidth = prevWidth;
        }
    }

    private enum Kind {
        PEARL_ENTITY,
        ARROW,
        TRIDENT,
        FIREBALL,
        WIND_CHARGE,
        FIREWORK,
        SNOWBALL,
        EGG,
        POTION_SPLASH,
        POTION_LINGERING
    }

    private record AimPrediction(Entity entity, Vec3 hitPos, Vec3 anchorPos, Vec3 hitNormal, ItemStack displayStack,
                                 TrajectoryResult trajectory) {
        private AimPrediction(Entity entity, Vec3 hitPos, Vec3 anchorPos, Vec3 hitNormal, ItemStack displayStack,
                              TrajectoryResult trajectory) {
            this.entity = entity;
            this.hitPos = hitPos;
            this.anchorPos = anchorPos;
            this.hitNormal = hitNormal;
            this.displayStack = displayStack == null ? ItemStack.EMPTY : displayStack;
            this.trajectory = trajectory;
        }
    }

    private record TrajectoryResult(List<Vec3> points, double flightTicks, long impactTick, ItemStack iconStack,
                                    int argb, Kind kind, Vec3 impactPos, Vec3 impactNormal, Entity hitEntity,
                                    boolean hitBlock) {
        private TrajectoryResult(List<Vec3> points, double flightTicks, long impactTick, ItemStack iconStack,
                                 int argb, Kind kind, Vec3 impactPos, Vec3 impactNormal, Entity hitEntity, boolean hitBlock) {
            this.points = points;
            this.flightTicks = flightTicks;
            this.impactTick = impactTick;
            this.iconStack = iconStack == null ? ItemStack.EMPTY : iconStack;
            this.argb = argb;
            this.kind = kind;
            this.impactPos = impactPos;
            this.impactNormal = impactNormal;
            this.hitEntity = hitEntity;
            this.hitBlock = hitBlock;
        }
    }

    private record EntityCollision(Entity entity, Vec3 hitPos, Vec3 hitNormal) {
    }

    private record TimerPlate(float textX, float textY, String text,
                              float iconX, float iconY, float iconScale, ItemStack iconStack) {
        private TimerPlate(float textX, float textY, String text,
                           float iconX, float iconY, float iconScale, ItemStack iconStack) {
            this.textX = textX;
            this.textY = textY;
            this.text = text;
            this.iconX = iconX;
            this.iconY = iconY;
            this.iconScale = iconScale;
            this.iconStack = iconStack == null ? ItemStack.EMPTY : iconStack;
        }
    }
}

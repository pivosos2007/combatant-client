/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import combatant.client.config.values.*;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.features.relations.CategoryService;
import combatant.client.mixins.accessors.PersistentProjectileEntityAccessor;
import combatant.client.render.effects.particle.ParticleSimulationProfile;
import combatant.client.render.effects.shockwave.WorldGlassVapor;
import combatant.client.render.effects.trail.TrailRibbonCurve;
import combatant.client.render.effects.vapor.VaporMotion;
import combatant.client.render.effects.trail.EnergyTrail;
import combatant.client.render.effects.trail.ShardTrail;
import combatant.client.render.helpers.PlayerPoseCapture;
import combatant.client.features.module.modules.visuals.lootview.LootViewPipelines;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.depth.PreTranslucentDepth;
import combatant.client.render.engine.depth.SeeInvisiblesVisualDepth;
import combatant.client.render.engine.TextureStorage;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.render.engine.math.RenderMath;
import combatant.client.render.engine.pipeline.entity.RigRenderPipelines;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.engine.rig.core.RigDefinition;
import combatant.client.render.engine.rig.core.RigInstance;
import combatant.client.render.engine.rig.core.RigTransform;
import combatant.client.render.engine.rig.deform.RigDeformFlags;
import combatant.client.render.engine.rig.deform.RigRibbonDefinition;
import combatant.client.render.engine.rig.mesh.RigVertexEncoding;
import combatant.client.render.engine.rig.shader.RigBonesUniforms;
import combatant.client.render.engine.rig.shader.RigDeformUniforms;
import combatant.client.render.engine.rig.shader.RigRibbonUniforms;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.helpers.Particle3D;
import combatant.client.render.helpers.ParticleTextureMode;
import combatant.client.util.resources.asset.AssetLoad;
import java.awt.*;
import java.util.*;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

@ModuleInfo(id = "trails", displayName = "Trails", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC, description = "module.trails.description")
public class Trails extends Module implements WorldRenderContributions.Contributor, WorldRenderContributions.PlayerPoseDemand, WorldRenderContributions.PostEffects {
    private static final BooleanGroupValue.Member OPTION_WALK = BooleanGroupValue.Member.of("walk", true);
    private static final BooleanGroupValue.Member OPTION_JUMP = BooleanGroupValue.Member.of("jump", true);
    private static final BooleanGroupValue.Member OPTION_PROJECTILE = BooleanGroupValue.Member.of("projectile", true);
    private static final BooleanGroupValue.Member OPTION_SELF = BooleanGroupValue.Member.of("self", true);
    private static final BooleanGroupValue.Member OPTION_OTHERS = BooleanGroupValue.Member.of("others", true);
    private static final BooleanGroupValue.Member OPTION_FRIENDS = BooleanGroupValue.Member.of("friends", true);
    private static final BooleanGroupValue.Member OPTION_ENEMIES = BooleanGroupValue.Member.of("enemies", true);
    private static final BooleanGroupValue.Member OPTION_NEUTRAL = BooleanGroupValue.Member.of("neutral", true);
    private static final BooleanGroupValue.Member OPTION_STAFF = BooleanGroupValue.Member.of("staff", true);
    private static final BooleanGroupValue.Member SETTING_ONLY_SELF = BooleanGroupValue.Member.of("only_self", false);
    private static final BooleanGroupValue.Member SETTING_HIDE_FIRST_PERSON = BooleanGroupValue.Member.of("hide_first_person", true);
    private static final String SETTING_DEPTH_TEST = "depth_test";
    private static final String SETTING_TRAIL_MODE = "trail_mode";
    private static final String SETTING_LIFE_TIME_TICKS = "life_time_ticks";
    private static final String SETTING_SCALE = "scale";
    private static final String SETTING_TRAIL_DOWN = "trail_down";
    private static final String SETTING_TRAIL_HEIGHT = "trail_height";
    private static final String SETTING_FX_SPEED = "fx_speed";
    private static final String SETTING_COLOR = "color";
    private static final String SETTING_COLOR_MODE = "color_mode";
    private static final String SETTING_COLOR_SPEED = "color_speed";
    private static final String SETTING_COLOR_PHASE = "color_phase";
    private static final String SETTING_COLOR_LENGTH_SPREAD = "color_length_spread";
    private static final String SETTING_COLOR_AGE_SPREAD = "color_age_spread";
    private static final String SETTING_COLOR_2 = "color2";
    private static final String SETTING_PARTICLES_ENABLED = "particles_enabled";
    private static final String SETTING_PARTICLES_HIDE_FIRST_PERSON = "particles_hide_first_person";
    private static final String SETTING_PARTICLE_TRIGGERS = "particle_triggers";
    private static final String SETTING_PARTICLE_TEXTURE = "particle_texture";
    private static final String SETTING_PARTICLE_RANDOM_COLOR = "particle_random_color";
    private static final String SETTING_PARTICLE_SIZE = "particle_size";
    private static final String SETTING_PARTICLE_LIFE = "particle_life_ms";
    private static final String SETTING_PARTICLE_WALK_COUNT = "particle_walk_count";
    private static final String SETTING_PARTICLE_JUMP_COUNT = "particle_jump_count";
    private static final String SETTING_PARTICLE_PROJECTILE_COUNT = "particle_projectile_count";

    private static final ParticleSimulationProfile PARTICLE_SIMULATION =
            ParticleSimulationProfile.dragGravity(0.96f, 0.96f, 0.01f);
    private static final int PARTICLE_MAX = 600;
    private static final int PROJECTILE_SCAN_RADIUS = 48;
    private static final int PROJECTILE_MAX_SPAWN = 140;

    private static final float HISTORY_MIN_SPACING = 0.045f;
    private static final float HISTORY_RESAMPLE_SPACING = 0.13f;
    private static final float HISTORY_TELEPORT_DISTANCE = 3.25f;
    private static final int HISTORY_MAX_POINTS = 224;
    private static final float SPEED_RESPONSE = 0.34f;
    private static final int RIBBON_DEFORM_ID = 0;
    private static final int RIBBON_SAMPLES = 16;
    private static final int RIBBON_LONGITUDINAL_STEPS_MAX = 52;
    private static final int FIREFLY_MAX_STAMPS = 96;
    private static final float FIREFLY_MIN_SPACING = 0.12f;
    private static final int RIBBON_META = RigVertexEncoding.packDeformMeta(RIBBON_DEFORM_ID, RigDeformFlags.RIBBON);
    private static final Vector3f BILLBOARD_RIGHT = new Vector3f();
    private static final Vector3f BILLBOARD_UP = new Vector3f();
    private static final RigDefinition TRAIL_RIG_DEFINITION = buildTrailRigDefinition();

    private final Minecraft mc = Minecraft.getInstance();
    private final Random random = new Random();
    private final RigInstance trailRig = createTrailRig();

    @SettingId("visibility") private final BooleanGroupValue visibility = new BooleanGroupValue("visibility", List.of(SETTING_ONLY_SELF, SETTING_HIDE_FIRST_PERSON))
            .legacyKey(SETTING_ONLY_SELF, "trailsOnlySelf")
            .legacyKey(SETTING_HIDE_FIRST_PERSON, "trailsHideFirstPerson");
    @SettingId(SETTING_DEPTH_TEST) private final BooleanValue depthTest = new BooleanValue("trailsDepthTest", true);
    @SettingId("glow_sprites") private final BooleanValue glowSprites = new BooleanValue("trailsGlowSprites", true);
    @SettingId(SETTING_TRAIL_MODE) private final ModeValue trailMode =
            new ModeValue("trailsTrailMode", "Tail", "Tail", "Trail", "Energy", "Shards");
    @SettingId(SETTING_COLOR) private final RGBAColorValue colorValue = new RGBAColorValue("trailsColor", "#8800FF00");
    @SettingId(SETTING_COLOR_MODE) private final ModeValue colorMode =
            new ModeValue("trailsColorMode", "Static", "Static", "Rainbow", "LightRainbow", "Sky", "Fade", "DoubleColor", "Analogous", "Theme");
    @SettingId(SETTING_COLOR_2) private final RGBAColorValue colorValue2 =
            new RGBAColorValue("trailsColor2", "#FF55FFFF").visibleWhen(this::usesSecondaryColor);
    @SettingId(SETTING_COLOR_SPEED) private final NumberValue<Integer> colorSpeed =
            new NumberValue<Integer>("trailsColorSpeed", 18, 2, 54);
    @SettingId(SETTING_LIFE_TIME_TICKS) private final NumberValue<Integer> lifeTimeTicks =
            new NumberValue<Integer>("trailsLifeTimeTicks", 10, 1, 40);
    @SettingId(SETTING_SCALE) private final NumberValue<Float> trailScale =
            new NumberValue<Float>("trailsScale", 0.95f, 0.25f, 2.4f).visibleWhen(() -> isTailMode() || isEnergyMode());
    @SettingId(SETTING_TRAIL_DOWN) private final NumberValue<Float> trailDown =
            new NumberValue<Float>("trailsTrailDown", 0.5f, 0.0f, 2.0f).visibleWhen(this::isTrailMode);
    @SettingId(SETTING_TRAIL_HEIGHT) private final NumberValue<Float> trailHeight =
            new NumberValue<Float>("trailsTrailHeight", 1.45f, 0.2f, 3.2f).visibleWhen(this::isTrailMode);
    @SettingId(SETTING_FX_SPEED) private final NumberValue<Float> fxSpeed =
            new NumberValue<Float>("trailsFxSpeed", 1.0f, 0.2f, 3.0f);

    @SettingId("energy_shrink") private final NumberValue<Float> energyShrink =
            new NumberValue<Float>("trailsEnergyShrink", 0.35f, 0f, 1f).visibleWhen(this::isEnergyMode);
    @SettingId("energy_spread") private final NumberValue<Float> energySpread =
            new NumberValue<Float>("trailsEnergySpread", 1f, 0.9375f, 1.875f).visibleWhen(this::isEnergyMode);
    @SettingId("energy_rise") private final NumberValue<Float> energyRise =
            new NumberValue<Float>("trailsEnergyRise", -0.03125f, -0.75f, 0.75f).visibleWhen(this::isEnergyMode);
    @SettingId("energy_glow") private final BooleanValue energyGlow =
            new BooleanValue("trailsEnergyGlow", true).visibleWhen(this::isEnergyMode);

    @SettingId("shard_spawn") private final ModeValue shardSpawn = new ModeValue("trailsShardSpawn", "Shards", "Shards", "Lines", "Both").visibleWhen(this::isShardMode);
    @SettingId("shard_length") private final NumberValue<Float> shardLength = new NumberValue<Float>("trailsShardLength", 3f, 0f, 8f).visibleWhen(this::isShardMode);
    @SettingId("shard_density") private final NumberValue<Integer> shardDensity = new NumberValue<Integer>("trailsShardDensity", 6, 1, 10).visibleWhen(this::isShardMode);
    @SettingId("shard_opacity") private final NumberValue<Float> shardOpacity = new NumberValue<Float>("trailsShardOpacity", 0.7f, 0.1f, 1f).visibleWhen(this::isShardMode);
    @SettingId("shard_tint") private final NumberValue<Integer> shardTint = new NumberValue<Integer>("trailsShardTint", 100, 0, 100).visibleWhen(this::isShardMode);
    @SettingId("shard_distortion") private final NumberValue<Float> shardDistortion = new NumberValue<Float>("trailsShardDistortion", 1f, 0f, 3f).visibleWhen(this::isShardMode);
    @SettingId("shard_reflection") private final NumberValue<Float> shardReflection = new NumberValue<Float>("trailsShardReflection", 0.4f, 0f, 1f).visibleWhen(this::isShardMode);
    @SettingId("shard_sparks") private final BooleanValue shardSparks = new BooleanValue("trailsShardSparks", true).visibleWhen(() -> isShardMode() && !"Lines".equals(shardSpawn.get()));

    @SettingId(SETTING_COLOR_PHASE) private final NumberValue<Integer> colorPhase =
            new NumberValue<Integer>("trailsColorPhase", 0, 0, 360);
    @SettingId(SETTING_COLOR_LENGTH_SPREAD) private final NumberValue<Integer> colorLengthSpread =
            new NumberValue<Integer>("trailsColorLengthSpread", 180, -720, 720);
    @SettingId(SETTING_COLOR_AGE_SPREAD) private final NumberValue<Integer> colorAgeSpread =
            new NumberValue<Integer>("trailsColorAgeSpread", 90, -720, 720);

    @SettingId(SETTING_PARTICLES_ENABLED) private final BooleanValue particlesEnabled =
            new BooleanValue("trailsParticlesEnabled", false);
    @SettingId(SETTING_PARTICLES_HIDE_FIRST_PERSON) private final BooleanValue particlesHideFirstPerson =
            new BooleanValue("trailsParticlesHideFirstPerson", false).visibleWhen(particlesEnabled::get);
    @SettingId(SETTING_PARTICLE_TRIGGERS) private final BooleanGroupValue particleTriggers = new BooleanGroupValue("trailsParticleTriggers", List.of(OPTION_WALK, OPTION_JUMP, OPTION_PROJECTILE)).visibleWhen(particlesEnabled::get);
    @SettingId(SETTING_PARTICLE_WALK_COUNT) private final NumberValue<Integer> particleWalkCount =
            new NumberValue<Integer>("trailsParticleWalkCount", 3, 1, 8).visibleWhen(() -> particlesEnabled.get() && particleTriggers.get(OPTION_WALK));
    @SettingId(SETTING_PARTICLE_JUMP_COUNT) private final NumberValue<Integer> particleJumpCount =
            new NumberValue<Integer>("trailsParticleJumpCount", 12, 1, 30).visibleWhen(() -> particlesEnabled.get() && particleTriggers.get(OPTION_JUMP));
    @SettingId(SETTING_PARTICLE_PROJECTILE_COUNT) private final NumberValue<Integer> particleProjectileCount =
            new NumberValue<Integer>("trailsParticleProjectileCount", 3, 1, 10).visibleWhen(() -> particlesEnabled.get() && particleTriggers.get(OPTION_PROJECTILE));
    @SettingId(SETTING_PARTICLE_TEXTURE) private final EnumValue<ParticleTextureMode> particleTexture =
            new EnumValue<>("trailsParticleTexture", ParticleTextureMode.BLOOM, ParticleTextureMode.values()).visibleWhen(particlesEnabled::get);
    @SettingId(SETTING_PARTICLE_RANDOM_COLOR) private final BooleanValue particleRandomColor =
            new BooleanValue("trailsParticleRandomColor", false).visibleWhen(particlesEnabled::get);
    @SettingId(SETTING_PARTICLE_SIZE) private final NumberValue<Float> particleSize =
            new NumberValue<Float>("trailsParticleSize", 0.12f, 0.04f, 0.4f).visibleWhen(particlesEnabled::get);
    @SettingId(SETTING_PARTICLE_LIFE) private final NumberValue<Integer> particleLifeMs =
            new NumberValue<Integer>("trailsParticleLifeMs", 1600, 200, 5000).visibleWhen(particlesEnabled::get);

    /* -----------------------------
     * GLASS VAPOR DROPLETS
     * ----------------------------- */
    @SettingId("vapor_enabled") private final BooleanValue vaporEnabled = new BooleanValue("trailsVaporEnabled", false);
    @SettingId("vapor_targets") private final BooleanGroupValue vaporTargets = new BooleanGroupValue("trailsVaporTargets", List.of(OPTION_SELF, OPTION_OTHERS)).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_relations") private final BooleanGroupValue vaporRelations = new BooleanGroupValue("trailsVaporRelations", List.of(OPTION_FRIENDS, OPTION_ENEMIES,
                    OPTION_NEUTRAL, OPTION_STAFF)).visibleWhen(() -> vaporEnabled.get() && vaporTargets.get(OPTION_OTHERS));
    @SettingId("vapor_hide_first_person") private final BooleanValue vaporHideFirstPerson = new BooleanValue("trailsVaporHideFirstPerson", false).visibleWhen(() -> vaporEnabled.get() && vaporTargets.get(OPTION_SELF));
    @SettingId("vapor_distance") private final NumberValue<Integer> vaporDistance =
            new NumberValue<Integer>("trailsVaporDistance", 48, 8, 96).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_players") private final NumberValue<Integer> vaporPlayers =
            new NumberValue<Integer>("trailsVaporPlayers", 8, 1, 8).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_budget") private final NumberValue<Integer> vaporBudget =
            new NumberValue<Integer>("trailsVaporBudget", 128, 16, WorldGlassVapor.MAX_DROPS).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_density") private final NumberValue<Integer> vaporDensity =
            new NumberValue<Integer>("trailsVaporDensity", 5, 1, 12).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_spawn_rate") private final NumberValue<Integer> vaporSpawnRate =
            new NumberValue<Integer>("trailsVaporSpawnRate", 14, 4, 30).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_size") private final NumberValue<Float> vaporSize =
            new NumberValue<Float>("trailsVaporSize", 0.30f, 0.15f, 0.55f).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_rise_height") private final NumberValue<Float> vaporHeight =
            new NumberValue<Float>("trailsVaporHeight", 1.6f, 0.6f, 3.0f).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_lifetime") private final NumberValue<Integer> vaporLifetime =
            new NumberValue<Integer>("trailsVaporLifetime", 1600, 900, 3000).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_drift") private final NumberValue<Float> vaporDrift =
            new NumberValue<Float>("trailsVaporDrift", 1.0f, 0.0f, 2.0f).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_depth_test") private final BooleanValue vaporDepthTest =
            new BooleanValue("trailsVaporDepthTest", true).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_distortion") private final NumberValue<Float> vaporDistortion =
            new NumberValue<Float>("trailsVaporDistortion", 1.0f, 0.0f, 3.0f).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_ripple") private final NumberValue<Float> vaporRipple =
            new NumberValue<Float>("trailsVaporRipple", 1.0f, 0.0f, 3.0f).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_rim") private final NumberValue<Float> vaporRim =
            new NumberValue<Float>("trailsVaporRim", 0.7f, 0.0f, 1.5f).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_chroma") private final NumberValue<Float> vaporChroma =
            new NumberValue<Float>("trailsVaporChroma", 0.35f, 0.0f, 1.0f).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_reflection") private final NumberValue<Float> vaporReflection =
            new NumberValue<Float>("trailsVaporReflection", 0.0f, 0.0f, 1.0f).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_opacity") private final NumberValue<Integer> vaporOpacity =
            new NumberValue<Integer>("trailsVaporOpacity", 100, 0, 100).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_tint") private final NumberValue<Integer> vaporTint =
            new NumberValue<Integer>("trailsVaporTint", 45, 0, 100).visibleWhen(vaporEnabled::get);
    @SettingId("vapor_color_mode") private final ModeValue vaporColorMode = new ModeValue("trailsVaporColorMode", "Theme", "Theme", "Static", "Rainbow", "LightRainbow", "Sky", "Fade", "DoubleColor", "Analogous", "Relations").visibleWhen(vaporEnabled::get);
    @SettingId("vapor_color") private final RGBAColorValue vaporPrimary = new RGBAColorValue("trailsVaporColor", "#FFFFFFFF").visibleWhen(() -> vaporEnabled.get() && !"Relations".equals(vaporColorMode.get()) && !"Theme".equals(vaporColorMode.get()));
    @SettingId("vapor_color_2") private final RGBAColorValue vaporSecondary = new RGBAColorValue("trailsVaporColor2", "#FFFFFFFF").visibleWhen(() -> vaporEnabled.get() && AnimatedRenderColors.usesSecondary(vaporAnimatedMode()));
    @SettingId("vapor_color_speed") private final NumberValue<Integer> vaporColorSpeed = new NumberValue<Integer>("trailsVaporColorSpeed", 18, 2, 54).visibleWhen(() -> vaporEnabled.get() && AnimatedRenderColors.animated(vaporAnimatedMode()) && !"Relations".equals(vaporColorMode.get()));
    @SettingId("vapor_color_phase") private final NumberValue<Integer> vaporColorPhase = new NumberValue<Integer>("trailsVaporColorPhase", 0, 0, 360).visibleWhen(() -> vaporEnabled.get() && AnimatedRenderColors.animated(vaporAnimatedMode()) && !"Relations".equals(vaporColorMode.get()));

    private static final int ENERGY_MAX_PLAYERS = 8;
    private static final int ENERGY_VERTEX_BUDGET = 250_000;
    private static final double ENERGY_RANGE_SQ = 64.0 * 64.0;
    private final Map<UUID, EnergyTrail> energyTrails = new HashMap<>();
    private final List<Player> energyPlayers = new ArrayList<>();
    private boolean energyModeActive;
    private long energyCaptureEpoch;
    private ClientLevel trailWorld;
    private final Map<UUID, ShardTrail> shardTrails = new HashMap<>();
    private final List<Player> shardPlayers = new ArrayList<>();

    private final SplittableRandom vaporRandom = new SplittableRandom();
    private final Map<UUID, VaporTrack> vaporTracks = new HashMap<>();
    private final List<Player> vaporSelected = new ArrayList<>();
    private final List<VaporDrop> vaporDrops = new ArrayList<>();
    private final List<WorldGlassVapor.Blob> vaporVisible = new ArrayList<>();
    private ClientLevel vaporLevel;
    private int vaporSequence;

    private final Map<UUID, Boolean> groundState = new HashMap<>();
    private final Map<UUID, TrailHistory> histories = new HashMap<>();
    private final Set<UUID> activePlayers = new HashSet<>();
    private final ArrayList<Vec3> pathScratch = new ArrayList<>();
    private final ArrayList<Vector3f> curvePointBuffer = new ArrayList<>();
    private final ArrayList<Vector3f> curvePointPool = new ArrayList<>();
    private final Vector3f sampledScratch = new Vector3f();
    private final List<Particle3D> extraParticles = new ArrayList<>();
    private final List<Particle3D>[] particleBuckets = createBuckets();

    private static RigDefinition buildTrailRigDefinition() {
        RigDefinition.Builder builder = RigDefinition.builder();
        builder.bone("root", -1, RigTransform.identity());
        return builder.build();
    }

    private static RigInstance createTrailRig() {
        RigInstance instance = new RigInstance(TRAIL_RIG_DEFINITION);
        instance.ribbon().define(new RigRibbonDefinition(
                RIBBON_DEFORM_ID,
                RIBBON_SAMPLES,
                new Vector3f(1.0f, 0.0f, 0.0f),
                new Vector3f(0.0f, 1.0f, 0.0f),
                new Vector3f(0.0f, 0.0f, 1.0f)
        ));
        return instance;
    }

    @SuppressWarnings("unchecked")
    private static List<Particle3D>[] createBuckets() {
        List<Particle3D>[] buckets = new List[TextureStorage.RANDOM_PARTICLES.length];
        for (int i = 0; i < buckets.length; i++) buckets[i] = new ArrayList<>();
        return buckets;
    }

    private static void clearBuckets(List<Particle3D>[] buckets) {
        for (List<Particle3D> bucket : buckets) bucket.clear();
    }

    private static void addBillboardQuad(MeshBuilder mesh, double cx, double cy, double cz,
                                         Vector3f right, Vector3f up, int argb) {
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
        int i1 = mesh.vec3(p1x, p1y, p1z).vec2(0, 1).colorArgb(argb).next();
        int i2 = mesh.vec3(p2x, p2y, p2z).vec2(1, 1).colorArgb(argb).next();
        int i3 = mesh.vec3(p3x, p3y, p3z).vec2(1, 0).colorArgb(argb).next();
        int i4 = mesh.vec3(p4x, p4y, p4z).vec2(0, 0).colorArgb(argb).next();
        mesh.quad(i1, i2, i3, i4);
    }

    private static void addBillboardQuad(MeshBuilder mesh, double cx, double cy, double cz,
                                         float size, Quaternionf camRot, int argb) {
        Vector3f right = BILLBOARD_RIGHT.set(1.0f, 0.0f, 0.0f).rotate(camRot).mul(size);
        Vector3f up = BILLBOARD_UP.set(0.0f, 1.0f, 0.0f).rotate(camRot).mul(size);
        addBillboardQuad(mesh, cx, cy, cz, right, up, argb);
    }

    private static int withAlpha(int argb, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        syncTrailWorld();
        syncEnergyMode();
        tickVapor();
        if (!isShardMode()) clearShards();
        if (mc.level == null || mc.player == null) return;

        int colorIndex = mc.player.tickCount % 360;
        boolean particlesOn = particlesEnabled.get();
        boolean triggerWalk = particlesOn && particleTriggers.get(OPTION_WALK);
        boolean triggerJump = particlesOn && particleTriggers.get(OPTION_JUMP);
        boolean triggerProjectile = particlesOn && particleTriggers.get(OPTION_PROJECTILE);

        if (!extraParticles.isEmpty()) extraParticles.removeIf(Particle3D::update);
        Set<UUID> active = activePlayers;
        active.clear();

        for (Player player : mc.level.players()) {
            if (visibility.get(SETTING_ONLY_SELF) && player != mc.player) continue;
            UUID id = player.getUUID();
            active.add(id);

            TrailHistory history = histories.computeIfAbsent(id, ignored -> new TrailHistory());
            boolean moved = captureHistory(history, player.position(), player.tickCount, getColorArgb(colorIndex));

            boolean skipParticlesFirstPerson = particlesHideFirstPerson.get()
                    && player == mc.player
                    && mc.options.getCameraType().isFirstPerson();
            if (particlesOn && !skipParticlesFirstPerson) {
                if (triggerWalk && moved) spawnWalkParticles(player, colorIndex);

                boolean prevGround = groundState.getOrDefault(id, player.onGround());
                boolean nowGround = player.onGround();
                if (triggerJump && prevGround && !nowGround) spawnJumpParticles(player, colorIndex);
                groundState.put(id, nowGround);
            }
        }

        if (particlesOn && triggerProjectile) spawnProjectileParticles(colorIndex);
        groundState.keySet().removeIf(id -> !active.contains(id));
        histories.keySet().removeIf(id -> !active.contains(id));
    }

    private boolean captureHistory(TrailHistory history, Vec3 current, int tick, int color) {
        history.currentTick = tick;
        if (history.lastTickPosition == null) {
            history.lastTickPosition = current;
            history.samples.add(new TrailSample(current, color, tick, 0.0f));
            return false;
        }

        Vec3 previous = history.lastTickPosition;
        double distance = previous.distanceTo(current);
        if (distance > HISTORY_TELEPORT_DISTANCE) {
            history.reset(current, tick, color);
            return false;
        }

        double horizontalDistance = horizontalDistanceBetween(previous, current);
        float speed = (float) horizontalDistance;
        history.horizontalSpeed = speed;
        history.smoothedSpeed += (speed - history.smoothedSpeed) * SPEED_RESPONSE;

        boolean moved = horizontalDistance >= HISTORY_MIN_SPACING;
        if (moved) {
            appendHistorySample(history, current, color, tick, speed);
            history.lastMovedTick = tick;
        }
        history.lastTickPosition = current;
        float retention = lifeTimeTicks.get() + 1.25f;
        history.samples.removeIf(sample -> tick - sample.bornTime() > retention);
        return moved;
    }

    private void appendHistorySample(TrailHistory history, Vec3 sample, int color, int tick, float speed) {
        if (history.samples.isEmpty()) {
            history.samples.add(new TrailSample(sample, color, tick, speed));
            return;
        }

        Vec3 last = history.samples.get(history.samples.size() - 1).position();
        double distance = horizontalDistanceBetween(last, sample);
        if (distance < HISTORY_MIN_SPACING) return;

        int steps = Math.max(1, Math.min(16, (int) Math.ceil(distance / HISTORY_RESAMPLE_SPACING)));
        float startTime = tick - 1.0f;
        float endTime = tick;
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            float bornTime = Mth.lerp((float) t, startTime, endTime);
            history.samples.add(new TrailSample(last.lerp(sample, t), color, bornTime, speed));
        }
        while (history.samples.size() > HISTORY_MAX_POINTS) history.samples.remove(0);
    }

    @Override
    public void onEnable() {
        syncTrailWorld();
        syncEnergyMode();
        resetVapor();
        vaporLevel = mc.level;
    }

    @Override
    public void onDisable() {
        clearTrailState();
        trailWorld = null;
        resetVapor();
        vaporLevel = null;
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        clearTrailState();
        trailWorld = null;
        resetVapor();
        vaporLevel = null;
    }

    @AssetLoad
    public static void onResourceReload() {
        Trails module = Modules.get(Trails.class);
        if (module != null) {
            module.clearEnergy();
            module.clearShards();
        }
    }

    private void clearTrailState() {
        energyModeActive = false;
        histories.clear();
        extraParticles.clear();
        groundState.clear();
        clearEnergy();
        clearShards();
    }

    private void clearShards() {
        shardTrails.clear();
        shardPlayers.clear();
    }

    private void clearEnergy() {
        energyTrails.clear();
        energyPlayers.clear();
        energyCaptureEpoch = System.nanoTime();
    }

    private static void retainRenderedPlayers(Set<UUID> trails, List<Player> visible) {
        if (trails.isEmpty()) return;
        trails.removeIf(id -> {
            for (Player player : visible) {
                if (player.getUUID().equals(id)) return false;
            }
            return true;
        });
    }

    private void syncTrailWorld() {
        if (trailWorld != mc.level) {
            clearTrailState();
            trailWorld = mc.level;
        }
    }

    private void syncEnergyMode() {
        boolean required = isEnergyMode() && mc.level != null && mc.player != null;
        if (required == energyModeActive) return;
        clearEnergy();
        energyModeActive = required;
    }

    private void resetVapor() {
        vaporTracks.clear();
        vaporSelected.clear();
        vaporDrops.clear();
        vaporVisible.clear();
        vaporSequence = 0;
        WorldGlassVapor.clear();
    }

    private boolean syncVaporLevel() {
        if (vaporLevel != mc.level) {
            resetVapor();
            vaporLevel = mc.level;
        }
        return vaporLevel != null && mc.player != null;
    }

    private boolean vaporAllows(Player player) {
        if (player == mc.player) return vaporTargets.get(OPTION_SELF);
        if (!vaporTargets.get(OPTION_OTHERS)) return false;
        return switch (CategoryService.get(player)) {
            case FRIEND, BEDWARS_SELF -> vaporRelations.get(OPTION_FRIENDS);
            case ENEMY, BEDWARS_ENEMY -> vaporRelations.get(OPTION_ENEMIES);
            case STAFF -> vaporRelations.get(OPTION_STAFF);
            case DEFAULT -> vaporRelations.get(OPTION_NEUTRAL);
        };
    }

    private void tickVapor() {
        if (!vaporEnabled.get() || !syncVaporLevel()) return;
        double now = vaporNow();
        vaporDrops.removeIf(d -> now >= d.start() + d.burst() + d.rise());
        vaporSelected.clear();
        double rangeSq = (double) vaporDistance.get() * vaporDistance.get();
        Vec3 origin = mc.player.position();
        for (Player player : vaporLevel.players()) {
            if (player.isAlive() && vaporAllows(player) && player.position().distanceToSqr(origin) <= rangeSq) {
                vaporSelected.add(player);
            }
        }
        vaporSelected.sort(Comparator.comparingDouble(player -> player.position().distanceToSqr(origin)));
        if (vaporSelected.size() > vaporPlayers.get()) {
            vaporSelected.subList(vaporPlayers.get(), vaporSelected.size()).clear();
        }
        vaporTracks.values().forEach(track -> track.active = false);
        for (Player player : vaporSelected) {
            VaporTrack track = vaporTracks.computeIfAbsent(player.getUUID(), id -> new VaporTrack());
            track.active = true;
            track.player = player;
            Vec3 position = player.position();
            boolean grounded = player.onGround();
            if (!vaporFinite(position) || track.last == null || !track.grounded || !grounded || now - track.time > 250
                    || position.distanceToSqr(track.last) > 16) {
                track.emitter.reset();
            } else {
                Vec3 from = track.last;
                double dx = position.x - from.x, dz = position.z - from.z;
                double length = Math.hypot(dx, dz);
                track.emitter.advance(length, track.time, now, 1.5 / vaporDensity.get(), 1000.0 / vaporSpawnRate.get(),
                        (fraction, time) -> spawnVapor(player.getUUID(), from.lerp(position, fraction), time));
            }
            track.last = vaporFinite(position) ? position : null;
            track.time = now;
            track.grounded = grounded;
        }
        vaporTracks.values().removeIf(track -> !track.active);
        vaporDrops.removeIf(d -> !vaporTracks.containsKey(d.owner()));
        while (vaporDrops.size() > vaporBudget.get()) vaporDrops.removeFirst();
    }

    private void spawnVapor(UUID owner, Vec3 position, double time) {
        int count = 0;
        int oldest = -1;
        for (int i = 0; i < vaporDrops.size(); i++) {
            if (vaporDrops.get(i).owner().equals(owner)) {
                if (oldest < 0) oldest = i;
                count++;
            }
        }
        if (count >= 48) vaporDrops.remove(oldest);
        while (vaporDrops.size() >= vaporBudget.get()) vaporDrops.removeFirst();
        Vec3 center = position.add((vaporRandom.nextDouble() - 0.5) * 0.9, 0.02,
                (vaporRandom.nextDouble() - 0.5) * 0.9);
        vaporDrops.add(new VaporDrop(owner, center, time + 40 + vaporRandom.nextDouble() * 160,
                320 * vaporVariation(0.8f, 0.4f), vaporLifetime.get() * vaporVariation(0.85f, 0.30f),
                vaporSize.get() * vaporVariation(0.75f, 0.5f), vaporVariation(0.85f, 0.35f),
                vaporVariation(0.10f, 0.12f), vaporVariation(1.6f, 1.8f),
                (float) (vaporRandom.nextDouble() * Math.PI * 2), vaporSequence++ % 12 * 30));
    }

    @Override
    public void prepareWorldEffects(float tickDelta) {
        if (!isEnabled() || !vaporEnabled.get() || !syncVaporLevel() || vaporDrops.isEmpty()
                || RenderState.cameraPos == null || vaporOpacity.get() == 0) return;
        double now = vaporNow();
        vaporVisible.clear();
        float range = vaporDistance.get();
        for (int i = vaporDrops.size() - 1; i >= 0 && vaporVisible.size() < vaporBudget.get(); i--) {
            VaporDrop d = vaporDrops.get(i);
            VaporTrack track = vaporTracks.get(d.owner());
            if (track == null || !vaporAllows(track.player) || (track.player == mc.player && vaporHideFirstPerson.get()
                    && mc.options.getCameraType().isFirstPerson())) continue;
            double distSq = d.center().distanceToSqr(RenderState.cameraPos);
            if (distSq > range * range) continue;
            float age = (float) (now - d.start());
            VaporMotion.Shape shape = VaporMotion.shape(age, d.burst(), d.rise(), d.radius(),
                    vaporHeight.get() * d.riseMultiplier());
            if (shape.envelope() <= 0.01f || shape.horizontal() <= 0.01f) continue;
            float swing = d.wobble() * shape.drift() * vaporDrift.get();
            double phase = age * 0.001 * d.frequency() + d.phase();
            Vec3 center = d.center().add(Math.sin(phase) * swing, shape.lift(),
                    Math.cos(phase * 0.83 + d.phase()) * swing);
            float fade = 1 - VaporMotion.smooth(((float) Math.sqrt(distSq) / range - 0.8f) / 0.2f);
            int argb = "Relations".equals(vaporColorMode.get()) ? CategoryService.getColor(track.player)
                    : AnimatedRenderColors.resolve(vaporAnimatedMode(), vaporColorSpeed.get(),
                    vaporColorPhase.get() + d.colorIndex(), vaporPrimary.getArgb(), vaporSecondary.getArgb(), true);
            vaporVisible.add(new WorldGlassVapor.Blob(center, shape.horizontal() * 1.85f, shape.vertical() * 1.85f,
                    shape.envelope() * fade, argb, d.phase()));
        }
        WorldGlassVapor.submit(vaporVisible, new WorldGlassVapor.Material(vaporDepthTest.get(), vaporDistortion.get(),
                vaporRipple.get(), vaporRim.get(), vaporChroma.get(), vaporReflection.get(),
                vaporOpacity.get() / 100.0f, vaporTint.get() / 100.0f));
    }

    private AnimatedRenderColors.Mode vaporAnimatedMode() {
        return switch (vaporColorMode.get()) {
            case "Theme" -> AnimatedRenderColors.Mode.THEME;
            case "Rainbow" -> AnimatedRenderColors.Mode.RAINBOW;
            case "LightRainbow" -> AnimatedRenderColors.Mode.LIGHT_RAINBOW;
            case "Sky" -> AnimatedRenderColors.Mode.SKY;
            case "Fade" -> AnimatedRenderColors.Mode.FADE;
            case "DoubleColor" -> AnimatedRenderColors.Mode.DOUBLE_COLOR;
            case "Analogous" -> AnimatedRenderColors.Mode.ANALOGOUS;
            default -> AnimatedRenderColors.Mode.STATIC;
        };
    }

    private float vaporVariation(float base, float span) {
        return base + (float) vaporRandom.nextDouble() * span;
    }

    private static double vaporNow() {
        return System.nanoTime() * 1e-6;
    }

    private static boolean vaporFinite(Vec3 pos) {
        return Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z);
    }

    private static final class VaporTrack {
        private final VaporMotion.Emitter emitter = new VaporMotion.Emitter();
        private Player player;
        private Vec3 last;
        private double time;
        private boolean active, grounded;
    }

    private record VaporDrop(UUID owner, Vec3 center, double start, float burst, float rise, float radius,
                             float riseMultiplier, float wobble, float frequency, float phase, int colorIndex) {}

    @Override
    public boolean requiresPlayerPose() {
        return isEnergyMode() && mc.player != null;
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        syncTrailWorld();
        syncEnergyMode();
        if (!isShardMode()) clearShards();
        if (mc.level == null || mc.player == null) return;

        if (particlesEnabled.get() && !extraParticles.isEmpty()) renderExtraParticles(renderer, tickDelta);

        boolean useDepth = depthTest.get();
        if (isShardMode()) {
            renderShards(renderer, depthRenderer, tickDelta, useDepth);
            return;
        }
        if (isEnergyMode()) {
            renderEnergy(renderer, depthRenderer, tickDelta, useDepth);
            return;
        }
        if (isTailMode()) {
            renderClassicFireflyTail(renderer, tickDelta, useDepth);
            return;
        }

        RenderPipeline pipeline = useDepth
                ? RigRenderPipelines.RIG_TRAIL_CLASSIC_DEPTH
                : RigRenderPipelines.RIG_TRAIL_CLASSIC;
        Renderer3D.DepthMode depthMode = classicDepthMode(useDepth);
        int phaseBase = currentColorPhase(tickDelta);
        float time = (mc.player.tickCount - 1 + tickDelta) * 0.05f * fxSpeed.get();

        for (Player player : mc.level.players()) {
            if (!shouldRenderPlayer(player)) continue;
            TrailHistory history = histories.get(player.getUUID());
            if (history == null) continue;
            List<Vec3> path = buildWorldPath(player, history, tickDelta);
            if (path.size() < 2) continue;
            float cullPadding = Math.max(0.25f, trailHeight.get() * 0.72f + Math.abs(trailDown.get()));
            if (!pathVisible(path, cullPadding)) continue;
            renderRiggedTrail(renderer, pipeline, depthMode, history, path, tickDelta, phaseBase, time);
        }
    }

    private void renderShards(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta, boolean useDepth) {
        Vec3 camera = RenderState.cameraPos;
        if (camera == null) return;
        {
            shardPlayers.clear();
            for (Player player : mc.level.players()) {
                if (shouldRenderPlayer(player) && !player.isInvisible()
                        && player.position().distanceToSqr(camera) <= ENERGY_RANGE_SQ) shardPlayers.add(player);
            }
            shardPlayers.sort(Comparator.comparingDouble(p -> p.position().distanceToSqr(camera)));
            if (shardPlayers.size() > ENERGY_MAX_PLAYERS) {
                shardPlayers.subList(ENERGY_MAX_PLAYERS, shardPlayers.size()).clear();
            }
            retainRenderedPlayers(shardTrails.keySet(), shardPlayers);
            if (shardPlayers.isEmpty()) return;

            String spawn = shardSpawn.get();
            ShardTrail.Options options = new ShardTrail.Options(lifeTimeTicks.get()*0.05f, shardLength.get(),
                    shardDensity.get(), shardOpacity.get(), shardTint.get()/100f, shardDistortion.get(), shardReflection.get(),
                    shardSparks.get(), !"Lines".equals(spawn), !"Shards".equals(spawn), fxSpeed.get());
            Renderer3D target = useDepth ? depthRenderer : renderer;
            if (target == null) return;
            RenderPipeline pipeline = useDepth ? WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE_DEPTH
                    : WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE;
            Renderer3D.DepthMode depthMode = useDepth ? Renderer3D.DepthMode.MAIN : Renderer3D.DepthMode.NONE;
            MeshBuilder glow = null, sparks = null;
            Vector3f right = BILLBOARD_RIGHT.set(1.0f, 0.0f, 0.0f).rotate(RenderState.cameraRotation);
            Vector3f up = BILLBOARD_UP.set(0.0f, 1.0f, 0.0f).rotate(RenderState.cameraRotation);
            Vec3 cameraRight = new Vec3(right.x, right.y, right.z), cameraUp = new Vec3(up.x, up.y, up.z);
            double now = (mc.level.getGameTime() + (double) tickDelta)*0.05;
            int maskBudget = ShardTrail.MASK_BUDGET;
            int phase = currentColorPhase(tickDelta);
            for (Player player : shardPlayers) {
                ShardTrail trail = shardTrails.computeIfAbsent(player.getUUID(), id -> new ShardTrail(id.getMostSignificantBits() ^ id.getLeastSignificantBits()));
                trail.update(player.getPosition(tickDelta), player.getDeltaMovement(),
                        Mth.rotLerp(tickDelta, player.yBodyRotO, player.yBodyRot), now, options);
                if (!trail.hasBursts()) continue;
                if (glow == null) {
                    glow = target.batchTextured(pipeline, ShardTrail.GLOW, depthMode);
                    if (glow == null) return;
                    if (options.sparks() && options.shards()) {
                        sparks = target.batchTextured(pipeline, TextureStorage.FIRE_FLY, depthMode);
                    }
                }
                maskBudget -= trail.render(glow, sparks, camera, now, options,
                        index -> getColorArgb(phase + index), useDepth, maskBudget, cameraRight, cameraUp);
            }
        }
    }

    private void renderEnergy(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta, boolean useDepth) {
        Vec3 camera = RenderState.cameraPos;
        if (camera == null) return;
        {
            energyPlayers.clear();
            for (Player player : mc.level.players()) {
                if (shouldRenderPlayer(player) && !player.isInvisible()
                        && player.position().distanceToSqr(camera) <= ENERGY_RANGE_SQ) energyPlayers.add(player);
            }
            energyPlayers.sort(Comparator.comparingDouble(p -> p.position().distanceToSqr(camera)));
            if (energyPlayers.size() > ENERGY_MAX_PLAYERS) {
                energyPlayers.subList(ENERGY_MAX_PLAYERS, energyPlayers.size()).clear();
            }
            retainRenderedPlayers(energyTrails.keySet(), energyPlayers);
            if (energyPlayers.isEmpty()) return;

            EnergyTrail.Options options = new EnergyTrail.Options(lifeTimeTicks.get() * 0.05f,
                    trailScale.get() / 0.95f, energyShrink.get(), energySpread.get(), energyRise.get(), fxSpeed.get());
            RenderPipeline pipeline = energyGlow.get()
                    ? (useDepth ? WorldRenderPipelines.WORLD_COLORED_ADDITIVE_DEPTH : LootViewPipelines.ADDITIVE_NO_DEPTH)
                    : (useDepth ? WorldRenderPipelines.WORLD_COLORED_DEPTH : WorldRenderPipelines.WORLD_COLORED);
            Renderer3D target = useDepth ? depthRenderer : renderer;
            if (target == null) return;
            MeshBuilder mesh = null;
            int share = ENERGY_VERTEX_BUDGET / energyPlayers.size();
            int phase = currentColorPhase(tickDelta);
            int head = getColorArgb(phase + colorLengthSpread.get());
            int tail = getColorArgb(phase + colorAgeSpread.get());
            if (animatedColorMode() == AnimatedRenderColors.Mode.STATIC) {
                tail = AnimatedRenderColors.brighten(head, 0.4f);
            }
            long captureNow = System.nanoTime();
            double now = (mc.level.getGameTime() + (double) tickDelta) * 0.05;
            for (Player player : energyPlayers) {
                EnergyTrail trail = energyTrails.computeIfAbsent(player.getUUID(), id -> new EnergyTrail());
                var pose = PlayerPoseCapture.latest(player.getId());
                TrailHistory movement = histories.get(player.getUUID());
                if (pose != null && pose.captureNanos() >= energyCaptureEpoch
                        && captureNow - pose.captureNanos() <= 150_000_000L
                        && pose.origin().distanceToSqr(player.position()) < 4.0) {
                    trail.update(pose, now, movement == null ? 0f : movement.horizontalSpeed, options);
                }
                if (!trail.hasHistory(now, options.lifetime())
                        || !Renderer3D.Culling.isInFrustum(trail.bounds(options.spread() + Math.abs(options.rise()) + 0.5f))) continue;
                if (mesh == null) {
                    mesh = target.batch(pipeline, useDepth ? Renderer3D.DepthMode.MAIN : Renderer3D.DepthMode.NONE);
                    if (mesh == null) return;
                }
                trail.render(mesh, camera, now, options, head, tail, share);
            }
        }
    }

    private Renderer3D.DepthMode classicDepthMode(boolean useDepth) {
        if (!useDepth) return Renderer3D.DepthMode.NONE;
        var target = mc.gameRenderer.mainRenderTarget();
        var color = target != null ? target.getColorTextureView() : null;
        if (color != null && (SeeInvisiblesVisualDepth.preDepthViewFor(color) != null
                || PreTranslucentDepth.getCapturedDepthView() != null)) {
            return Renderer3D.DepthMode.PRE_DEPTH;
        }
        return Renderer3D.DepthMode.MAIN;
    }

    private MeshBuilder fireflyMesh(Renderer3D renderer, RenderPipeline texturedPipeline, boolean useDepth,
                                    Renderer3D.DepthMode depthMode) {
        if (glowSprites.get()) {
            return renderer.batch(
                    useDepth ? WorldRenderPipelines.WORLD_GLOW_SPRITE_DEPTH : WorldRenderPipelines.WORLD_GLOW_SPRITE,
                    depthMode);
        }
        return renderer.batchTextured(texturedPipeline, TextureStorage.FIRE_FLY, depthMode);
    }

    private void renderClassicFireflyTail(Renderer3D renderer, float tickDelta, boolean useDepth) {
        RenderPipeline pipeline = useDepth
                ? WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE_DEPTH
                : WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE;
        Renderer3D.DepthMode depthMode = classicDepthMode(useDepth);
        MeshBuilder mesh = fireflyMesh(renderer, pipeline, useDepth, depthMode);
        if (mesh == null) return;

        Quaternionf camRot = RenderState.cameraRotation;
        int phaseBase = currentColorPhase(tickDelta);
        float baseScale = trailScale.get();

        for (Player player : mc.level.players()) {
            if (!shouldRenderPlayer(player)) continue;
            TrailHistory history = histories.get(player.getUUID());
            if (history == null) continue;
            List<Vec3> path = buildWorldPath(player, history, tickDelta);
            if (path.size() < 2) continue;
            if (!pathVisible(path, Math.max(0.25f, trailScale.get() * 1.35f))) continue;

            Vec3 camera = RenderState.cameraPos;
            if (camera == null) continue;
            List<Vector3f> points = prepareCurvePoints(path, camera);

            TrailRibbonCurve curve;
            try {
                curve = new TrailRibbonCurve(points);
            } catch (IllegalArgumentException ignored) {
                continue;
            }

            double cameraDistance = camera.distanceTo(player.position());
            float distanceSpacing = (float) Math.max(0.0, (cameraDistance - 18.0) * 0.0045);
            float spacing = Math.max(FIREFLY_MIN_SPACING, Math.max(baseScale * 0.24f, distanceSpacing));
            int stamps = Math.max(2, Math.min(FIREFLY_MAX_STAMPS, (int) Math.ceil(curve.totalLength() / spacing) + 1));
            Vector3f sampled = sampledScratch;
            float speedResponse = Math.min(1.0f, history.smoothedSpeed / SPEED_RESPONSE);
            float lengthFade = smoothstep(0.04f, 0.55f, curve.totalLength());

            for (int i = 0; i < stamps; i++) {
                float u = stamps <= 1 ? 1.0f : i / (float) (stamps - 1);
                curve.sample(u, sampled);
                int color = samplePathColor(history, u, tickDelta, phaseBase);
                float envelope = smoothPathEnvelope(u);
                if (envelope <= 0.004f) continue;

                float breathing = 0.92f + 0.08f * (float) Math.sin(u * 21.0f - (mc.player.tickCount + tickDelta) * 0.19f);
                float headGain = 0.92f + 0.18f * smoothstep(0.62f, 1.0f, u);
                float size = baseScale * breathing * headGain * (0.82f + speedResponse * 0.12f);

                int core = AnimatedRenderColors.scaleAlpha(color, 0.72f * envelope * lengthFade);
                addBillboardQuad(mesh, camera.x + sampled.x, camera.y + sampled.y + 0.9,
                        camera.z + sampled.z, size * 0.72f, camRot, core);
            }
        }
    }

    private boolean shouldRenderPlayer(Player player) {
        if (visibility.get(SETTING_ONLY_SELF) && player != mc.player) return false;
        return !(visibility.get(SETTING_HIDE_FIRST_PERSON)
                && player == mc.player
                && mc.options.getCameraType().isFirstPerson());
    }

    private List<Vec3> buildWorldPath(Player player, TrailHistory history, float tickDelta) {
        ArrayList<Vec3> out = pathScratch;
        out.clear();
        float renderTick = player.tickCount - 1.0f + tickDelta;
        float cutoff = renderTick - lifeTimeTicks.get();
        Vec3 last = null;
        TrailSample previousSample = null;
        for (TrailSample sample : history.samples) {
            Vec3 p = sample.position();
            if (!finite(p)) continue;
            if (sample.bornTime() > renderTick + 1.0e-4f) break;
            if (sample.bornTime() < cutoff) {
                previousSample = sample;
                continue;
            }
            if (out.isEmpty() && previousSample != null && previousSample.bornTime() < cutoff) {
                float span = sample.bornTime() - previousSample.bornTime();
                float blend = span > 1.0e-5f
                        ? Math.clamp((cutoff - previousSample.bornTime()) / span, 0.0f, 1.0f)
                        : 1.0f;
                Vec3 clippedTail = previousSample.position().lerp(p, blend);
                if (finite(clippedTail)) {
                    out.add(clippedTail);
                    last = clippedTail;
                }
            }
            if (last != null && last.distanceToSqr(p) > HISTORY_TELEPORT_DISTANCE * HISTORY_TELEPORT_DISTANCE) {
                out.clear();
                last = null;
            }
            if (last == null || last.distanceToSqr(p) > 1.0e-8) {
                out.add(p);
                last = p;
            }
            previousSample = sample;
        }

        Vec3 head = RenderMath.getLerpedPos(player, tickDelta);
        if (finite(head)) {
            if (last != null && last.distanceToSqr(head) > HISTORY_TELEPORT_DISTANCE * HISTORY_TELEPORT_DISTANCE) {
                out.clear();
            }
            if (out.isEmpty() || out.get(out.size() - 1).distanceToSqr(head) > 1.0e-8) out.add(head);
        }
        return out;
    }

    private List<Vector3f> prepareCurvePoints(List<Vec3> path, Vec3 camera) {
        ArrayList<Vector3f> points = curvePointBuffer;
        int size = path.size();
        for (int i = 0; i < size; i++) {
            Vector3f point;
            if (i < points.size()) {
                point = points.get(i);
            } else if (!curvePointPool.isEmpty()) {
                point = curvePointPool.remove(curvePointPool.size() - 1);
                points.add(point);
            } else {
                point = new Vector3f();
                points.add(point);
            }
            Vec3 p = path.get(i);
            point.set(
                    (float) (p.x - camera.x),
                    (float) (p.y - camera.y),
                    (float) (p.z - camera.z)
            );
        }
        while (points.size() > size) {
            curvePointPool.add(points.remove(points.size() - 1));
        }
        return points;
    }

    private static boolean finite(Vec3 point) {
        return point != null
                && Double.isFinite(point.x)
                && Double.isFinite(point.y)
                && Double.isFinite(point.z);
    }

    private void renderRiggedTrail(Renderer3D renderer,
                                   RenderPipeline pipeline,
                                   Renderer3D.DepthMode depthMode,
                                   TrailHistory history,
                                   List<Vec3> worldPath,
                                   float tickDelta,
                                   int phaseBase,
                                   float time) {
        Vec3 camera = RenderState.cameraPos;
        if (camera == null) return;

        List<Vector3f> curvePoints = prepareCurvePoints(worldPath, camera);

        TrailRibbonCurve curve;
        try {
            curve = new TrailRibbonCurve(curvePoints, isTrailMode());
        } catch (IllegalArgumentException ignored) {
            return;
        }

        int longitudinalSteps = ribbonSteps(curve.totalLength());
        trailRig.ribbon().update(RIBBON_DEFORM_ID, curve);
        GpuBufferSlice bones = RigBonesUniforms.upload(trailRig);
        GpuBufferSlice deform = RigDeformUniforms.upload(trailRig.deform());
        GpuBufferSlice ribbon = RigRibbonUniforms.upload(trailRig.ribbon());
        Renderer3D.BatchBindings bindings = Renderer3D.BatchBindings.none()
                .withUniform(RigBonesUniforms.BLOCK_NAME, bones)
                .withUniform(RigDeformUniforms.BLOCK_NAME, deform)
                .withUniform(RigRibbonUniforms.BLOCK_NAME, ribbon);
        MeshBuilder mesh = renderer.batch(pipeline, depthMode, bindings);
        if (mesh == null) return;

        float center = trailDown.get() + trailHeight.get() * 0.5f;
        float halfHeight = trailHeight.get() * 0.5f;
        emitClassicRigSheet(mesh, history, tickDelta, phaseBase, time, center, halfHeight,
                longitudinalSteps, smoothstep(0.04f, 0.55f, curve.totalLength()));
    }

    private void emitClassicRigSheet(MeshBuilder mesh,
                                     TrailHistory history,
                                     float tickDelta,
                                     int phaseBase,
                                     float time,
                                     float centerLateral,
                                     float halfHeight,
                                     int longitudinalSteps,
                                     float lengthFade) {
        for (int i = 0; i < longitudinalSteps; i++) {
            float u0 = i / (float) longitudinalSteps;
            float u1 = (i + 1) / (float) longitudinalSteps;
            int color0 = AnimatedRenderColors.scaleAlpha(samplePathColor(history, u0, tickDelta, phaseBase), lengthFade);
            int color1 = AnimatedRenderColors.scaleAlpha(samplePathColor(history, u1, tickDelta, phaseBase), lengthFade);

            mesh.ensureQuadCapacity();
            int v0 = rigVertex(mesh, u0, 0.0f, centerLateral - halfHeight, 0.0f, 0.0f, 1.0f, color0, time);
            int v1 = rigVertex(mesh, u0, 1.0f, centerLateral + halfHeight, 0.0f, 0.0f, 1.0f, color0, time);
            int v2 = rigVertex(mesh, u1, 1.0f, centerLateral + halfHeight, 0.0f, 0.0f, 1.0f, color1, time);
            int v3 = rigVertex(mesh, u1, 0.0f, centerLateral - halfHeight, 0.0f, 0.0f, 1.0f, color1, time);
            mesh.quad(v0, v1, v2, v3);
        }
    }

    private static double horizontalDistanceBetween(Vec3 a, Vec3 b) {
        double dx = b.x - a.x;
        double dz = b.z - a.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static float smoothstep(float a, float b, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - a) / Math.max(1.0e-6f, b - a)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static int rigVertex(MeshBuilder mesh,
                                 float u,
                                 float v,
                                 float lateral,
                                 float depth,
                                 float normalY,
                                 float normalZ,
                                 int argb,
                                 float time) {
        return mesh.raw3(0.0f, 0.0f, 0.0f)
                .raw2(u, v)
                .raw3(0.0f, normalY, normalZ)
                .colorArgb(argb)
                .u8x4(0, 0, 0, 0)
                .unorm8x4(1.0f, 0.0f, 0.0f, 0.0f)
                .vec4(u, lateral, depth, time)
                .uint(RIBBON_META)
                .next();
    }

    private static int ribbonSteps(float length) {
        if (!Float.isFinite(length) || length <= 0.0f) return 12;
        return Math.max(12, Math.min(RIBBON_LONGITUDINAL_STEPS_MAX, (int) Math.ceil(length / 0.17f)));
    }

    private static boolean pathVisible(List<Vec3> path, float padding) {
        if (path == null || path.isEmpty()) return false;
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (Vec3 p : path) {
            if (p == null) continue;
            minX = Math.min(minX, p.x);
            minY = Math.min(minY, p.y);
            minZ = Math.min(minZ, p.z);
            maxX = Math.max(maxX, p.x);
            maxY = Math.max(maxY, p.y);
            maxZ = Math.max(maxZ, p.z);
        }
        if (!Double.isFinite(minX)) return false;
        double pad = Math.max(0.05, padding);
        return Renderer3D.Culling.isInFrustum(minX - pad, minY - pad, minZ - pad,
                maxX + pad, maxY + pad, maxZ + pad);
    }

    private int samplePathColor(TrailHistory history, float u, float tickDelta, int phaseBase) {
        float t = Math.max(0.0f, Math.min(1.0f, u));
        int phase = phaseBase
                + Math.round(t * colorLengthSpread.get())
                + Math.round((1.0f - t) * colorAgeSpread.get());
        int animated = getColorArgb(phase);

        if (!history.samples.isEmpty()) {
            int index = Math.min(history.samples.size() - 1, Math.max(0, Math.round(t * (history.samples.size() - 1))));
            TrailSample sample = history.samples.get(index);
            if (animatedColorMode() == AnimatedRenderColors.Mode.STATIC) {
                animated = sample.color();
            }
        }

        float lift = (1.0f - t) * (1.0f - t) * 0.24f;
        int mixed = AnimatedRenderColors.mixArgb(animated, (animated & 0xFF000000) | 0x00FFFFFF, lift);
        float life = lifeTimeTicks.get();
        float renderTick = history.currentTick - 1.0f + tickDelta;
        float remaining = life - Math.max(0.0f, renderTick - history.lastMovedTick);
        float terminalFade = smoothstep(0.0f, Math.min(5.0f, life * 0.45f), remaining);
        return AnimatedRenderColors.scaleAlpha(mixed, smoothPathEnvelope(t) * terminalFade);
    }

    private static float smoothPathEnvelope(float u) {
        float t = Math.max(0.0f, Math.min(1.0f, u));
        float tail = smoothstep(0.0f, 0.20f, t);
        float head = 0.88f + 0.12f * smoothstep(0.62f, 1.0f, t);
        return tail * head;
    }

    private void spawnWalkParticles(Player player, int colorIndex) {
        int count = particleWalkCount.get();
        if (count <= 0) return;
        for (int i = 0; i < count; i++) {
            spawnParticleAround(player, colorIndex, 0.5, 0.4, 0.1);
        }
    }

    private void spawnJumpParticles(Player player, int colorIndex) {
        int count = particleJumpCount.get();
        if (count <= 0) return;
        for (int i = 0; i < count; i++) {
            spawnParticleAround(player, colorIndex, 0.4, 0.1, 0.2);
        }
    }

    private void spawnProjectileParticles(int colorIndex) {
        if (mc.player == null) return;
        int count = particleProjectileCount.get();
        if (count <= 0) return;

        int spawned = 0;
        var box = mc.player.getBoundingBox().inflate(PROJECTILE_SCAN_RADIUS);
        List<Projectile> projectiles = mc.level.getEntitiesOfClass(
                Projectile.class,
                box,
                e -> true
        );

        for (Projectile p : projectiles) {
            if (p instanceof AbstractArrow persistent && isInGround(persistent)) {
                continue;
            }
            if (spawned >= PROJECTILE_MAX_SPAWN) break;
            for (int i = 0; i < count && spawned < PROJECTILE_MAX_SPAWN; i++) {
                spawnParticleAt(
                        p.getX() + random.nextDouble() * 0.6 - 0.3,
                        p.getY() + random.nextDouble() * Math.max(0.2, p.getBbHeight()),
                        p.getZ() + random.nextDouble() * 0.6 - 0.3,
                        colorIndex
                );
                spawned++;
            }
        }
    }

    private boolean isInGround(AbstractArrow projectile) {
        if (projectile == null) return false;
        try {
            return ((PersistentProjectileEntityAccessor) projectile).combatant$isInGround();
        } catch (Throwable t) {
            return false;
        }
    }

    private void spawnParticleAround(Player player, int colorIndex, double radius, double height, double motionScale) {
        double px = player.getX() + random.nextDouble() * radius - radius * 0.5;
        double py = player.getY() + random.nextDouble() * Math.max(0.1, height);
        double pz = player.getZ() + random.nextDouble() * radius - radius * 0.5;
        spawnParticleAt(px, py, pz, colorIndex, motionScale);
    }

    private void spawnParticleAt(double x, double y, double z, int colorIndex) {
        spawnParticleAt(x, y, z, colorIndex, 0.12);
    }

    private void spawnParticleAt(double x, double y, double z, int colorIndex, double motionScale) {
        if (extraParticles.size() >= PARTICLE_MAX) {
            extraParticles.remove(0);
        }

        double motion = 0.06 * motionScale;
        Vec3 vel = new Vec3(
                random.nextDouble() * motion * 2 - motion,
                random.nextDouble() * 0.03 - 0.015,
                random.nextDouble() * motion * 2 - motion
        );

        int color = particleRandomColor.get() ? randomColor() : getColorArgb(colorIndex);
        ParticleTexture tex = resolveParticleTexture();
        long life = particleLifeMs.get();
        long fadeIn = Math.min(200L, life / 4L);
        long fadeOut = Math.min(700L, life / 2L);

        extraParticles.add(new Particle3D(
                new Vec3(x, y, z),
                vel,
                life,
                fadeIn,
                fadeOut,
                particleSize.get(),
                color,
                tex.texture(),
                tex.index(),
                PARTICLE_SIMULATION.linearDrag(),
                PARTICLE_SIMULATION.gravity(),
                (random.nextFloat() - 0.5f) * 8f
        ));
    }

    private void renderExtraParticles(Renderer3D renderer, float tickDelta) {
        boolean useDepth = depthTest.get();
        Renderer3D.DepthMode depthMode = classicDepthMode(useDepth);
        RenderPipeline pipeline = !useDepth ? WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE
                : depthMode == Renderer3D.DepthMode.PRE_DEPTH ? WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE_LIQUID_IGNORE
                : WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE_DEPTH;
        Quaternionf camRot = RenderState.cameraRotation;

        if (particleTexture.get() == ParticleTextureMode.BLOOM) {
            MeshBuilder mesh = fireflyMesh(renderer, pipeline, useDepth, depthMode);
            if (mesh == null) return;
            for (Particle3D p : extraParticles) {
                renderParticle(mesh, p, tickDelta, camRot);
            }
            return;
        }

        clearBuckets(particleBuckets);
        for (Particle3D p : extraParticles) {
            int idx = p.textureIndex();
            if (idx >= 0 && idx < particleBuckets.length) {
                particleBuckets[idx].add(p);
            }
        }

        for (int i = 0; i < particleBuckets.length; i++) {
            List<Particle3D> bucket = particleBuckets[i];
            if (bucket.isEmpty()) continue;
            MeshBuilder mesh = renderer.batchTextured(pipeline, TextureStorage.RANDOM_PARTICLES[i], depthMode);
            if (mesh == null) continue;
            for (Particle3D p : bucket) {
                renderParticle(mesh, p, tickDelta, camRot);
            }
        }
    }

    private void renderParticle(MeshBuilder mesh, Particle3D particle, float tickDelta, Quaternionf camRot) {
        float alpha = particle.alpha();
        if (alpha <= 0.01f) return;
        int argb = withAlpha(particle.color(), (int) (((particle.color() >>> 24) & 0xFF) * alpha));
        addBillboardQuad(mesh,
                particle.interpolatedX(tickDelta),
                particle.interpolatedY(tickDelta),
                particle.interpolatedZ(tickDelta),
                particle.size(), camRot, argb);
    }

    private int randomColor() {
        float h = random.nextFloat();
        float s = 0.7f + random.nextFloat() * 0.3f;
        float v = 0.8f + random.nextFloat() * 0.2f;
        return Color.HSBtoRGB(h, s, v) | 0xFF000000;
    }

    private ParticleTexture resolveParticleTexture() {
        if (particleTexture.get() == ParticleTextureMode.BLOOM) {
            return new ParticleTexture(TextureStorage.FIRE_FLY, -1);
        }
        int idx = random.nextInt(TextureStorage.RANDOM_PARTICLES.length);
        return new ParticleTexture(TextureStorage.RANDOM_PARTICLES[idx], idx);
    }

    private boolean usesSecondaryColor() {
        return AnimatedRenderColors.usesSecondary(animatedColorMode());
    }

    private boolean isTailMode() {
        return "Tail".equals(trailMode.get());
    }

    private boolean isShardMode() {
        return "Shards".equals(trailMode.get());
    }

    private boolean isEnergyMode() {
        return "Energy".equals(trailMode.get());
    }

    private boolean isTrailMode() {
        return "Trail".equals(trailMode.get());
    }

    private boolean isTrailDownVisible() {
        return isTrailMode();
    }

    private int getColorArgb(int count) {
        return AnimatedRenderColors.resolve(
                animatedColorMode(),
                colorSpeed.get(),
                count,
                colorValue.getArgb(),
                colorValue2.getArgb(),
                true
        );
    }

    private int currentColorPhase(float tickDelta) {
        if (mc.player == null) return colorPhase.get();
        return Math.round((mc.player.tickCount + tickDelta) * 4.0f) + colorPhase.get();
    }

    private AnimatedRenderColors.Mode animatedColorMode() {
        return switch (colorMode.get()) {
            case "Rainbow" -> AnimatedRenderColors.Mode.RAINBOW;
            case "LightRainbow" -> AnimatedRenderColors.Mode.LIGHT_RAINBOW;
            case "Sky" -> AnimatedRenderColors.Mode.SKY;
            case "Fade" -> AnimatedRenderColors.Mode.FADE;
            case "DoubleColor" -> AnimatedRenderColors.Mode.DOUBLE_COLOR;
            case "Analogous" -> AnimatedRenderColors.Mode.ANALOGOUS;
            case "Theme" -> AnimatedRenderColors.Mode.THEME;
            default -> AnimatedRenderColors.Mode.STATIC;
        };
    }

    private static final class TrailHistory {
        private final List<TrailSample> samples = new ArrayList<>();
        private Vec3 lastTickPosition;
        private float smoothedSpeed;
        private float horizontalSpeed;
        private float lastMovedTick;
        private float currentTick;

        private void reset(Vec3 position, int tick, int color) {
            samples.clear();
            samples.add(new TrailSample(position, color, tick, 0.0f));
            lastTickPosition = position;
            smoothedSpeed = 0.0f;
            horizontalSpeed = 0.0f;
            lastMovedTick = tick;
            currentTick = tick;
        }
    }

    private record TrailSample(Vec3 position, int color, float bornTime, float speed) {
    }

    private record ParticleTexture(net.minecraft.resources.Identifier texture, int index) {
    }

}

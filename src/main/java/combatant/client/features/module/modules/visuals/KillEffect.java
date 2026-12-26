/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.config.LegacyConfigMigration;
import combatant.client.config.SettingDef;
import combatant.client.config.model.LoadResult;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.FlagSetValue;
import combatant.client.features.module.Modules;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.effects.collapse.ModelCollapse;
import combatant.client.render.effects.burst.BurstColors;
import combatant.client.render.effects.burst.DissolveSurface;
import combatant.client.render.effects.burst.EnergyBurst;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.features.relations.CategoryService;
import combatant.client.render.effects.collapse.ModelCollapseCapture;
import combatant.client.util.resources.asset.AssetLoad;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.effects.KillBlur;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.world.WorldOpaqueGeometryPass;
import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.error.FailureIsolation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import combatant.client.util.sound.SoundAsset;
import combatant.client.util.sound.SoundCatalog;
import combatant.client.util.sound.SoundKey;
import combatant.client.util.sound.SoundOptions;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(id = "killeffect", displayName = "KillEffect", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.killeffect.description")
public class KillEffect extends Module implements PostProcessPass, WorldRenderContributions.PostEffects, WorldRenderContributions.Contributor, PostProcessManager.Owner, LegacyConfigMigration {
    private static final BooleanGroupValue.Member OPTION_SPIKES = BooleanGroupValue.Member.of("spikes", true);
    private static final BooleanGroupValue.Member OPTION_SATURATION = BooleanGroupValue.Member.of("saturation", false);
    private static final BooleanGroupValue.Member OPTION_ZOOM = BooleanGroupValue.Member.of("zoom", false);
    private static final BooleanGroupValue.Member OPTION_SHAKE = BooleanGroupValue.Member.of("shake", false);
    private static final BooleanGroupValue.Member OPTION_BLUR = BooleanGroupValue.Member.of("blur", true);
    private static final BooleanGroupValue.Member OPTION_MODEL_COLLAPSE = BooleanGroupValue.Member.of("model_collapse", false);
    @Override
    public java.util.List<PostProcessPass> postProcessPasses() {
        return java.util.List.of(this);
    }

    private static final long KILL_BLUR_ATTACK_MS = 55L;
    private static final long KILL_BLUR_DURATION_MS = 520L;
    private static final long DAMAGE_CREDIT_TTL_MS = 30_000L;
    private static final double EFFECT_DETECTION_RADIUS = 192.0;
    private static final String SETTING_MODE = "mode";
    private static final String SETTING_Y_SPEED = "y_speed";
    private static final String SETTING_PLAY_SOUND = "play_sound";
    private static final String SETTING_SOUND_VOLUME = "sound_volume";
    private static final String SETTING_COLOR = "color";
    private static final String SETTING_MOBS = "mobs";
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_MODE) private final ModeValue mode = new ModeValue("killEffectMode", "Orthodox", "Orthodox", "Scan", "Dissolve", "None") {
        @Override public LoadResult fromJson(Object json) {
            return super.fromJson(json instanceof String value && !getOptions().contains(value) ? "None" : json);
        }
    };
    @SettingId(SETTING_Y_SPEED) private final NumberValue<Integer> ySpeed =
            new NumberValue<Integer>("killEffectYSpeed", 0, -10, 10).visibleWhen(() -> "Orthodox".equals(mode.get()));
    @SettingId(SETTING_PLAY_SOUND) private final BooleanValue playSound =
            new BooleanValue("killEffectPlaySound", true).visibleWhen(() -> "Orthodox".equals(mode.get()));
    @SettingId(SETTING_SOUND_VOLUME) private final NumberValue<Double> soundVolume =
            new NumberValue<Double>("killEffectSoundVolume", 1.0, 0.0, 2.0).visibleWhen(() -> "Orthodox".equals(mode.get()) && playSound.get());
    @SettingId(SETTING_COLOR) private final RGBAColorValue color =
            new RGBAColorValue("killEffectColor", "#FFFF9600").visibleWhen(() -> "Orthodox".equals(mode.get()));
    @SettingId(SETTING_MOBS) private final BooleanValue mobs = new BooleanValue("killEffectMobs", false);
    @SettingId("effects") private final FlagSetValue<BooleanGroupValue.Member> effects = new FlagSetValue<>("killEffectKillBlur",
            effectDefaults()) {
        @Override public LoadResult fromJson(Object json) {
            return super.fromJson(json instanceof Boolean legacy ? Map.of("blur", legacy, "model_collapse", false) : json);
        }
    };
    @SettingId("collapse_direction") private final ModeValue collapseDirection = new ModeValue("killEffectCollapseDirection", "BottomUp", "BottomUp", "TopDown").visibleWhen(this::collapseEnabled);
    @SettingId("collapse_wave") private final NumberValue<Integer> collapseWave = new NumberValue<Integer>("killEffectCollapseWave", 350, 100, 1000).visibleWhen(this::collapseEnabled);
    @SettingId("collapse_size") private final NumberValue<Integer> collapseSize = new NumberValue<Integer>("killEffectCollapseSize", 55, 30, 120).visibleWhen(this::collapseEnabled);
    @SettingId("collapse_impulse") private final NumberValue<Double> collapseImpulse = new NumberValue<Double>("killEffectCollapseImpulse", 1.0, 0.0, 3.0).visibleWhen(this::collapseEnabled);
    @SettingId("collapse_bounce") private final NumberValue<Integer> collapseBounce = new NumberValue<Integer>("killEffectCollapseBounce", 35, 0, 80).visibleWhen(this::collapseEnabled);
    @SettingId("collapse_life") private final NumberValue<Double> collapseLife = new NumberValue<Double>("killEffectCollapseLife", 6.0, 1.0, 15.0).visibleWhen(this::collapseEnabled);
    @SettingId("collapse_range") private final NumberValue<Integer> collapseRange = new NumberValue<Integer>("killEffectCollapseRange", 64, 16, 128).visibleWhen(this::collapseEnabled);
    @SettingId("collapse_hide") private final BooleanValue collapseHide = new BooleanValue("killEffectCollapseHide", true).visibleWhen(this::collapseEnabled);
    @SettingId private final BooleanValue localOnly = new BooleanValue("new_effect_local_only", true).visibleWhen(this::newMode);
    @SettingId private final NumberValue<Integer> scanDuration = new NumberValue<Integer>("scan_duration", 3200, 600, 6400).visibleWhen(this::scanEnabled);
    @SettingId private final NumberValue<Integer> scanRadius = new NumberValue<Integer>("scan_radius", 96, 8, 192).visibleWhen(this::scanEnabled);
    @SettingId private final NumberValue<Float> scanDistortion = new NumberValue<Float>("scan_distortion", 0.0f, 0.0f, 2.0f).visibleWhen(this::scanEnabled);
    @SettingId("scan_effects") private final BooleanGroupValue scanEffects = new BooleanGroupValue("scan_effects", List.of(OPTION_SPIKES, OPTION_SATURATION, OPTION_ZOOM, OPTION_SHAKE))
            .legacyKey(OPTION_SPIKES, "scan_spikes")
            .legacyKey(OPTION_SATURATION, "scan_saturation")
            .legacyKey(OPTION_ZOOM, "scan_zoom")
            .legacyKey(OPTION_SHAKE, "scan_shake").visibleWhen(this::scanEnabled);
    @SettingId private final NumberValue<Integer> dissolveCount = new NumberValue<Integer>("dissolve_count", 280, 80, 650).visibleWhen(this::dissolveEnabled);
    @SettingId private final NumberValue<Float> dissolveSize = new NumberValue<Float>("dissolve_size", 0.115f, 0.045f, 0.22f).visibleWhen(this::dissolveEnabled);
    @SettingId private final NumberValue<Integer> dissolveHold = new NumberValue<Integer>("dissolve_hold", 200, 0, 500).visibleWhen(this::dissolveEnabled);
    @SettingId private final NumberValue<Integer> dissolveFade = new NumberValue<Integer>("dissolve_fade", 1050, 250, 2400).visibleWhen(this::dissolveEnabled);
    @SettingId private final NumberValue<Float> dissolveRise = new NumberValue<Float>("dissolve_rise", 1.75f, 0.35f, 4.0f).visibleWhen(this::dissolveEnabled);
    @SettingId private final NumberValue<Float> dissolveChaos = new NumberValue<Float>("dissolve_chaos", 0.75f, 0.0f, 1.75f).visibleWhen(this::dissolveEnabled);
    @SettingId private final BooleanValue dissolveDepth = new BooleanValue("dissolve_depth", true).visibleWhen(this::dissolveEnabled);
    @SettingId private final ModeValue burstColorMode = new ModeValue("burst_color_mode", "Theme", "Theme", "Static", "Rainbow", "LightRainbow", "Sky", "Fade", "DoubleColor", "Analogous", "Relations").visibleWhen(this::newMode);
    @SettingId private final RGBAColorValue burstPrimary = new RGBAColorValue("burst_color", "#FFFFFFFF").visibleWhen(() -> newMode() && !"Theme".equals(burstColorMode.get()) && !"Relations".equals(burstColorMode.get()));
    @SettingId private final RGBAColorValue burstSecondary = new RGBAColorValue("burst_color_2", "#FFFFFFFF").visibleWhen(() -> newMode() && AnimatedRenderColors.usesSecondary(BurstColors.mode(burstColorMode.get())));
    @SettingId private final NumberValue<Integer> burstColorSpeed = new NumberValue<Integer>("burst_color_speed", 18, 2, 54).visibleWhen(() -> newMode() && !"Relations".equals(burstColorMode.get()) && AnimatedRenderColors.animated(BurstColors.mode(burstColorMode.get())));
    private final EnergyBurst burst = new EnergyBurst();
    private final Map<UUID, PendingDissolve> pendingDissolves = new LinkedHashMap<>();
    private String previousMode;
    private volatile long cameraStartedMs;
    private record PendingDissolve(Vec3 origin, long start, long seed, EnergyBurst.DissolveStyle style) {}
    private final ModelCollapse collapse = new ModelCollapse();
    private long collapseOpaqueFrame = Long.MIN_VALUE;
    private boolean collapseWasEnabled;

    private static List<BooleanGroupValue.Member> effectDefaults() {
        return List.of(OPTION_BLUR, OPTION_MODEL_COLLAPSE);
    }

    @Override
    public void migrateLegacyConfig(Object json) {
        if (json instanceof Map<?, ?> legacy && !legacy.containsKey("effects")
                && legacy.get("kill_blur") instanceof Boolean blur) effects.set(OPTION_BLUR, blur);
    }

    private boolean scanEnabled() { return "Scan".equals(mode.get()); }
    private boolean dissolveEnabled() { return "Dissolve".equals(mode.get()); }
    private boolean newMode() { return scanEnabled() || dissolveEnabled(); }
    private boolean captureEnabled() { return collapseEnabled() || dissolveEnabled(); }
    private boolean collapseEnabled() { return effects.get(OPTION_MODEL_COLLAPSE); }
    private boolean blurEnabled() { return effects.get(OPTION_BLUR); }
    private ModelCollapse.Settings collapseSettings() {
        return new ModelCollapse.Settings(collapseSize.get() / 1000.0, collapseImpulse.get(), collapseBounce.get() / 100.0,
                collapseLife.get(), collapseWave.get() / 1000.0, "TopDown".equals(collapseDirection.get()), collapseRange.get());
    }

    public ModelCollapseCapture.Target collapseTarget(LivingEntity entity, float delta) {
        if (!isEnabled() || !captureEnabled() || mc.level == null || mc.player == null
                || entity == mc.player || entity.level() != mc.level || (!mobs.get() && !(entity instanceof Player))
                || entity.isInvisible() || entity.distanceToSqr(mc.player) > Math.pow(Math.max(collapseEnabled() ? collapseRange.get() : 0, dissolveEnabled() ? 64 : 0), 2)) return null;
        boolean dead = entity.isDeadOrDying();
        ModelCollapseCapture.Target target = new ModelCollapseCapture.Target(entity.getUUID(), entity.getId(), collapse.generation(),
                entity.getPosition(delta), entity.getDeltaMovement(), entity.getBbHeight(), dead,
                dead || entity.getHealth() <= Math.max(6f, entity.getMaxHealth() * 0.3f));
        return !dead || collapse.wantsDeadCapture(target.uuid()) || collapse.hiding(target) ? target : null;
    }

    public ModelCollapse collapse() { return collapse; }
    public boolean hidesCollapse(ModelCollapseCapture.Target target) {
        return isEnabled() && collapseEnabled() && collapseHide.get() && collapse.hiding(target);
    }
    public boolean capturesCollapse() { return isEnabled() && captureEnabled(); }

    @AssetLoad
    public static void onResourceReload() {
        KillEffect module = Modules.get(KillEffect.class);
        if (module != null) {
            module.collapse.clear();
            module.burst.clear();
        }
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        if (mc.isSameThread()) resetState(mc.level);
        else mc.execute(() -> resetState(mc.level));
    }
    private final Map<UUID, Long> handled = new HashMap<>();
    private final Map<Integer, DamageCredit> damageCredits = new HashMap<>();
    private final List<OrthodoxMark> orthodoxMarks = new ArrayList<>();
    private volatile long killBlurStartedMs;
    private volatile ClientLevel stateLevel;
    private volatile long stateGeneration;
    // Published frames contain values, never mutable simulation objects or live collections.
    private volatile EffectFrame publishedFrame = EffectFrame.EMPTY;

    private record EffectFrame(List<OrthodoxMark> marks) {
        private static final EffectFrame EMPTY = new EffectFrame(List.of());
    }

    private void resetState(ClientLevel nextLevel) {
        stateGeneration++;
        stateLevel = nextLevel;
        handled.clear();
        damageCredits.clear();
        orthodoxMarks.clear();
        collapse.clear();
        pendingDissolves.clear();
        burst.clear();
        cameraStartedMs = 0;
        previousMode = mode.get();
        collapseWasEnabled = collapseEnabled();
        killBlurStartedMs = 0L;
        publishedFrame = EffectFrame.EMPTY;
    }

    private void publishFrame() {
        publishedFrame = new EffectFrame(List.copyOf(orthodoxMarks));
    }

    private static float smoothProgress(float value) {
        float clamped = Math.max(0f, Math.min(1f, value));
        return clamped * clamped * (3f - 2f * clamped);
    }

    /** Pure kill-detection policy, kept free of client state so it can be unit tested. */
    static final class Detection {
        private Detection() {
        }

        static boolean needed(String mode, boolean blurEnabled, boolean collapseEnabled) {
            return blurEnabled || collapseEnabled || (mode != null && !"None".equals(mode));
        }

        static boolean expired(long nowMs, long timestampMs, long ttlMs) {
            return nowMs - timestampMs > ttlMs;
        }
    }

    @Override
    public boolean isActive() {
        return isEnabled() && blurEnabled() && mc.player != null && mc.level != null
                && getKillBlurStrength(System.currentTimeMillis()) > 0.001f;
    }

    @Override
    public int getPriority() {
        return 15;
    }

    @Override
    public Phase getPhase() {
        return Phase.POST_HAND;
    }

    @Override
    public boolean render(PostProcessExecutionContext execution) {
        if (execution == null) return false;
        GpuTextureView src = execution.source();
        GpuTextureView dst = execution.destination();
        if (!isEnabled() || !blurEnabled() || src == null || dst == null) return false;

        float strength = getKillBlurStrength(System.currentTimeMillis());
        if (strength <= 0.001f) return false;

        return KillBlur.render(src, dst, strength);
    }

    @Override
    public void onEnable() {
        if (mc.isSameThread()) resetState(mc.level);
        else mc.execute(() -> { if (isEnabled()) resetState(mc.level); });
    }

    @Override
    public void onTick() {
        if (!mc.isSameThread()) {
            mc.execute(this::onTick);
            return;
        }
        if (!isEnabled()) return;
        if (mc.level == null || mc.player == null) {
            if (stateLevel != null) resetState(null);
            return;
        }
        if (stateLevel != mc.level) resetState(mc.level);

        boolean collapseActive = collapseEnabled();
        if (collapseWasEnabled && !collapseActive) {
            if (dissolveEnabled()) collapse.clearPiles(); else collapse.clear();
        }
        if (!Objects.equals(previousMode, mode.get())) {
            burst.clear(); pendingDissolves.clear(); collapse.cancelDissolveRequests(); cameraStartedMs = 0;
            if (!captureEnabled()) collapse.clear();
            previousMode = mode.get();
        }
        collapseWasEnabled = collapseActive;
        if (!blurEnabled()) killBlurStartedMs = 0L;
        long now = System.currentTimeMillis();
        if (!handled.isEmpty()) {
            handled.entrySet().removeIf(e -> Detection.expired(now, e.getValue(), DAMAGE_CREDIT_TTL_MS));
        }
        if (!damageCredits.isEmpty()) {
            damageCredits.entrySet().removeIf(e -> Detection.expired(now, e.getValue().recordedAtMs(), DAMAGE_CREDIT_TTL_MS));
        }

        // Entities are only queried when an enabled effect actually consumes kill detections.
        List<LivingEntity> candidates = Detection.needed(mode.get(), blurEnabled(), collapseActive)
                ? mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(EFFECT_DETECTION_RADIUS), e -> true)
                : List.of();
        for (LivingEntity entity : candidates) {
            if (entity == mc.player) continue;
            if (!mobs.get() && !(entity instanceof Player)) continue;
            UUID uuid = entity.getUUID();
            if (entity.isAlive() || entity.getHealth() > 0) {
                handled.remove(uuid);
                continue;
            }

            int id = entity.getId();
            if (handled.put(uuid, now) != null) continue;
            DamageCredit damageCredit = damageCredits.remove(id);
            boolean killedByLocalPlayer = damageCredit != null
                    && damageCredit.byLocalPlayer()
                    && now - damageCredit.recordedAtMs() <= DAMAGE_CREDIT_TTL_MS;
            if (blurEnabled() && killedByLocalPlayer) {
                killBlurStartedMs = now;
            }

            Vec3 pos = entity.position();

            if ("Orthodox".equals(mode.get())) {
                orthodoxMarks.add(new OrthodoxMark(pos, now));
                if (playSound.get()) {
                    KillSound.ORTHODOX.play(SoundOptions.at(pos).withGain(soundVolume.get()));
                }
            }
            if (newMode() && (!localOnly.get() || killedByLocalPlayer)) spawnNewEffect(entity, now);
            if (collapseActive && entity.distanceToSqr(mc.player) <= (double)collapseRange.get() * collapseRange.get()) {
                collapse.confirmDeath(entity.getUUID(), pos, collapseSettings());
            }
        }
        if (dissolveEnabled()) pollDissolves(now);
        if (captureEnabled()) collapse.tick(mc.level, mc.player.position());
        burst.tick(now);

        if (!orthodoxMarks.isEmpty()) {
            orthodoxMarks.removeIf(m -> now - m.createdAtMs > 3000);
        }
        publishFrame();
    }

    private void spawnNewEffect(LivingEntity entity, long now) {
        String colorMode = burstColorMode.get();
        int c0, c1;
        if ("Relations".equals(colorMode) && entity instanceof Player player) {
            c0 = CategoryService.getColor(player);
            c1 = AnimatedRenderColors.mixArgb(c0, 0xFFFFFFFF, 0.35f);
        } else {
            String resolvedMode = "Relations".equals(colorMode) ? "Theme" : colorMode;
            c0 = BurstColors.resolve(resolvedMode, burstColorSpeed.get(), 0, burstPrimary.getArgb(), burstSecondary.getArgb());
            c1 = BurstColors.resolve(resolvedMode, burstColorSpeed.get(), 180, burstPrimary.getArgb(), burstSecondary.getArgb());
        }
        long seed = now ^ entity.getUUID().getMostSignificantBits() ^ entity.getUUID().getLeastSignificantBits();
        if (scanEnabled()) {
            burst.spawn(entity.getEyePosition(), now, seed, new EnergyBurst.Style(scanRadius.get(), scanDuration.get(),
                    1.0f, 22, c0, c1, true, scanDistortion.get(), scanEffects.get(OPTION_SPIKES), scanEffects.get(OPTION_SATURATION), false));
            cameraStartedMs = now;
        } else if (dissolveEnabled() && entity.distanceToSqr(mc.player) <= 64 * 64
                && collapse.requestDissolve(entity.getUUID(), entity.position())) {
            pendingDissolves.put(entity.getUUID(), new PendingDissolve(entity.position(), now, seed,
                    new EnergyBurst.DissolveStyle(dissolveHold.get(), dissolveFade.get(), dissolveSize.get(),
                            dissolveRise.get(), dissolveChaos.get(), dissolveCount.get(), c0, c1, dissolveDepth.get())));
        }
    }

    private void pollDissolves(long now) {
        var iterator = pendingDissolves.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            PendingDissolve request = entry.getValue();
            var snapshot = collapse.pollDissolve(entry.getKey());
            if (snapshot != null) {
                burst.dissolve(request.origin(), DissolveSurface.sample(snapshot, request.style().count(), request.seed()),
                        now, request.seed(), request.style());
                iterator.remove();
            } else if (now - request.start() > 600 || now < request.start()) iterator.remove();
        }
    }

    @Override public void prepareWorldEffects(float tickDelta) {
        if (isEnabled() && scanEnabled() && mc.level != null && mc.level == stateLevel) burst.prepare(System.currentTimeMillis());
    }

    private float cameraProgress() {
        long started = cameraStartedMs;
        long age = System.currentTimeMillis() - started;
        return !isEnabled() || !scanEnabled() || started == 0 || age < 0 || age >= 650 ? 1 : age / 650f;
    }
    public float scanZoomFactor() {
        if (!scanEffects.get(OPTION_ZOOM)) return 1;
        float t = cameraProgress();
        return t >= 1 ? 1 : 1 - 0.15f * (float)Math.sin(t * Math.PI);
    }
    public float scanShakeYaw() { return scanEffects.get(OPTION_SHAKE) ? shakeAxis(19, 0.0f) : 0; }
    public float scanShakePitch() { return scanEffects.get(OPTION_SHAKE) ? shakeAxis(23, 1.7f) : 0; }
    private float shakeAxis(float frequency, float offset) {
        float t = cameraProgress();
        return t >= 1 ? 0 : (float)(Math.sin(t * Math.PI) * Math.sin(t * frequency + offset) * 1.25);
    }

    @SoundCatalog(namespace = "combatant", root = "sounds/misc", idPrefix = "kill_effect")
    private enum KillSound implements SoundKey {
        @SoundAsset(
                value = "orthodox.wav",
                gain = 4.5f,
                rolloff = 0.09f,
                referenceDistance = 10.0f,
                maxDistance = 192.0f
        )
        ORTHODOX
    }

    @EventHandler
    private void onDamagePacket(PacketEvent.Receive event) {
        if (!isEnabled() || event == null) return;
        if (!(event.getPacket() instanceof ClientboundDamageEventPacket packet)) return;
        ClientLevel level = mc.level;
        if (level == null) return;
        long generation = stateGeneration;
        long receivedAt = System.currentTimeMillis();
        // Packet callbacks are not guaranteed to originate on the client thread.
        // Never resolve world entities or mutate simulation maps from a network callback.
        if (!mc.isSameThread()) {
            mc.execute(() -> {
                if (isEnabled() && mc.level == level && stateGeneration == generation)
                    recordDamage(level, packet, receivedAt);
            });
        } else {
            recordDamage(level, packet, receivedAt);
        }
    }

    private void recordDamage(ClientLevel level, ClientboundDamageEventPacket packet, long receivedAt) {
        if (!isEnabled() || mc.level != level || mc.player == null) return;
        if (stateLevel != level) return;
        Entity damaged = level.getEntity(packet.entityId());
        if (!(damaged instanceof LivingEntity living) || living == mc.player) return;

        Entity sourceEntity = null;
        try {
            DamageSource source = packet.getSource(level);
            if (source != null) {
                sourceEntity = source.getEntity();
                if (sourceEntity == null) sourceEntity = source.getDirectEntity();
            }
        } catch (RuntimeException ignored) {
            // A missing/late source reference cannot safely be attributed to the local player.
        }
        damageCredits.put(living.getId(), new DamageCredit(sourceEntity == mc.player, receivedAt));
    }

    @Override
    public void onDisable() {
        if (mc.isSameThread()) resetState(null);
        else mc.execute(() -> { if (!isEnabled()) resetState(null); });
    }

    public void renderCollapseBeforeTransparency(RenderTarget target) {
        if (!RuntimeGate.canRunRender() || !isEnabled() || !collapseEnabled() || mc.level == null || !collapse.hasGeometry()) return;
        long frame = CombatantRenderSystem.ensureFrameContext().frameId();
        if (collapseOpaqueFrame == frame) return;
        float delta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        try {
            if (WorldOpaqueGeometryPass.render(target, renderer -> collapse.render(renderer, delta))) {
                collapseOpaqueFrame = frame;
            }
        } catch (RuntimeException failure) {
            collapseOpaqueFrame = frame;
            FailureIsolation.reportModule(this, "opaque collapse", failure);
        }
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || mc.level == null || mc.player == null) return;

        EffectFrame frame = publishedFrame;
        if ("Orthodox".equals(mode.get())) {
            renderOrthodox(renderer, frame.marks());
        }
        if (newMode() && stateLevel == mc.level) burst.render(renderer, depthRenderer, System.currentTimeMillis());
        if (collapseEnabled() && collapseOpaqueFrame != CombatantRenderSystem.ensureFrameContext().frameId()) {
            collapse.render(renderer, tickDelta);
        }
    }

    private void renderOrthodox(Renderer3D renderer, List<OrthodoxMark> marks) {
        int argb = color.getArgb();
        int r = (argb >> 16) & 255;
        int g = (argb >> 8) & 255;
        int b = argb & 255;
        int a = (argb >> 24) & 255;

        double offset = ySpeed.get() / 100.0;

        for (OrthodoxMark mark : marks) {
            Vec3 pos = mark.pos;
            renderer.line(pos.x, pos.y + offset, pos.z,
                    pos.x, pos.y + 3.0 + offset, pos.z, r, g, b, a);
            renderer.line(pos.x + 1.0, pos.y + 2.3 + offset, pos.z,
                    pos.x - 1.0, pos.y + 2.3 + offset, pos.z, r, g, b, a);
            renderer.line(pos.x + 0.5, pos.y + 1.2 + offset, pos.z,
                    pos.x - 0.5, pos.y + 0.8 + offset, pos.z, r, g, b, a);
        }
    }

    private float getKillBlurStrength(long nowMs) {
        if (killBlurStartedMs <= 0L) return 0.0f;
        long age = nowMs - killBlurStartedMs;
        if (age < 0L || age >= KILL_BLUR_DURATION_MS) return 0.0f;

        if (age < KILL_BLUR_ATTACK_MS) {
            return smoothProgress(age / (float) KILL_BLUR_ATTACK_MS);
        }

        float release = (age - KILL_BLUR_ATTACK_MS)
                / (float) Math.max(1L, KILL_BLUR_DURATION_MS - KILL_BLUR_ATTACK_MS);
        float eased = 1.0f - smoothProgress(release);
        return (float) Math.pow(Math.max(0.0f, eased), 1.25);
    }

    private record OrthodoxMark(Vec3 pos, long createdAtMs) {}

    private record DamageCredit(boolean byLocalPlayer, long recordedAtMs) {
    }

}


/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingPicker;
import combatant.client.config.SettingId;
import combatant.client.config.values.PickerMode;
import combatant.client.config.values.BooleanGroupValue;
import java.util.List;

import combatant.client.events.EventHandler;
import combatant.client.events.impl.ToastAddEvent;

import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.SetValue;
import combatant.client.compat.sodiumextra.SodiumExtraNoRenderCompat;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;

import java.util.Optional;

@ModuleInfo(
        id = "norender",
        displayName = "NoRender",
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.norender.description")
public class NoRender extends Module {
    public static final BooleanGroupValue.Member OPTION_TOTEM_OVERLAY = BooleanGroupValue.Member.of("totem_overlay", false);
    public static final BooleanGroupValue.Member OPTION_EAT_PARTICLES = BooleanGroupValue.Member.of("eat_particles", false);
    public static final BooleanGroupValue.Member OPTION_HIT_PARTICLES = BooleanGroupValue.Member.of("hit_particles", false);
    public static final BooleanGroupValue.Member OPTION_SWEEP_PARTICLES = BooleanGroupValue.Member.of("sweep_particles", false);
    public static final BooleanGroupValue.Member OPTION_FIRE_OVERLAY = BooleanGroupValue.Member.of("fire_overlay", true);
    public static final BooleanGroupValue.Member OPTION_CAMERA_SHAKE = BooleanGroupValue.Member.of("camera_shake", true);
    public static final BooleanGroupValue.Member OPTION_VIEW_BOB = BooleanGroupValue.Member.of("view_bob", true);
    public static final BooleanGroupValue.Member OPTION_BAD_EFFECTS = BooleanGroupValue.Member.of("bad_effects", false);
    public static final BooleanGroupValue.Member OPTION_BLOCK_OVERLAY = BooleanGroupValue.Member.of("block_overlay", false);
    public static final BooleanGroupValue.Member OPTION_SKY = BooleanGroupValue.Member.of("sky", false);
    public static final BooleanGroupValue.Member OPTION_SUN = BooleanGroupValue.Member.of("sun", false);
    public static final BooleanGroupValue.Member OPTION_MOON = BooleanGroupValue.Member.of("moon", false);
    public static final BooleanGroupValue.Member OPTION_STARS = BooleanGroupValue.Member.of("stars", false);
    public static final BooleanGroupValue.Member OPTION_WEATHER = BooleanGroupValue.Member.of("weather", false);
    public static final BooleanGroupValue.Member OPTION_ITEM_FRAMES = BooleanGroupValue.Member.of("item_frames", false);
    public static final BooleanGroupValue.Member OPTION_ARMOR_STANDS = BooleanGroupValue.Member.of("armor_stands", false);
    public static final BooleanGroupValue.Member OPTION_PAINTINGS = BooleanGroupValue.Member.of("paintings", false);
    public static final BooleanGroupValue.Member OPTION_MOVING_PISTONS = BooleanGroupValue.Member.of("moving_pistons", false);
    public static final BooleanGroupValue.Member OPTION_BEACON_BEAMS = BooleanGroupValue.Member.of("beacon_beams", false);
    public static final BooleanGroupValue.Member OPTION_ENCHANTING_TABLE_BOOK = BooleanGroupValue.Member.of("enchanting_table_book", false);
    public static final BooleanGroupValue.Member OPTION_ITEM_FRAME_NAME_TAGS = BooleanGroupValue.Member.of("item_frame_name_tags", false);
    public static final BooleanGroupValue.Member OPTION_PLAYER_NAME_TAGS = BooleanGroupValue.Member.of("player_name_tags", false);
    public static final BooleanGroupValue.Member OPTION_ALL_PARTICLES = BooleanGroupValue.Member.of("all_particles", false);
    public static final BooleanGroupValue.Member OPTION_RAIN_SPLASH_PARTICLES = BooleanGroupValue.Member.of("rain_splash_particles", false);
    public static final BooleanGroupValue.Member OPTION_BLOCK_BREAK_PARTICLES = BooleanGroupValue.Member.of("block_break_particles", false);
    public static final BooleanGroupValue.Member OPTION_BLOCK_BREAKING_PARTICLES = BooleanGroupValue.Member.of("block_breaking_particles", false);

    private static final String SETTING_TOGGLES = "toggles";
    private static final String SETTING_WORLD_TOGGLES = "world_toggles";
    private static final String SETTING_ENTITY_TOGGLES = "entity_toggles";
    private static final String SETTING_PARTICLE_TOGGLES = "particle_toggles";
    private static final String SETTING_PARTICLE_CLASSES = "particle_classes";
    private static final String SETTING_VIEW_OBSTRUCTION_FADE_LIVING_ENTITIES = "view_obstruction_fade_living_entities";
    private static final String SETTING_VIEW_OBSTRUCTION_FADE_STRENGTH = "view_obstruction_fade_strength";
    private static final String SETTING_FIRE_ONLY_IF_RESISTANT = "fire_only_if_resistant";
    private static final String SETTING_HIDE_SCOREBOARD = "hide_scoreboard";
    private static final BooleanGroupValue.Member KEY_VIEW_OBSTRUCTION_FADE = BooleanGroupValue.Member.of("view_obstruction_fade", false);
    private static final BooleanGroupValue.Member KEY_SCREEN_DARKENING = BooleanGroupValue.Member.of("screen_darkening", false);
    private static final BooleanGroupValue.Member KEY_TOAST_HINTS = BooleanGroupValue.Member.of("toast_hints", false);
    private static final double VIEW_OBSTRUCTION_FADE_DISTANCE = 0.82;
    private static final double VIEW_OBSTRUCTION_BOX_EXPAND_XZ = 0.18;
    private static final double VIEW_OBSTRUCTION_BOX_EXPAND_Y = 0.28;
    private static final float VIEW_OBSTRUCTION_MIN_ALPHA_WEAK = 0.72f;
    private static final float VIEW_OBSTRUCTION_MIN_ALPHA_STRONG = 0.22f;
    @SettingId(SETTING_TOGGLES) private final BooleanGroupValue toggles = new BooleanGroupValue("norender_toggles", List.of(OPTION_TOTEM_OVERLAY, OPTION_EAT_PARTICLES, OPTION_HIT_PARTICLES, OPTION_SWEEP_PARTICLES, OPTION_FIRE_OVERLAY, OPTION_CAMERA_SHAKE, OPTION_VIEW_BOB, OPTION_BAD_EFFECTS, OPTION_BLOCK_OVERLAY, KEY_SCREEN_DARKENING, KEY_TOAST_HINTS, KEY_VIEW_OBSTRUCTION_FADE));
    @SettingId(SETTING_WORLD_TOGGLES) private final BooleanGroupValue worldToggles = new BooleanGroupValue("norender_world_toggles", List.of(OPTION_SKY, OPTION_SUN, OPTION_MOON, OPTION_STARS, OPTION_WEATHER));
    @SettingId(SETTING_ENTITY_TOGGLES) private final BooleanGroupValue entityToggles = new BooleanGroupValue("norender_entity_toggles", List.of(OPTION_ITEM_FRAMES, OPTION_ARMOR_STANDS, OPTION_PAINTINGS, OPTION_MOVING_PISTONS, OPTION_BEACON_BEAMS, OPTION_ENCHANTING_TABLE_BOOK, OPTION_ITEM_FRAME_NAME_TAGS, OPTION_PLAYER_NAME_TAGS));
    @SettingId(SETTING_PARTICLE_TOGGLES) private final BooleanGroupValue particleToggles = new BooleanGroupValue("norender_particle_toggles", List.of(OPTION_ALL_PARTICLES, OPTION_RAIN_SPLASH_PARTICLES, OPTION_BLOCK_BREAK_PARTICLES, OPTION_BLOCK_BREAKING_PARTICLES));
    @SettingId(SETTING_PARTICLE_CLASSES) @SettingPicker(PickerMode.PARTICLES) private final SetValue particleClasses = new SetValue("norender_particle_classes");

    @SettingId(SETTING_VIEW_OBSTRUCTION_FADE_LIVING_ENTITIES) private final BooleanValue viewObstructionFadeLivingEntities =
            new BooleanValue("norender_view_obstruction_fade_living_entities", true).visibleWhen(this::viewObstructionFadeEnabled);
    @SettingId(SETTING_VIEW_OBSTRUCTION_FADE_STRENGTH) private final NumberValue<Integer> viewObstructionFadeStrength =
            new NumberValue<Integer>("norender_view_obstruction_fade_strength", 55, 0, 100).visibleWhen(this::viewObstructionFadeEnabled);
    @SettingId(SETTING_FIRE_ONLY_IF_RESISTANT) private final BooleanValue fireOnlyIfResistant =
            new BooleanValue("fire_only_if_resistant", false);
    @SettingId(SETTING_HIDE_SCOREBOARD) private final BooleanValue hideScoreboard =
            new BooleanValue("hide_scoreboard", false);

    public static boolean shouldFadeSoftBlock(BlockState state) {
        return false;
    }

    private static double combatant$squaredDistanceToBox(Vec3 point, AABB box) {
        double nearestX = Math.clamp(point.x, box.minX, box.maxX);
        double nearestY = Math.clamp(point.y, box.minY, box.maxY);
        double nearestZ = Math.clamp(point.z, box.minZ, box.maxZ);
        double dx = point.x - nearestX;
        double dy = point.y - nearestY;
        double dz = point.z - nearestZ;
        return dx * dx + dy * dy + dz * dz;
    }

    public boolean off(BooleanGroupValue.Member option) {
        if (!isEnabled()) return false;
        return toggles.get(option);
    }

    public boolean offWorld(BooleanGroupValue.Member option) {
        return isEnabled() && worldToggles.get(option);
    }

    public boolean offEntity(BooleanGroupValue.Member option) {
        return isEnabled() && entityToggles.get(option);
    }

    public boolean offParticle(BooleanGroupValue.Member option) {
        return isEnabled() && particleToggles.get(option);
    }

    public boolean shouldHideParticle(Particle particle) {
        if (!isEnabled() || particle == null) return false;
        if (particleToggles.get(OPTION_ALL_PARTICLES)) return true;

        java.util.Set<String> selected = particleClasses.get();
        if (selected == null || selected.isEmpty()) return false;

        Class<?> current = particle.getClass();
        while (current != null && Particle.class.isAssignableFrom(current)) {
            if (selected.contains(current.getName())) return true;
            if (current == Particle.class) break;
            current = current.getSuperclass();
        }
        return false;
    }

    private void syncSodiumExtraNoRenderOwnership() {
        SodiumExtraNoRenderCompat.syncMigratedOptions(worldToggles, entityToggles, particleToggles);
    }

    @Override
    public void onEnable() {
        syncSodiumExtraNoRenderOwnership();
    }

    @Override
    public void onTick() {
        // Combatant is authoritative while NoRender is enabled. Keep overlapping
        // Sodium Extra render switches mirrored from the module tick so its hooks
        // cannot override Combatant in the opposite direction.
        syncSodiumExtraNoRenderOwnership();
    }

    @Override
    public void onDisable() {
        SodiumExtraNoRenderCompat.releaseMigratedOptions();
    }

    public boolean fireOnlyWhenResistant() {
        return fireOnlyIfResistant.get();
    }

    public boolean hideScoreboard() {
        return isEnabled() && hideScoreboard.get();
    }

    public boolean hideScoreboardRaw() {
        return hideScoreboard.get();
    }

    public void setHideScoreboardRaw(boolean value) {
        if (hideScoreboard.get() == value) {
            return;
        }
        hideScoreboard.set(value);
        saveConfig();
    }

    public boolean viewObstructionFadeEnabled() {
        return isEnabled() && toggles.get(KEY_VIEW_OBSTRUCTION_FADE);
    }

    public boolean screenDarkeningDisabled() {
        return isEnabled() && toggles.get(KEY_SCREEN_DARKENING);
    }

    @EventHandler
    private void onToastAdd(ToastAddEvent event) {
        if (hideToastHints()) event.cancel();
    }

    public boolean hideToastHints() {
        return isEnabled() && toggles.get(KEY_TOAST_HINTS);
    }

    public boolean blockOverlayDisabled() {
        return isEnabled() && toggles.get(OPTION_BLOCK_OVERLAY);
    }

    public boolean fadeAdditionalLivingEntities() {
        return viewObstructionFadeEnabled() && viewObstructionFadeLivingEntities.get();
    }

    public boolean fadeSoftBlocks() {
        return false;
    }

    public boolean shouldFadeEntity(Entity entity) {
        Minecraft client = Minecraft.getInstance();
        if (!viewObstructionFadeEnabled() || !(entity instanceof LivingEntity living) || client.player == null) {
            return false;
        }
        if (entity == client.player || living.isInvisible()) {
            return false;
        }
        if (entity instanceof Player) {
            return true;
        }
        return fadeAdditionalLivingEntities();
    }

    public float getEntityFadeAlpha(Entity entity) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer == null || client.gameRenderer.mainCamera() == null) {
            return 1.0f;
        }
        Camera camera = client.gameRenderer.mainCamera();
        Vec3 cameraPos = camera.position();
        AABB box = entity.getBoundingBox().inflate(VIEW_OBSTRUCTION_BOX_EXPAND_XZ, VIEW_OBSTRUCTION_BOX_EXPAND_Y, VIEW_OBSTRUCTION_BOX_EXPAND_XZ);
        double obstructionDistance = Math.sqrt(combatant$squaredDistanceToBox(cameraPos, box));

        Vec3 rayEnd = cameraPos.add(Vec3.directionFromRotation(camera.xRot(), camera.yRot()).scale(VIEW_OBSTRUCTION_FADE_DISTANCE));
        Optional<Vec3> hit = box.clip(cameraPos, rayEnd);
        if (hit.isPresent()) {
            obstructionDistance = Math.min(obstructionDistance, cameraPos.distanceTo(hit.get()));
        }

        if (box.contains(cameraPos)) {
            obstructionDistance = 0.0;
        }

        if (obstructionDistance >= VIEW_OBSTRUCTION_FADE_DISTANCE) {
            return 1.0f;
        }
        float t = Math.clamp((float) (obstructionDistance / VIEW_OBSTRUCTION_FADE_DISTANCE), 0.0f, 1.0f);
        t = t * t * (3.0f - 2.0f * t);
        return Mth.lerp(t, getViewObstructionMinAlpha(), 1.0f);
    }

    private float getViewObstructionMinAlpha() {
        float strength = Math.clamp(viewObstructionFadeStrength.get(), 0, 100) / 100.0f;
        return Mth.lerp(strength, VIEW_OBSTRUCTION_MIN_ALPHA_WEAK, VIEW_OBSTRUCTION_MIN_ALPHA_STRONG);
    }
}

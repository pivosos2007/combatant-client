/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.relations.CategoryService;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.effects.vapor.VaporMotion;
import combatant.client.render.effects.shockwave.WorldGlassVapor;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;

@ModuleInfo(id = "glassvapor", displayName = "GlassVapor", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.glassvapor.description")
public final class GlassVapor extends Module implements WorldRenderContributions.PostEffects {
    private final BooleanGroupValue targets = group("targets", "targets", List.of(BooleanGroupValue.Member.of("self", true), BooleanGroupValue.Member.of("others", true)))
            .legacyKeysById(Map.of("self", "self", "others", "others"));
    private final BooleanGroupValue relations = visibleWhen(group("relations", "relations", List.of(BooleanGroupValue.Member.of("friends", true), BooleanGroupValue.Member.of("enemies", true), BooleanGroupValue.Member.of("neutral", true), BooleanGroupValue.Member.of("staff", true)))
            .legacyKeysById(Map.of("friends", "friends", "enemies", "enemies", "neutral", "neutral", "staff", "staff")), () -> targets.get("others"));
    private final BooleanValue hideFirstPerson = visibleWhen(bool("hide_first_person", false), () -> targets.get("self"));
    private final NumberValue<Integer> distance = num("distance", 48, 8, 96);
    private final NumberValue<Integer> players = num("players", 8, 1, 8);
    private final NumberValue<Integer> budget = num("budget", 128, 16, WorldGlassVapor.MAX_DROPS);
    private final NumberValue<Integer> density = num("density", 5, 1, 12);
    private final NumberValue<Integer> spawnRate = num("spawn_rate", 14, 4, 30);
    private final NumberValue<Float> size = num("size", 0.30f, 0.15f, 0.55f);
    private final NumberValue<Float> height = num("rise_height", 1.6f, 0.6f, 3.0f);
    private final NumberValue<Integer> lifetime = num("lifetime", 1600, 900, 3000);
    private final NumberValue<Float> drift = num("drift", 1.0f, 0.0f, 2.0f);
    private final BooleanValue depthTest = bool("depth_test", true);
    private final NumberValue<Float> distortion = num("distortion", 1.0f, 0.0f, 3.0f);
    private final NumberValue<Float> ripple = num("ripple", 1.0f, 0.0f, 3.0f);
    private final NumberValue<Float> rim = num("rim", 0.7f, 0.0f, 1.5f);
    private final NumberValue<Float> chroma = num("chroma", 0.35f, 0.0f, 1.0f);
    private final NumberValue<Float> reflection = num("reflection", 0.0f, 0.0f, 1.0f);
    private final NumberValue<Integer> opacity = num("opacity", 100, 0, 100);
    private final NumberValue<Integer> tint = num("tint", 45, 0, 100);
    private final ModeValue colorMode = mode("color_mode", "Theme", "Theme", "Static", "Rainbow", "LightRainbow", "Sky", "Fade", "DoubleColor", "Analogous", "Relations");
    private final RGBAColorValue primary = visibleWhen(color("color", "#FFFFFFFF"), () -> !"Relations".equals(colorMode.get()) && !"Theme".equals(colorMode.get()));
    private final RGBAColorValue secondary = visibleWhen(color("color_2", "#FFFFFFFF"), () -> AnimatedRenderColors.usesSecondary(animatedMode()));
    private final NumberValue<Integer> colorSpeed = visibleWhen(num("color_speed", 18, 2, 54), () -> AnimatedRenderColors.animated(animatedMode()) && !"Relations".equals(colorMode.get()));
    private final NumberValue<Integer> colorPhase = visibleWhen(num("color_phase", 0, 0, 360), () -> AnimatedRenderColors.animated(animatedMode()) && !"Relations".equals(colorMode.get()));

    private final Minecraft mc = Minecraft.getInstance();
    private final SplittableRandom random = new SplittableRandom();
    private final Map<UUID, Track> tracks = new HashMap<>();
    private final List<Player> selected = new ArrayList<>();
    private final List<Drop> drops = new ArrayList<>();
    private final List<WorldGlassVapor.Blob> visible = new ArrayList<>();
    private ClientLevel level;
    private int sequence;

    @Override public void onEnable() { reset(); level = mc.level; }
    @Override public void onDisable() { reset(); level = null; }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) { reset(); level = null; }

    private void reset() {
        tracks.clear(); selected.clear(); drops.clear(); visible.clear(); sequence = 0;
        WorldGlassVapor.clear();
    }

    private boolean syncLevel() {
        if (level != mc.level) { reset(); level = mc.level; }
        return level != null && mc.player != null;
    }

    private boolean allows(Player player) {
        if (player == mc.player) return targets.get("self");
        if (!targets.get("others")) return false;
        return switch (CategoryService.get(player)) {
            case FRIEND, BEDWARS_SELF -> relations.get("friends");
            case ENEMY, BEDWARS_ENEMY -> relations.get("enemies");
            case STAFF -> relations.get("staff");
            case DEFAULT -> relations.get("neutral");
        };
    }

    @Override public void onTick() {
        if (!isEnabled() || !syncLevel()) return;
        double now = now();
        drops.removeIf(d -> now >= d.start + d.burst + d.rise);
        selected.clear();
        double rangeSq = (double) distance.get() * distance.get();
        Vec3 origin = mc.player.position();
        for (Player player : level.players()) {
            if (player.isAlive() && allows(player) && player.position().distanceToSqr(origin) <= rangeSq) selected.add(player);
        }
        selected.sort(Comparator.comparingDouble(player -> player.position().distanceToSqr(origin)));
        if (selected.size() > players.get()) selected.subList(players.get(), selected.size()).clear();
        tracks.values().forEach(track -> track.active = false);
        for (Player player : selected) {
            Track track = tracks.computeIfAbsent(player.getUUID(), id -> new Track());
            track.active = true;
            track.player = player;
            Vec3 position = player.position();
            boolean grounded = player.onGround();
            if (!finite(position) || track.last == null || !track.grounded || !grounded || now - track.time > 250
                    || position.distanceToSqr(track.last) > 16) {
                track.emitter.reset();
            } else {
                Vec3 from = track.last;
                double dx = position.x - from.x, dz = position.z - from.z;
                double length = Math.hypot(dx, dz);
                track.emitter.advance(length, track.time, now, 1.5 / density.get(), 1000.0 / spawnRate.get(),
                        (fraction, time) -> spawn(player.getUUID(), from.lerp(position, fraction), time));
            }
            track.last = finite(position) ? position : null;
            track.time = now;
            track.grounded = grounded;
        }
        tracks.values().removeIf(track -> !track.active);
        drops.removeIf(d -> !tracks.containsKey(d.owner));
        while (drops.size() > budget.get()) drops.removeFirst();
    }

    private void spawn(UUID owner, Vec3 position, double time) {
        int count = 0;
        int oldest = -1;
        for (int i = 0; i < drops.size(); i++) {
            if (drops.get(i).owner.equals(owner)) { if (oldest < 0) oldest = i; count++; }
        }
        if (count >= 48) drops.remove(oldest);
        while (drops.size() >= budget.get()) drops.removeFirst();
        Vec3 center = position.add((random.nextDouble() - 0.5) * 0.9, 0.02, (random.nextDouble() - 0.5) * 0.9);
        drops.add(new Drop(owner, center, time + 40 + random.nextDouble() * 160,
                320 * variation(0.8f, 0.4f), lifetime.get() * variation(0.85f, 0.30f),
                size.get() * variation(0.75f, 0.5f), variation(0.85f, 0.35f),
                variation(0.10f, 0.12f), variation(1.6f, 1.8f), (float) (random.nextDouble() * Math.PI * 2),
                sequence++ % 12 * 30));
    }

    @Override public void prepareWorldEffects(float tickDelta) {
        if (!isEnabled() || !syncLevel() || drops.isEmpty() || RenderState.cameraPos == null || opacity.get() == 0) return;
        double now = now();
        visible.clear();
        float range = distance.get();
        for (int i = drops.size() - 1; i >= 0 && visible.size() < budget.get(); i--) {
            Drop d = drops.get(i);
            Track track = tracks.get(d.owner);
            if (track == null || !allows(track.player) || (track.player == mc.player && hideFirstPerson.get()
                    && mc.options.getCameraType().isFirstPerson())) continue;
            double distSq = d.center.distanceToSqr(RenderState.cameraPos);
            if (distSq > range * range) continue;
            float age = (float) (now - d.start);
            VaporMotion.Shape shape = VaporMotion.shape(age, d.burst, d.rise, d.radius, height.get() * d.riseMultiplier);
            if (shape.envelope() <= 0.01f || shape.horizontal() <= 0.01f) continue;
            float swing = d.wobble * shape.drift() * drift.get();
            double phase = age * 0.001 * d.frequency + d.phase;
            Vec3 center = d.center.add(Math.sin(phase) * swing, shape.lift(), Math.cos(phase * 0.83 + d.phase) * swing);
            float fade = 1 - VaporMotion.smooth(((float) Math.sqrt(distSq) / range - 0.8f) / 0.2f);
            int argb = "Relations".equals(colorMode.get()) ? CategoryService.getColor(track.player)
                    : AnimatedRenderColors.resolve(animatedMode(), colorSpeed.get(), colorPhase.get() + d.colorIndex,
                    primary.getArgb(), secondary.getArgb(), true);
            visible.add(new WorldGlassVapor.Blob(center, shape.horizontal() * 1.85f, shape.vertical() * 1.85f,
                    shape.envelope() * fade, argb, d.phase));
        }
        WorldGlassVapor.submit(visible, new WorldGlassVapor.Material(depthTest.get(), distortion.get(), ripple.get(),
                rim.get(), chroma.get(), reflection.get(), opacity.get() / 100.0f, tint.get() / 100.0f));
    }

    private AnimatedRenderColors.Mode animatedMode() {
        return switch (colorMode.get()) {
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

    private float variation(float base, float span) { return base + (float) random.nextDouble() * span; }
    private static double now() { return System.nanoTime() * 1e-6; }
    private static boolean finite(Vec3 pos) { return Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z); }

    private static final class Track {
        private final VaporMotion.Emitter emitter = new VaporMotion.Emitter();
        private Player player;
        private Vec3 last;
        private double time;
        private boolean active, grounded;
    }

    private record Drop(UUID owner, Vec3 center, double start, float burst, float rise, float radius,
                        float riseMultiplier, float wobble, float frequency, float phase, int colorIndex) {}
}

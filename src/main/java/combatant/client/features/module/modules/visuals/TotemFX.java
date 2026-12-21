/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import java.util.List;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.AttackEntityEvent;
import combatant.client.events.impl.TotemActivationEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.relations.CategoryService;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.effects.burst.BurstColors;
import combatant.client.render.effects.burst.EnergyBurst;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.render.engine.renderer.Renderer3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@ModuleInfo(id = "totemfx", displayName = "TotemFX", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.totemfx.description")
public class TotemFX extends Module implements WorldRenderContributions.PostEffects, WorldRenderContributions.Contributor {
    private static final BooleanGroupValue.Member OPTION_SELF = BooleanGroupValue.Member.of("self", true);
    private static final BooleanGroupValue.Member OPTION_ATTACKED = BooleanGroupValue.Member.of("attacked", true);
    private static final long ATTACK_ATTRIBUTION_WINDOW_MS = 1_250L;
    private static final long ATTACK_HISTORY_RETENTION_MS = 2_500L;
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("triggers") private final BooleanGroupValue triggers = new BooleanGroupValue("triggers", List.of(OPTION_SELF, OPTION_ATTACKED))
            .legacyKey(OPTION_SELF, "totemFxSelfPop")
            .legacyKey(OPTION_ATTACKED, "totemFxAttackedPop");
    @SettingId("burst_scale") private final NumberValue<Float> burstScale = new NumberValue<Float>("totemFxBurstScale", 1.0f, 0.45f, 2.5f);
    @SettingId("duration") private final NumberValue<Integer> durationMs = new NumberValue<Integer>("totemFxDuration", 1100, 200, 5000);
    @SettingId("density") private final NumberValue<Float> density = new NumberValue<Float>("totemFxDensity", 1.0f, 0.45f, 2.0f);
    @SettingId("depth_test") private final BooleanValue depthTest = new BooleanValue("totemFxDepthTest", true);
    @SettingId private final NumberValue<Float> refraction = new NumberValue<Float>("burst_refraction", 0.65f, 0.0f, 2.0f);
    @SettingId private final NumberValue<Float> radius = new NumberValue<Float>("burst_radius", 5.0f, 2.0f, 12.0f);
    @SettingId private final BooleanValue spikes = new BooleanValue("burst_spikes", false);
    @SettingId private final ModeValue colorMode = new ModeValue("color_mode", "Theme", "Theme", "Static", "Rainbow", "LightRainbow", "Sky", "Fade", "DoubleColor", "Analogous", "Relations");
    @SettingId private final RGBAColorValue primary = new RGBAColorValue("color", "#FFFFFFFF").visibleWhen(() -> !"Theme".equals(colorMode.get()) && !"Relations".equals(colorMode.get()));
    @SettingId private final RGBAColorValue secondary = new RGBAColorValue("color_2", "#FFFFFFFF").visibleWhen(() -> AnimatedRenderColors.usesSecondary(BurstColors.mode(colorMode.get())));
    @SettingId private final NumberValue<Integer> colorSpeed = new NumberValue<Integer>("color_speed", 18, 2, 54).visibleWhen(() -> !"Relations".equals(colorMode.get()) && AnimatedRenderColors.animated(BurstColors.mode(colorMode.get())));
    private final EnergyBurst burst = new EnergyBurst();
    private final Map<UUID, Long> recentLocalAttacks = new HashMap<>();
    private volatile ClientLevel stateLevel;

    @Override public void onEnable() { reset(mc.level); }
    @Override public void onDisable() { reset(null); }
    @EventHandler private void onWorldChange(WorldChangeEvent event) {
        if (mc.isSameThread()) reset(mc.level);
        else mc.execute(() -> reset(mc.level));
    }
    private void reset(ClientLevel level) {
        recentLocalAttacks.clear(); burst.clear(); stateLevel = level;
    }
    private boolean syncLevel() {
        if (stateLevel != mc.level) reset(mc.level);
        return stateLevel != null && mc.player != null;
    }

    @EventHandler private void onAttackEntity(AttackEntityEvent event) {
        if (!isEnabled() || event == null || event.getPlayer() != mc.player || !syncLevel()) return;
        if (!(event.getTarget() instanceof Player player) || player == mc.player) return;
        long now = System.currentTimeMillis();
        recentLocalAttacks.put(player.getUUID(), now);
        pruneAttackHistory(now);
    }
    @EventHandler private void onTotemActivation(TotemActivationEvent event) {
        if (event.isLocal()) onTotemPop(); else onOpponentTotemPop(event.getPlayer());
    }
    public void onTotemPop() { onLocalTotemPop(); }
    public void onLocalTotemPop() {
        if (!isEnabled() || !triggers.get(OPTION_SELF) || !syncLevel()) return;
        spawnBurst(mc.player, true, System.currentTimeMillis());
    }
    public void onOpponentTotemPop(Player player) {
        if (!isEnabled() || !triggers.get(OPTION_ATTACKED) || !syncLevel() || player == null || player == mc.player) return;
        long now = System.currentTimeMillis();
        Long attackedAt = recentLocalAttacks.remove(player.getUUID());
        if (attackedAt == null || now - attackedAt < 0 || now - attackedAt > ATTACK_ATTRIBUTION_WINDOW_MS) {
            pruneAttackHistory(now); return;
        }
        spawnBurst(player, false, now);
        pruneAttackHistory(now);
    }
    private void spawnBurst(Player player, boolean self, long now) {
        String mode = colorMode.get();
        int c0 = "Relations".equals(mode) ? CategoryService.getColor(player)
                : BurstColors.resolve(mode, colorSpeed.get(), 0, primary.getArgb(), secondary.getArgb());
        int c1 = "Relations".equals(mode) ? AnimatedRenderColors.mixArgb(c0, 0xFFFFFFFF, 0.35f)
                : BurstColors.resolve(mode, colorSpeed.get(), 180, primary.getArgb(), secondary.getArgb());
        float scale = burstScale.get() * (self ? 0.9f : 1.0f);
        long seed = now ^ player.getUUID().getMostSignificantBits() ^ player.getUUID().getLeastSignificantBits();
        burst.spawn(player.position().add(0, player.getBbHeight() * 0.52, 0), now, seed,
                new EnergyBurst.Style(radius.get()*scale, durationMs.get(), scale,
                        Math.round((self ? 34 : 46)*density.get()), c0, c1, depthTest.get(), refraction.get(),
                        self && spikes.get(), false, true));
    }
    @Override public void onTick() {
        if (!isEnabled() || !syncLevel()) return;
        long now = System.currentTimeMillis();
        burst.tick(now); pruneAttackHistory(now);
    }
    @Override public void prepareWorldEffects(float tickDelta) {
        if (isEnabled() && stateLevel == mc.level && mc.level != null) burst.prepare(System.currentTimeMillis());
    }
    @Override public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (isEnabled() && stateLevel == mc.level && mc.level != null) burst.render(renderer, depthRenderer, System.currentTimeMillis());
    }
    private void pruneAttackHistory(long now) {
        recentLocalAttacks.values().removeIf(time -> now - time < 0 || now - time > ATTACK_HISTORY_RETENTION_MS);
    }
}

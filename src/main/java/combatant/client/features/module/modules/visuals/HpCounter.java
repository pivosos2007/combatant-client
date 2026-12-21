/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import java.util.List;
import combatant.client.config.values.BooleanGroupValue;

import combatant.client.render.engine.text.TextRole;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import combatant.client.render.engine.text.WorldTextRenderer;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.engine.world.WorldBillboardRenderer;
import combatant.client.render.engine.world.WorldUiPresentationService;
import combatant.client.util.player.PlayerHealthResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;

import java.util.LinkedHashMap;
import java.util.Map;

@ModuleInfo(id = "hpcounter", displayName = "HpCounter", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.ESP, description = "module.hpcounter.description")
public final class HpCounter extends Module implements WorldRenderContributions.Billboard {
    private static final BooleanGroupValue.Member OPTION_DAMAGE = BooleanGroupValue.Member.of("damage", true);
    private static final BooleanGroupValue.Member OPTION_HEAL = BooleanGroupValue.Member.of("heal", true);
    private static final BooleanGroupValue.Member OPTION_VISIBLE_ONLY = BooleanGroupValue.Member.of("visible_only", true);
    private static final int DAMAGE_RGB = 0xFF5A6E;
    private static final int HEAL_RGB = 0x70E39B;
    private static final double BASE_FONT_SIZE = 10.0;
    private static final WorldUiPresentationService.Policy WORLD_PRESENTATION_POLICY =
            WorldUiPresentationService.Policy.defaults();

    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("filters") private final BooleanGroupValue filters = new BooleanGroupValue("hpCounterFilters", filterDefaults());
    @SettingId("max_distance") private final NumberValue<Integer> maxDistance = new NumberValue<Integer>("hpCounterMaxDistance", 64, 4, 128);
    private final HpCounterState state = new HpCounterState();
    private ClientLevel level;
    private LocalPlayer observer;

    private static List<BooleanGroupValue.Member> filterDefaults() {
        return List.of(OPTION_DAMAGE, OPTION_HEAL, OPTION_VISIBLE_ONLY);
    }

    @Override
    public void onEnable() {
        reset();
    }

    @Override
    public void onDisable() {
        reset();
    }

    @Override
    public void onTick() {
        if (!isEnabled() || !syncContext()) return;
        long now = System.nanoTime();
        state.prune(now);
        state.beginTick();
        double rangeSq = (double) maxDistance.get() * maxDistance.get();
        Objective tabObjective = level.getScoreboard().getDisplayObjective(DisplaySlot.LIST);
        for (Player player : level.players()) {
            if (player == observer || player.isRemoved() || player.isSpectator()
                    || observer.distanceToSqr(player) > rangeSq) continue;
            PlayerHealthResolver.HealthSnapshot health = PlayerHealthResolver.resolve(player);
            float value = HpCounterState.observedHealth(health.totalHealth(), health.absorption(), health.fromTabList());
            float delta = state.observe(player.getId(), player, value,
                    health.fromTabList() ? tabObjective : null, player.isDeadOrDying());
            if (delta == 0.0f || !filters.get(delta > 0.0f ? OPTION_HEAL : OPTION_DAMAGE)) continue;
            if (filters.get(OPTION_VISIBLE_ONLY) && (player.isInvisible() || !observer.hasLineOfSight(player))) continue;
            Vec3 pos = player.position();
            state.spawn(pos.x, pos.y + player.getBbHeight() * 0.55, pos.z, delta, now);
        }
        state.endTick();
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || renderer == null || !syncContext()) return;
        long now = System.nanoTime();
        state.prune(now);
        if (state.isEmpty()) return;

        Vec3 camera = mc.gameRenderer.mainCamera().position();
        WorldBillboardRenderer.Basis basis = WorldBillboardRenderer.currentBasis();
        double rangeSq = (double) maxDistance.get() * maxDistance.get();
        TextRenderer font = BuiltinFontCatalog.INTER_BOLD.renderer(TextRole.NUMERIC, TextRenderer.get());
        if (font.isBuilding()) return;

        for (HpCounterState.FloatingNumber number : state.numbers()) {
            if (!filters.get(number.heal() ? OPTION_HEAL : OPTION_DAMAGE)) continue;
            double progress = HpCounterState.progress(now - number.createdAt());
            double alpha = HpCounterState.opacity(progress);
            if (alpha <= 1.0 / 255.0) continue;
            Vec3 anchor = new Vec3(number.x(), number.y() + HpCounterState.rise(progress), number.z());
            double distanceSq = camera.distanceToSqr(anchor);
            if (distanceSq > rangeSq) continue;

            double worldScale = WorldUiPresentationService.resolveWorldScale(
                    WORLD_PRESENTATION_POLICY.physicalWorldUnitsPerPixel(), Math.sqrt(distanceSq),
                    WORLD_PRESENTATION_POLICY.referenceDistance(), WORLD_PRESENTATION_POLICY.maximumCompensation(),
                    1.0, true, 0.25);
            double textScale = TextSizing.scaleForSize(BASE_FONT_SIZE * (0.88 + 0.12 * alpha));
            WorldTextRenderer.Metrics metrics = WorldTextRenderer.measure(font, number.text(), textScale, false);
            if (metrics.width() <= 0.0 || metrics.height() <= 0.0) continue;
            int argb = 0xFF000000 | (number.heal() ? HEAL_RGB : DAMAGE_RGB);
            WorldBillboardRenderer.text(renderer, basis, font, number.text(), anchor,
                    -metrics.width() * 0.5, -metrics.height() * 0.5,
                    textScale, worldScale, argb, (float) alpha, true);
        }
    }

    private boolean syncContext() {
        if (level != mc.level || observer != mc.player) {
            reset();
            level = mc.level;
            observer = mc.player;
        }
        return level != null && observer != null;
    }

    private void reset() {
        state.clear();
        level = null;
        observer = null;
    }
}

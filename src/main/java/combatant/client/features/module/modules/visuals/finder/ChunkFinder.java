/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals.finder;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.CommonSetting;

import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * One module for every "this chunk looks inhabited" finder. Each finder has its own enable toggle
 * and its own settings, which are only visible while that toggle is on:
 * <ul>
 *     <li><b>Sus</b>: growth that needs a loaded chunk and hidden amethyst ({@link SusChunkScanner}).</li>
 *     <li><b>OG</b>: blocks worldgen never produces ({@link OgChunkScanner}).</li>
 *     <li><b>Prime</b>: new light or redstone below Y=0 from server updates ({@link PrimeChunkTracker}).</li>
 *     <li><b>Spawner</b>: spawner ESP with labels and the activation ring ({@link SpawnerTracker}).</li>
 * </ul>
 * Scanning and marker drawing are shared through {@link ChunkMarkers}; the render mode (box, glow
 * or shader surface) applies to every finder.
 */
@ModuleInfo(
        id = "chunkfinder",
        displayName = "ChunkFinder",
        aliases = {
                "SusChunkFinder", "GrowthFinder", "OPChunkFinder",
                "OGChunkFinder", "OldChunkFinder",
                "PrimeChunkFinder", "DeepslateFinder", "LightChangeFinder",
                "SpawnerFinder", "SpawnerESP", "SpawnerNotifier", "SpawnerNametags"},
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.ESP,
        description = "module.chunkfinder.description")
@HudPlacement(HudAnchor.BEFORE_MISC_OVERLAYS)
public final class ChunkFinder extends ShaderBoxModule implements WorldRenderContributions.Contributor, HudRenderContributions.Contributor, HudRenderContributions.Foreground {
    @CommonSetting("finder.scan_radius")


    @SettingId private final NumberValue<Integer> scanRadius = new NumberValue<Integer>("scan_radius", ChunkMarkers.MAX_SCAN_RADIUS, 2, ChunkMarkers.MAX_SCAN_RADIUS);
    @CommonSetting("finder.marker_y") @SettingId private final NumberValue<Integer> markerY = new NumberValue<Integer>("marker_y", 63, -64, 320);
    @CommonSetting("finder.tracers") @SettingId private final BooleanValue tracers = new BooleanValue("tracers", true);
    @CommonSetting("finder.beams") // A plate at one height is easy to miss from above or below; a beam is visible anywhere.
    @SettingId private final BooleanValue beams = new BooleanValue("beams", false);
    @CommonSetting("finder.chat_alerts") @SettingId private final BooleanValue chatAlerts = new BooleanValue("chat_alerts", true);
    @CommonSetting("finder.sound_alerts") @SettingId private final BooleanValue soundAlerts = new BooleanValue("sound_alerts", false);


    @SettingId private final BooleanValue susEnabled = new BooleanValue("sus_enabled", true);
    @SettingId private final NumberValue<Integer> susSensitivity =
            new NumberValue<Integer>("sus_sensitivity", 5, 1, 10).visibleWhen(susEnabled::get);
    @SettingId private final BooleanGroupValue susSignals =
            new BooleanGroupValue("sus_signals", SusChunkScanner.defaultSignals()).visibleWhen(susEnabled::get);
    @SettingId private final NumberValue<Integer> susMinMarkerDistance =
            new NumberValue<Integer>("sus_min_marker_distance", 4, 0, 48).visibleWhen(susEnabled::get);
    @SettingId private final RGBAColorValue susFillColor =
            new RGBAColorValue("sus_fill_color", "#40CB40FF").visibleWhen(susEnabled::get);
    @SettingId private final RGBAColorValue susLineColor =
            new RGBAColorValue("sus_line_color", "#FFCB40FF").visibleWhen(susEnabled::get);


    @SettingId private final BooleanValue ogEnabled = new BooleanValue("og_enabled", true);
    @SettingId private final BooleanGroupValue ogSignals =
            new BooleanGroupValue("og_signals", OgChunkScanner.defaultSignals()).visibleWhen(ogEnabled::get);
    @SettingId private final NumberValue<Integer> ogMinMarkerDistance =
            new NumberValue<Integer>("og_min_marker_distance", 24, 0, 48).visibleWhen(ogEnabled::get);
    @SettingId private final RGBAColorValue ogFillColor =
            new RGBAColorValue("og_fill_color", "#4050FF00").visibleWhen(ogEnabled::get);
    @SettingId private final RGBAColorValue ogLineColor =
            new RGBAColorValue("og_line_color", "#FF50FF00").visibleWhen(ogEnabled::get);


    @SettingId private final BooleanValue primeEnabled = new BooleanValue("prime_enabled", true);
    @SettingId private final BooleanValue primeWatchRedstone =
            new BooleanValue("prime_watch_redstone", true).visibleWhen(primeEnabled::get);
    @SettingId private final RGBAColorValue primeFillColor =
            new RGBAColorValue("prime_fill_color", "#40D8D8FF").visibleWhen(primeEnabled::get);
    @SettingId private final RGBAColorValue primeLineColor =
            new RGBAColorValue("prime_line_color", "#FFD8D8FF").visibleWhen(primeEnabled::get);


    @SettingId private final BooleanValue spawnerEnabled = new BooleanValue("spawner_enabled", true);
    @SettingId private final NumberValue<Integer> spawnerMaxDistance =
            new NumberValue<Integer>("spawner_max_distance", 128, 16, 512).visibleWhen(spawnerEnabled::get);
    @SettingId private final BooleanValue spawnerNametags =
            new BooleanValue("spawner_nametags", true).visibleWhen(spawnerEnabled::get);
    @SettingId private final BooleanValue spawnerActivationRing =
            new BooleanValue("spawner_activation_ring", true).visibleWhen(spawnerEnabled::get);
    @SettingId private final BooleanValue spawnerTrialSpawners =
            new BooleanValue("spawner_trial_spawners", true).visibleWhen(spawnerEnabled::get);
    @SettingId private final RGBAColorValue spawnerBoxColor =
            new RGBAColorValue("spawner_box_color", "#FFFF5050").visibleWhen(spawnerEnabled::get);
    @SettingId private final RGBAColorValue spawnerRingColor =
            new RGBAColorValue("spawner_ring_color", "#90FF5050").visibleWhen(spawnerEnabled::get);
    // Shows at a glance which spawners are running because you stand in their range.
    @SettingId private final RGBAColorValue spawnerActiveColor =
            new RGBAColorValue("spawner_active_color", "#FF50FF50").visibleWhen(spawnerEnabled::get);


    private final SusChunkScanner susScanner = new SusChunkScanner(susSensitivity, susSignals);
    private final OgChunkScanner ogScanner = new OgChunkScanner(ogSignals);
    private final ChunkMarkers<SusChunkScanner.Scored> sus = new ChunkMarkers<>(
            markerSettings(susMinMarkerDistance, susFillColor, susLineColor),
            () -> "SusChunkFinder", susScanner::signature, susScanner::analyze, 3, 3000L);
    private final ChunkMarkers<OgChunkScanner.Found> og = new ChunkMarkers<>(
            markerSettings(ogMinMarkerDistance, ogFillColor, ogLineColor),
            () -> "OGChunkFinder", ogScanner::signature, ogScanner::analyze, 4, 3000L);
    private final PrimeChunkTracker prime = new PrimeChunkTracker(
            new PrimeChunkTracker.Settings(markerY, tracers, chatAlerts, soundAlerts, primeWatchRedstone,
                    primeFillColor, primeLineColor),
            () -> "PrimeChunkFinder");
    private final SpawnerTracker spawners = new SpawnerTracker(
            new SpawnerTracker.Settings(spawnerMaxDistance, spawnerNametags, spawnerActivationRing, tracers,
                    spawnerTrialSpawners, chatAlerts, spawnerBoxColor, spawnerRingColor, spawnerActiveColor),
            () -> "SpawnerFinder");

    // Which finders are currently running; follows the toggles so switching one on starts it fresh.
    private boolean susActive;
    private boolean ogActive;
    private boolean primeActive;
    private boolean spawnerActive;

    public ChunkFinder() {
        super(RenderMode.BOX, RenderMode.BOX);
    }

    private ChunkMarkers.Settings markerSettings(NumberValue<Integer> minMarkerDistance,
                                                 RGBAColorValue fill, RGBAColorValue line) {
        return new ChunkMarkers.Settings(scanRadius, markerY, minMarkerDistance, tracers, beams,
                chatAlerts, soundAlerts, fill, line);
    }

    @Override
    public void onEnable() {
        syncFinders();
    }

    @Override
    public void onDisable() {
        susActive = false;
        ogActive = false;
        primeActive = false;
        spawnerActive = false;
        sus.reset();
        og.reset();
        prime.stop();
        spawners.reset();
    }

    private void syncFinders() {
        if (susEnabled.get() != susActive) {
            susActive = !susActive;
            sus.reset();
        }
        if (ogEnabled.get() != ogActive) {
            ogActive = !ogActive;
            og.reset();
        }
        if (primeEnabled.get() != primeActive) {
            primeActive = !primeActive;
            if (primeActive) prime.start();
            else prime.stop();
        }
        if (spawnerEnabled.get() != spawnerActive) {
            spawnerActive = !spawnerActive;
            spawners.reset();
        }
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (susActive) sus.onPacket(event.getPacket());
        if (ogActive) og.onPacket(event.getPacket());
        if (primeActive) prime.onPacket(event.getPacket());
        if (spawnerActive) spawners.onPacket(event.getPacket());
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        syncFinders();
        if (susActive) sus.tick();
        if (ogActive) og.tick();
        if (primeActive) prime.tick();
        if (spawnerActive) spawners.tick();
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || renderer == null) return;
        if (susActive) sus.render(renderer, this);
        if (ogActive) og.render(renderer, this);
        if (primeActive) prime.render(renderer, this);
        if (spawnerActive) spawners.render(renderer, this);
    }

    @Override
    public void renderHud(UiDrawContext renderer, TextRenderer textRenderer, GuiGraphicsExtractor ctx, float tickDelta) {
        if (!isEnabled() || !spawnerActive) return;
        spawners.renderHud(renderer, textRenderer, tickDelta);
    }

    @Override
    public void renderHudForeground(UiDrawContext renderer, TextRenderer textRenderer, GuiGraphicsExtractor ctx, float tickDelta) {
        if (!isEnabled() || !spawnerActive) return;
        spawners.renderHudForeground(renderer, textRenderer);
    }
}

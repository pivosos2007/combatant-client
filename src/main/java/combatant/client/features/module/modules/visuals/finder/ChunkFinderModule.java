/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals.finder;

import combatant.client.features.module.ModuleText;

import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.config.CommonSetting;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.events.impl.PacketEvent;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.render.engine.renderer.Renderer3D;

/**
 * Base for single-purpose finders that flag whole chunks. The scanning, marker spacing, alerts
 * and rendering live in {@link ChunkMarkers}; subclasses only decide what makes a chunk interesting.
 *
 * <p>Not a module by itself (abstract, no {@code @ModuleInfo}), so discovery skips it.</p>
 */
public abstract class ChunkFinderModule<R extends ChunkMarkers.Hit> extends ShaderBoxModule implements WorldRenderContributions.Contributor {

    private final ChunkMarkers<R> markers;
    private final Object packetListener = new PacketListener();

    @SettingId @CommonSetting("finder.scan_radius") private final NumberValue<Integer> scanRadius;
    @SettingId @CommonSetting("finder.marker_y") private final NumberValue<Integer> markerY;
    @SettingId @CommonSetting("finder.min_marker_distance") private final NumberValue<Integer> minMarkerDistance;
    @SettingId @CommonSetting("finder.tracers") private final BooleanValue tracers;
    @SettingId @CommonSetting("finder.beams") private final BooleanValue beams;
    @SettingId @CommonSetting("finder.chat_alerts") private final BooleanValue chatAlerts;
    @SettingId @CommonSetting("finder.sound_alerts") private final BooleanValue soundAlerts;
    @SettingId private final RGBAColorValue fillColor;
    @SettingId private final RGBAColorValue lineColor;

    protected ChunkFinderModule(int defaultMinMarkerDistance, String defaultFillHex, String defaultLineHex,
                                int chunksPerTick, long microsPerTick) {
        super(RenderMode.BOX, RenderMode.BOX);
        this.scanRadius = new NumberValue<Integer>("scan_radius", ChunkMarkers.MAX_SCAN_RADIUS, 2, ChunkMarkers.MAX_SCAN_RADIUS);
        this.markerY = new NumberValue<Integer>("marker_y", 63, -64, 320);
        this.minMarkerDistance = new NumberValue<Integer>("min_marker_distance", defaultMinMarkerDistance, 0, 48);
        this.tracers = new BooleanValue("tracers", true);
        // A plate at one height is easy to miss from above or below; a beam is visible anywhere.
        this.beams = new BooleanValue("beams", false);
        this.chatAlerts = new BooleanValue("chat_alerts", true);
        this.soundAlerts = new BooleanValue("sound_alerts", false);
        this.fillColor = new RGBAColorValue("fill_color", defaultFillHex);
        this.lineColor = new RGBAColorValue("line_color", defaultLineHex);
        ChunkMarkers.Settings settings = new ChunkMarkers.Settings(
                scanRadius, markerY, minMarkerDistance, tracers, beams, chatAlerts, soundAlerts, fillColor, lineColor);
        this.markers = new ChunkMarkers<>(settings, () -> ModuleText.displayName(this), this::analysisSignature,
                this::analyzeChunk, chunksPerTick, microsPerTick);
    }

    /** Called on the client thread, a few chunks per tick. Return null when nothing is found. */
    protected abstract R analyzeChunk(ClientLevel level, LevelChunk chunk);

    /**
     * A value that changes whenever a setting that affects {@link #analyzeChunk} changes.
     * The base class rescans everything when it differs from the previous tick.
     */
    protected String analysisSignature() {
        return "";
    }

    @Override
    public void onEnable() {
        markers.reset();
        Events.BUS.register(packetListener, this, this::isEnabled,
                (phase, cause) -> FailureIsolation.reportModule(this, phase, cause),
                FailureBoundary.ISOLATE);
    }

    @Override
    public void onDisable() {
        Events.BUS.unregister(packetListener);
        markers.reset();
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        markers.tick();
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled()) return;
        markers.render(renderer, this);
    }

    private final class PacketListener {
        @EventHandler
        private void onPacketReceive(PacketEvent.Receive event) {
            markers.onPacket(event.getPacket());
        }
    }
}

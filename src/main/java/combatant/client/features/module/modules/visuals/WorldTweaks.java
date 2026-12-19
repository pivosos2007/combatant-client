/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import java.util.List;

import combatant.client.config.values.*;
import combatant.client.features.theme.Themes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.mixins.accessors.WorldAccessor;
import combatant.client.render.engine.RenderState;

import java.time.LocalTime;
import java.util.LinkedHashMap;

@ModuleInfo(id = "worldtweaks", displayName = "WorldTweaks", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.worldtweaks.description")
public class WorldTweaks extends Module {
    private static final BooleanGroupValue.Member OPTION_WATER = BooleanGroupValue.Member.of("Water", true);
    private static final BooleanGroupValue.Member OPTION_LAVA = BooleanGroupValue.Member.of("Lava", true);
    private static final BooleanGroupValue.Member OPTION_POWDER_SNOW = BooleanGroupValue.Member.of("Powder snow", true);
    private static final BooleanGroupValue.Member OPTION_OVERWORLD = BooleanGroupValue.Member.of("Overworld", true);
    private static final BooleanGroupValue.Member OPTION_NETHER = BooleanGroupValue.Member.of("Nether", true);
    private static final BooleanGroupValue.Member OPTION_END = BooleanGroupValue.Member.of("End", true);
    private static final BooleanGroupValue.Member OPTION_DISTANCE_FOG = BooleanGroupValue.Member.of("Distance fog", true);
    private static final BooleanGroupValue.Member OPTION_WEATHER_FOG = BooleanGroupValue.Member.of("Weather fog", true);
    private static final BooleanGroupValue.Member OPTION_SKY_COLOR = BooleanGroupValue.Member.of("Sky color", false);
    private static final BooleanGroupValue.Member OPTION_SKY_GRADIENT = BooleanGroupValue.Member.of("Sky gradient", false);

    private static final long DAY_TICKS = 24000L;
    private static final float RAIN_THRESHOLD = 0.2f;
    private static final float THUNDER_THRESHOLD = 0.9f;

    private static final String SETTING_FOG_CONTROL = "fog_control";
    private static final String SETTING_FOG_MODIFY = "fog_modify";
    private static final String SETTING_FOG_START = "fog_start";
    private static final String SETTING_FOG_END = "fog_end";
    private static final String SETTING_FOG_COLOR = "fog_color";
    private static final String SETTING_FOG_COLOR_MODE = "fog_color_mode";
    private static final String SETTING_LIQUID_FOG = "liquid_fog";
    private static final String SETTING_ATMOSPHERIC_FOG = "atmospheric_fog";
    private static final String SETTING_DISTANCE_BLOCKS = "distance_blocks";
    private static final String SETTING_WEATHER_DISTANCE_BLOCKS = "weather_distance_blocks";

    private static final String SETTING_WEATHER_CONTROL = "weather_control";
    private static final String SETTING_WEATHER_MODE = "weather_mode";
    private static final String SETTING_SKY = "sky";
    private static final String SETTING_SKY_COLOR = "sky_color";
    private static final String SETTING_SKY_COLOR_MODE = "sky_color_mode";
    private static final String SETTING_SKY_GRADIENT_COLOR = "sky_gradient_color";

    private static final String SETTING_CHANGE_TIME = "change_time";
    private static final String SETTING_TIME_HOURS = "time_hours";
    private static final String SETTING_SYNC_SYSTEM_TIME = "sync_system_time";
    private static final String SETTING_ITEM_PHYSICS = "item_physics";
    private static volatile long serverTimeOfDay;
    @SettingId(SETTING_FOG_CONTROL) private final BooleanValue fogControlEnabled =
            new BooleanValue("worldTweaksFogControl", true);
    @SettingId(SETTING_FOG_MODIFY) private final BooleanValue fogModifyEnabled =
            new BooleanValue("worldTweaksFogModify", false).visibleWhen(fogControlEnabled::get);
    @SettingId(SETTING_FOG_START) private final NumberValue<Integer> fogStart =
            new NumberValue<Integer>("worldTweaksFogStart", 0, 0, 256).visibleWhen(() -> fogControlEnabled.get() && fogModifyEnabled.get());
    @SettingId(SETTING_FOG_END) private final NumberValue<Integer> fogEnd =
            new NumberValue<Integer>("worldTweaksFogEnd", 128, 10, 1024).visibleWhen(() -> fogControlEnabled.get() && fogModifyEnabled.get());
    @SettingId(SETTING_FOG_COLOR_MODE) private final ModeValue fogColorMode =
            new ModeValue("worldTweaksFogColorMode", "Custom", "Custom", "Theme").visibleWhen(() -> fogControlEnabled.get() && fogModifyEnabled.get());
    @SettingId(SETTING_FOG_COLOR) private final RGBColorValue fogColor =
            new RGBColorValue("worldTweaksFogColor", "#A900FF").visibleWhen(() -> fogControlEnabled.get() && fogModifyEnabled.get() && !isThemeFogColor());
    @SettingId(SETTING_LIQUID_FOG) private final BooleanGroupValue liquidToggles = new BooleanGroupValue("noFogLiquids", List.of(OPTION_WATER, OPTION_LAVA, OPTION_POWDER_SNOW)).visibleWhen(fogControlEnabled::get);
    @SettingId(SETTING_ATMOSPHERIC_FOG) private final BooleanGroupValue atmosphericToggles = new BooleanGroupValue("noFogAtmospheric", List.of(OPTION_OVERWORLD, OPTION_NETHER, OPTION_END, OPTION_DISTANCE_FOG, OPTION_WEATHER_FOG)).visibleWhen(fogControlEnabled::get);
    @SettingId(SETTING_DISTANCE_BLOCKS) private final NumberValue<Integer> distanceBlocks =
            new NumberValue<Integer>("noFogDistanceBlocks", 1024, 32, 8192).visibleWhen(() -> fogControlEnabled.get() && atmosphericToggles.get(OPTION_DISTANCE_FOG));
    @SettingId(SETTING_WEATHER_DISTANCE_BLOCKS) private final NumberValue<Integer> weatherDistanceBlocks =
            new NumberValue<Integer>("noFogWeatherDistanceBlocks", 512, 32, 8192).visibleWhen(() -> fogControlEnabled.get() && atmosphericToggles.get(OPTION_WEATHER_FOG));
    @SettingId(SETTING_WEATHER_CONTROL) private final BooleanValue weatherControlEnabled =
            new BooleanValue("worldTweaksWeatherControl", false);
    @SettingId(SETTING_WEATHER_MODE) private final ModeValue weatherMode =
            new ModeValue("weatherMode", "CLEAR", "CLEAR", "RAIN", "THUNDER").visibleWhen(weatherControlEnabled::get);
    @SettingId(SETTING_SKY) private final BooleanGroupValue skyToggles = new BooleanGroupValue("worldTweaksSky", List.of(OPTION_SKY_COLOR, OPTION_SKY_GRADIENT));
    @SettingId(SETTING_SKY_COLOR_MODE) private final ModeValue skyColorMode =
            new ModeValue("worldTweaksSkyColorMode", "Custom", "Custom", "Theme").visibleWhen(() -> skyToggles.get(OPTION_SKY_COLOR) || skyToggles.get(OPTION_SKY_GRADIENT));
    @SettingId(SETTING_SKY_COLOR) private final RGBColorValue skyColor =
            new RGBColorValue("worldTweaksSkyColor", "#78A7FF").visibleWhen(() -> skyToggles.get(OPTION_SKY_COLOR) && !isThemeSkyColor());
    @SettingId(SETTING_SKY_GRADIENT_COLOR) private final RGBColorValue skyGradientColor =
            new RGBColorValue("worldTweaksSkyGradientColor", "#FF8A5B").visibleWhen(() -> skyToggles.get(OPTION_SKY_GRADIENT) && !isThemeSkyColor());
    @SettingId(SETTING_CHANGE_TIME) private final BooleanValue changeTime =
            new BooleanValue("worldTweaksChangeTime", false);
    @SettingId(SETTING_SYNC_SYSTEM_TIME) private final BooleanValue syncSystemTime =
            new BooleanValue("timeControlSyncSystemTime", false).visibleWhen(changeTime::get);
    @SettingId(SETTING_TIME_HOURS) private final NumberValue<Integer> timeHours =
            new NumberValue<Integer>("worldTweaksTimeHours", 21, 0, 23).visibleWhen(() -> changeTime.get() && !syncSystemTime.get());
    @SettingId(SETTING_ITEM_PHYSICS) private final BooleanValue itemPhysicsEnabled =
            new BooleanValue("worldTweaksItemPhysics", true);
    @SettingId("item_physics_random_yaw") private final BooleanValue itemPhysicsRandomYaw =
            new BooleanValue("worldTweaksItemPhysicsRandomYaw", true).visibleWhen(itemPhysicsEnabled::get);
    @SettingId("item_physics_tumble_speed") private final NumberValue<Float> itemPhysicsTumbleSpeed =
            new NumberValue<Float>("worldTweaksItemPhysicsTumbleSpeed", 300.0f, 0.0f, 900.0f).visibleWhen(itemPhysicsEnabled::get);
    private boolean wasOverridingTime;

    private static int getHourTicks(int hour) {
        return Math.floorMod(hour - 6, 24) * 1000;
    }

    public static float getWindTimeSeconds() {
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.level != null) {
            long time = client.level.getGameTime() % 24000L;
            return (time + RenderState.tickProgress) / 20.0f;
        }
        long nowMs = System.currentTimeMillis();
        return (nowMs % 100000L) / 1000.0f;
    }

    public static long getServerTimeOfDay() {
        return serverTimeOfDay;
    }

    public static void setServerTimeOfDay(long value) {
        serverTimeOfDay = value;
    }

    public static boolean isServerRaining(Level world) {
        return canHaveWeather(world) && getRawRainGradient(world, 1.0f) > RAIN_THRESHOLD;
    }

    public static boolean isServerThundering(Level world) {
        return canHaveWeather(world) && getRawThunderGradient(world, 1.0f) > THUNDER_THRESHOLD;
    }

    public static boolean hasServerRainAt(Level world, BlockPos pos) {
        if (world == null || pos == null) return false;
        if (!isServerRaining(world)) return false;
        if (!world.canSeeSky(pos)) return false;
        if (world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos).getY() > pos.getY()) return false;
        Biome biome = world.getBiome(pos).value();
        return biome.getPrecipitationAt(pos, world.getSeaLevel()) == Biome.Precipitation.RAIN;
    }

    private static boolean canHaveWeather(Level world) {
        return world != null && world.dimensionType().hasSkyLight() && !world.dimensionType().hasCeiling();
    }

    private static float getRawRainGradient(Level world, float tickDelta) {
        if (!(world instanceof WorldAccessor accessor)) return 0.0f;
        return Mth.lerp(
                tickDelta,
                accessor.combatant$getLastRainGradientRaw(),
                accessor.combatant$getRainGradientRaw()
        );
    }

    private static float getRawThunderGradient(Level world, float tickDelta) {
        if (!(world instanceof WorldAccessor accessor)) return 0.0f;
        float thunder = Mth.lerp(
                tickDelta,
                accessor.combatant$getLastThunderGradientRaw(),
                accessor.combatant$getThunderGradientRaw()
        );
        return thunder * getRawRainGradient(world, tickDelta);
    }

    @EventHandler(priority = 1000)
    private void onPacketReceive(PacketEvent.Receive event) {
        if (!(event.getPacket() instanceof ClientboundSetTimePacket packet)) return;
        setServerTimeOfDay(packet.gameTime());
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        boolean overriding = shouldOverrideTime();
        if (overriding || wasOverridingTime) {
            invalidateEnvironmentAttributes();
        }
        wasOverridingTime = overriding;
    }

    @Override
    public void onDisable() {
        wasOverridingTime = false;
        invalidateEnvironmentAttributes();
    }

    public boolean shouldOverrideTime() {
        return isEnabled() && changeTime.get();
    }

    public boolean isItemPhysicsEnabled() {
        return isEnabled() && itemPhysicsEnabled.get();
    }

    public boolean isItemPhysicsRandomYaw() {
        return itemPhysicsRandomYaw.get();
    }

    public float getItemPhysicsTumbleSpeed() {
        return itemPhysicsTumbleSpeed.get();
    }

    public int getTimeOfDayTicks() {
        if (syncSystemTime.get()) {
            return getSystemTimeTicks();
        }
        return getHourTicks(Mth.clamp(timeHours.get(), 0, 23));
    }

    public long getRenderClockTicks() {
        long dayBase = Math.floorDiv(serverTimeOfDay, DAY_TICKS) * DAY_TICKS;
        return dayBase + getTimeOfDayTicks();
    }

    private static void invalidateEnvironmentAttributes() {
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.level != null) {
            client.level.environmentAttributes().invalidateTickCache();
        }
    }

    private int getSystemTimeTicks() {
        LocalTime now = LocalTime.now();
        double seconds = now.toNanoOfDay() / 1_000_000_000.0;
        double ticks = (seconds / 86400.0) * 24000.0;
        long mcTicks = Math.round(ticks) + 18000L;
        return (int) (mcTicks % 24000L);
    }

    public boolean isWeatherControlEnabled() {
        return isEnabled() && weatherControlEnabled.get();
    }

    public WeatherMode getWeatherMode() {
        if (!isWeatherControlEnabled()) return WeatherMode.CLEAR;
        return switch (weatherMode.get().toUpperCase()) {
            case "RAIN" -> WeatherMode.RAIN;
            case "THUNDER" -> WeatherMode.THUNDER;
            default -> WeatherMode.CLEAR;
        };
    }

    public void applySkyOverrides(SkyRenderState sky) {
        if (sky == null || !isEnabled()) return;

        if (skyToggles.get(OPTION_SKY_COLOR)) {
            int rgb = getSkyColorArgb();
            sky.skyColor = new org.joml.Vector3f(ARGB.redFloat(rgb), ARGB.greenFloat(rgb), ARGB.blueFloat(rgb));
        }

        if (skyToggles.get(OPTION_SKY_GRADIENT)) {
            int rgb = getSkyGradientColorArgb();
            float alpha = sky.sunriseAndSunsetColor != null ? sky.sunriseAndSunsetColor.w() : ARGB.alphaFloat(rgb);
            sky.sunriseAndSunsetColor = new org.joml.Vector4f(ARGB.redFloat(rgb), ARGB.greenFloat(rgb), ARGB.blueFloat(rgb), alpha);
        }
    }

    public boolean isFogControlEnabled() {
        return isEnabled() && fogControlEnabled.get();
    }

    public boolean isFogModifyEnabled() {
        return isFogControlEnabled() && fogModifyEnabled.get();
    }

    public int getFogStartBlocks() {
        return fogStart.get();
    }

    public int getFogEndBlocks() {
        return fogEnd.get();
    }

    private boolean isThemeFogColor() {
        return "Theme".equals(fogColorMode.get());
    }

    private boolean isThemeSkyColor() {
        return "Theme".equals(skyColorMode.get());
    }

    public int getFogColorArgb() {
        return isThemeFogColor() ? opaque(Themes.hudAccentGradient().start()) : fogColor.getArgb();
    }

    private static int opaque(int argb) {
        return 0xFF000000 | (argb & 0x00FFFFFF);
    }

    /** Whether the active WorldTweaks palette overrides the Overworld sky's base color. */
    public boolean hasSkyColorOverride() {
        return isEnabled() && skyToggles.get(OPTION_SKY_COLOR);
    }

    public int getSkyColorArgb() {
        return isThemeSkyColor() ? opaque(Themes.hudAccentGradient().start()) : skyColor.getArgb();
    }

    /** Whether WorldTweaks supplies a custom twilight gradient. */
    public boolean hasSkyGradientOverride() {
        return isEnabled() && skyToggles.get(OPTION_SKY_GRADIENT);
    }

    public int getSkyGradientColorArgb() {
        return isThemeSkyColor() ? opaque(Themes.hudAccentGradient().end()) : skyGradientColor.getArgb();
    }

    public void applyFogOverride(FogData data) {
        if (data == null) return;
        float start = Math.max(0f, fogStart.get());
        float end = Math.max(start + 1f, fogEnd.get());

        data.environmentalStart = start;
        data.environmentalEnd = end;
        data.renderDistanceStart = start;
        data.renderDistanceEnd = end;
        data.skyEnd = end;
        data.cloudEnd = end;
    }

    public boolean disableWaterFog() {
        return isFogControlEnabled() && liquidToggles.get(OPTION_WATER);
    }

    public boolean disableLavaFog() {
        return isFogControlEnabled() && liquidToggles.get(OPTION_LAVA);
    }

    public boolean disablePowderSnowFog() {
        return isFogControlEnabled() && liquidToggles.get(OPTION_POWDER_SNOW);
    }

    public boolean disableOverworldFog() {
        return isFogControlEnabled() && atmosphericToggles.get(OPTION_OVERWORLD);
    }

    public boolean disableNetherFog() {
        return isFogControlEnabled() && atmosphericToggles.get(OPTION_NETHER);
    }

    public boolean disableEndFog() {
        return isFogControlEnabled() && atmosphericToggles.get(OPTION_END);
    }

    public boolean disableDistanceFog() {
        return isFogControlEnabled() && atmosphericToggles.get(OPTION_DISTANCE_FOG);
    }

    public boolean disableWeatherFog() {
        return isFogControlEnabled() && atmosphericToggles.get(OPTION_WEATHER_FOG);
    }

    public int getDistanceBlocks() {
        return distanceBlocks.get();
    }

    public int getWeatherDistanceBlocks() {
        return weatherDistanceBlocks.get();
    }

    public enum WeatherMode {
        CLEAR,
        RAIN,
        THUNDER
    }

}

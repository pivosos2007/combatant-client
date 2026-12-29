/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

import combatant.client.render.engine.hud.HudRenderSpace;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.config.SettingDef;
import combatant.client.config.values.*;
import combatant.client.features.gui.hud.metadata.HudElementMetadata;
import combatant.client.features.gui.hud.metadata.HudElementMetadataResolver;
import combatant.client.features.gui.hud.metadata.HudPlacementMetadata;
import combatant.client.render.engine.hud.HudAnchor;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

@HudPlacement(value = HudAnchor.AFTER_SUBTITLES, space = HudRenderSpace.UNSCALED_LOGICAL)
public abstract class BaseHudElement {

    private final String id;
    private final String title;
    private final String description;
    private final HudAnchor anchor;
    private final HudRenderSpace renderSpace;
    private final HudElementSettings settings;
    private final HudElementSettingOwner settingOwner = new HudElementSettingOwner(this);
    protected float x;
    protected float y;
    protected float width;
    protected float height;

    protected BaseHudElement() {
        HudElementMetadata metadata = HudElementMetadataResolver.require(getClass());
        this.id = metadata.id();
        this.title = metadata.title();
        this.description = metadata.description();
        this.settings = new HudElementSettings(id, metadata.enabledByDefault(),
                () -> combatant.client.runtime.RuntimeGate.canRunHud() && isEnabled());
        this.anchor = metadata.anchor();
        this.renderSpace = metadata.renderSpace();
    }

    protected BaseHudElement(String id, String title, boolean defaultEnabled) {
        this(id, title, "", defaultEnabled);
    }

    protected BaseHudElement(String id, String title, String description, boolean defaultEnabled) {
        this.id = id;
        this.title = title;
        this.description = description == null ? "" : description;
        this.settings = new HudElementSettings(id, defaultEnabled,
                () -> combatant.client.runtime.RuntimeGate.canRunHud() && isEnabled());
        HudPlacementMetadata placement = HudElementMetadataResolver.resolvePlacement(getClass());
        this.anchor = placement.anchor();
        this.renderSpace = placement.renderSpace();
    }

    protected void onLoaded() {
    }

    protected void collectExtraConfigValues(Map<String, ConfigValue<?>> map) {
    }

    protected final BooleanValue bool(String configName, boolean def) {
        return settings.bool(configName, def);
    }

    protected final BooleanValue bool(String configName, String settingId, boolean def) {
        return settings.bool(configName, settingId, def);
    }

    protected final NumberValue<Integer> num(String configName, int def, int min, int max) {
        return settings.num(configName, def, min, max);
    }

    protected final NumberValue<Integer> num(String configName, String settingId, int def, int min, int max) {
        return settings.num(configName, settingId, def, min, max);
    }

    protected final NumberValue<Float> num(String configName, float def, float min, float max) {
        return settings.num(configName, def, min, max);
    }

    protected final NumberValue<Float> num(String configName, String settingId, float def, float min, float max) {
        return settings.num(configName, settingId, def, min, max);
    }

    protected final NumberValue<Double> num(String configName, double def, double min, double max) {
        return settings.num(configName, def, min, max);
    }

    protected final NumberValue<Double> num(String configName, String settingId, double def, double min, double max) {
        return settings.num(configName, settingId, def, min, max);
    }

    protected final ModeValue mode(String configName, String def, String... options) {
        return settings.mode(configName, def, options);
    }

    protected final ModeValue mode(String configName, String settingId, String def, String... options) {
        return settings.mode(configName, settingId, def, options);
    }

    protected final <E extends Enum<E>> EnumValue<E> enumSetting(String configName, E def) {
        return settings.enumSetting(configName, def);
    }

    protected final <E extends Enum<E>> EnumValue<E> enumSetting(String configName, String settingId, E def) {
        return settings.enumSetting(configName, settingId, def);
    }

    protected final <E extends Enum<E>> EnumValue<E> enumSetting(String configName, E def, Class<E> enumClass) {
        return settings.enumSetting(configName, def, enumClass);
    }

    protected final <E extends Enum<E>> EnumValue<E> enumSetting(String configName, String settingId, E def, Class<E> enumClass) {
        return settings.enumSetting(configName, settingId, def, enumClass);
    }

    @SafeVarargs
    protected final <E extends Enum<E>> EnumValue<E> enumSetting(String configName, E def, E... options) {
        return settings.enumSetting(configName, def, options);
    }

    @SafeVarargs
    protected final <E extends Enum<E>> EnumValue<E> enumSetting(String configName, String settingId, E def, E... options) {
        return settings.enumSetting(configName, settingId, def, options);
    }

    protected final RGBAColorValue color(String configName, String defHex) {
        return settings.color(configName, defHex);
    }

    protected final RGBAColorValue color(String configName, String settingId, String defHex) {
        return settings.color(configName, settingId, defHex);
    }

    protected final RGBColorValue colorNoAlpha(String configName, String defHex) {
        return settings.colorNoAlpha(configName, defHex);
    }

    protected final RGBColorValue colorNoAlpha(String configName, String settingId, String defHex) {
        return settings.colorNoAlpha(configName, settingId, defHex);
    }

    protected final SetValue textList(String configName) {
        return settings.textList(configName);
    }

    protected final SetValue textList(String configName, String settingId, PickerMode pickerMode) {
        return settings.textList(configName, settingId, pickerMode);
    }

    protected final ActionBind bind(String configName, String def, BindMode mode) {
        return settings.bind(configName, def, mode);
    }

    protected final ActionBind bind(String configName, String settingId, String def, BindMode mode) {
        return settings.bind(configName, settingId, def, mode);
    }

    protected final BooleanGroupValue group(String configName, List<BooleanGroupValue.Member> members) {
        return settings.group(configName, members);
    }

    protected final BooleanGroupValue group(String configName, String settingId, List<BooleanGroupValue.Member> members) {
        return settings.group(configName, settingId, members);
    }

    protected final <V extends ConfigValue<?>> V visibleWhen(V value, BooleanSupplier supplier) {
        return settings.visibleWhen(value, supplier);
    }

    protected final <V extends ConfigValue<?>> V declareSetting(V value, Function<V, SettingDef> factory) {
        return settings.declareSetting(value, factory);
    }

    protected final HudGlassSettings declareGlassSettings(HudGlassSettings glass) {
        return settings.declareGlassSettings(glass);
    }

    protected final void registerGlassTextSource(HudGlassSettings glass) {
        settings.addGlassTextSource(glass);
    }

    protected final void exposeEnabledSetting() {
        settings.exposeEnabledSetting();
    }

    protected final <V extends ConfigValue<?>> V declareSetting(V value, SettingDef def) {
        return settings.declareSetting(value, def);
    }

    protected final SettingDef settingDef(ConfigValue<?> value) {
        return settings.settingDef(value);
    }

    protected final SettingDef enabledSettingDef() {
        return settings.enabledSettingDef();
    }

    public void onTick() {
    }

    public final HudAnchor hudAnchor() {
        return anchor;
    }

    public final HudRenderSpace getRenderSpace() {
        return renderSpace;
    }

    public final void postInit() {
        HudElementPersistence.load(this);
        onLoaded();
    }

    public final String getId() {
        return id;
    }

    public final String rawTitle() {
        return title;
    }

    public final String rawDescription() {
        return description;
    }

    /** Presentation overrides when a preview definition is registered for this element. */
    public boolean supportsPreview() {
        return false;
    }

    public boolean isEnabled() {
        return settings.enabledValue().get();
    }

    public void setEnabled(boolean value) {
        settings.enabledValue().set(value);
        HudElementPersistence.requestSave(this);
    }

    public void setRuntimeEnabledTransient(boolean value) {
        settings.enabledValue().set(value);
    }

    public BooleanValue enabledValue() {
        return settings.enabledValue();
    }

    public float getX() {
        return x;
    }

    public float getY() {
        return y;
    }

    public float getWidth() {
        return width;
    }

    public float getHeight() {
        return height;
    }

    public void moveTo(float x, float y) {
        this.x = x;
        this.y = y;
    }

    protected final void setBounds(float x, float y, float width, float height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public boolean contains(float mx, float my) {
        return mx >= x && mx <= x + width && my >= y && my <= y + height;
    }

    public final HudElementSettingOwner settingOwner() {
        return settingOwner;
    }

    HudElementSettings settings() {
        return settings;
    }

    public final String name() {
        return id;
    }

    public final void saveConfig() {
        HudElementPersistence.requestSave(this);
    }

    public void afterProfileApplied(boolean allowSave) {
        if (allowSave) saveConfig();
    }

    public final List<SettingDef> getSettingDefs() {
        return settings.definitionsCopy();
    }

    public abstract String getConfigName();

    public List<ConfigValue<?>> getConfigValues() {
        return HudElementPersistence.configValues(settings, this::collectExtraConfigValues);
    }

}

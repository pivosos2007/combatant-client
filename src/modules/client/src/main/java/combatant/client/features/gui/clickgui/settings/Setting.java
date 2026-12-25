/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.SettingOwner;
import combatant.client.config.model.Reason;
import combatant.client.config.model.SettingStatus;
import combatant.client.config.values.ConfigValue;

import java.util.function.Supplier;

/**
 * Presentation widget base for one setting row: rendering/input, isolated widget visibility,
 * model status projection and persistence convenience. Localized text metadata lives in
 * {@link SettingText}; model ownership lives on {@code SettingOwner}/{@code ConfigValue}.
 */
public abstract class Setting {

    protected static final float LABEL_PAD = 6f;
    protected final ConfigValue<?> value;
    private final String name;
    private final SettingText text;
    private SettingOwner parent;
    private Supplier<Boolean> visibility = () -> true;
    private boolean lastVisible = true;
    private float visibilityAnim = 1f;
    private boolean visibilityInitialized;
    private long lastAnimTime = System.nanoTime();

    public Setting(String name, ConfigValue<?> value) {
        this.name = name;
        this.value = value;
        this.text = new SettingText(name, value);
    }

    public Setting(String name) {
        this.name = name;
        this.value = null;
        this.text = new SettingText(name, null);
    }

    protected static float labelX(float x) {
        return x + LABEL_PAD;
    }

    public String getName() {
        return name;
    }

    public SettingText text() {
        return text;
    }

    public String getDisplayName() {
        return text.displayName();
    }

    public String getOptionDisplayName(String optionId) {
        return text.optionDisplayName(optionId);
    }

    private ConfigValue<?> modelValue() {
        return getConfigValue();
    }

    public SettingOwner getParent() {
        return parent;
    }

    public void setParent(SettingOwner owner) {
        boolean ownerChanged = parent != owner;
        parent = owner;
        text.attachOwner(owner);
        if (ownerChanged) {
            text.applyResolvedMetadata(SettingTextResolver.metadataFor(owner, modelValue()));
        }
    }

    /** Triggers the presentation i18n lookup so missing keys are logged early. */
    public void preflightI18n() {
        text.preflightI18n();
    }

    public SettingStatus getStatus() {
        ConfigValue<?> model = modelValue();
        SettingStatus base;
        if (model != null) {
            base = model.status();
        } else {
            base = SettingStatus.of(true, null, true, null, true, null,
                    SettingStatus.Health.OPERATIONAL, null);
        }
        if (widgetVisible()) return base;
        Reason hidden = base.visible() ? Reason.of("value.hidden", name) : base.hiddenReason();
        return SettingStatus.of(false, hidden, base.editable(), base.editRefusal(),
                base.applicable(), base.inapplicableReason(), base.health(), base.healthReason());
    }

    private boolean widgetVisible() {
        if (SettingIsolation.settingBlocked(this)) return true;
        try {
            return Boolean.TRUE.equals(visibility.get());
        } catch (RuntimeException e) {
            SettingIsolation.reportSetting(this, "visibility", e);
            return false;
        }
    }

    public Reason getBlockingReason() {
        return getStatus().blockingReason();
    }

    public boolean isEditable() {
        return !SettingIsolation.settingBlocked(this) && getBlockingReason() == null;
    }

    public boolean isAvailable() {
        return !SettingIsolation.settingBlocked(this) && getBlockingReason() == null;
    }

    /** Isolated setting boundary. Renderer/native failures are propagated. */
    public final void renderSafely(float x,float y,float width,float mouseX,float mouseY) {
        if (SettingIsolation.settingBlocked(this)) {
            SettingErrorView.render(this,SettingIsolation.settingFailure(this),x,y,width,mouseX,mouseY);
            return;
        }
        try { render(x,y,width,mouseX,mouseY); }
        catch (RuntimeException e) {
            SettingIsolation.reportSetting(this,"render",e);
            SettingErrorView.render(this,SettingIsolation.settingFailure(this),x,y,width,mouseX,mouseY);
        }
    }

    public final float getHeightSafely() {
        if (SettingIsolation.settingBlocked(this)) return SettingErrorView.height();
        float height=SettingIsolation.callSetting(this,"layout",this::getHeight,SettingErrorView.height());
        if (!Float.isFinite(height) || height<0f) {
            SettingIsolation.reportSetting(this,"layout",new IllegalStateException("Invalid setting height: "+height));
            return SettingErrorView.height();
        }
        return height;
    }

    public final float updateVisibilitySafely() {
        if (SettingIsolation.settingBlocked(this)) return 1f;
        return SettingIsolation.callSetting(this,"visibility",this::updateVisibilityAnim,1f);
    }

    public final boolean isVisibilityTargetVisibleSafely() {
        return SettingIsolation.settingBlocked(this) || SettingIsolation.callSetting(this,"visibility",this::isVisibilityTargetVisible,true);
    }

    public final void mouseClickedSafely(double mx,double my,int button,float x,float y,float width) {
        if (SettingIsolation.settingBlocked(this)) {
            SettingErrorView.click(this,SettingIsolation.settingFailure(this),x,y,width,mx,my,button);
            return;
        }
        if (!isAvailable()) return;
        SettingIsolation.runSetting(this,"mouse click",()->mouseClicked(mx,my,button));
    }
    public final void mouseClickedOutsideSafely(double mx,double my,int button) {
        SettingIsolation.runSetting(this,"mouse outside",()->mouseClickedOutside(mx,my,button));
    }
    public final void mouseReleasedSafely(double mx,double my,int button) {
        SettingIsolation.runSetting(this,"mouse release",()->mouseReleased(mx,my,button));
    }
    public final boolean mouseScrolledSafely(double mx,double my,double amount) {
        return SettingIsolation.callSetting(this,"mouse scroll",()->mouseScrolled(mx,my,amount),false);
    }
    public final boolean keyPressedSafely(int key,int scan,int modifiers) {
        return SettingIsolation.callSetting(this,"key input",()->keyPressed(key,scan,modifiers),false);
    }
    public final boolean charTypedSafely(char chr,int modifiers) {
        return SettingIsolation.callSetting(this,"char input",()->charTyped(chr,modifiers),false);
    }

    public abstract void render(float x, float y, float width, float mouseX, float mouseY);

    public abstract void mouseClicked(double mx, double my, int button);

    public void mouseReleased(double mx, double my, int button) {
    }

    /**
     * Called by parent panels when a click happens outside this setting hitbox.
     */
    public void mouseClickedOutside(double mx, double my, int button) {
    }

    public boolean mouseScrolled(double mx, double my, double amount) {
        return false;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    public boolean charTyped(char chr, int modifiers) {
        return false;
    }

    public abstract float getHeight();

    /**
     * Persistent setting identifier.
     */
    public String getId() {
        return name.toLowerCase(java.util.Locale.ROOT).replace(" ", "_");
    }

    public Object save() {
        ConfigValue<?> model = modelValue();
        if (model != null)
            return model.toJson();
        return null;
    }

    public void load(Object o) {
        ConfigValue<?> model = modelValue();
        if (model != null)
            model.fromJson(o);
    }

    /**
     * Syncs presenter-local state from the already-loaded config value.
     * Called after external load (config load, profile apply) on values
     * loaded directly into the model; never round-trips through JSON.
     * Presenters built lazily after load initialize from the value at
     * construction, so only already-built presenters need this.
     */
    public void refreshFromValue() {
    }

    /**
     * Underlying config value (used for persistence).
     */
    public ConfigValue<?> getConfigValue() {
        return value;
    }

    /**
     * Re-evaluates presenter availability, visibility, layout, and value sync without JSON round-trips.
     * Called only from a recovery transaction.
     */
    public final boolean revalidatePresentation() {
        visibility.get();
        refreshFromValue();
        float height = getHeight();
        return Float.isFinite(height) && height >= 0f;
    }

    /**
     * Revalidates model (when present) and presentation state without fake JSON round-trips.
     * Called only from a recovery transaction.
     */
    public final boolean revalidate() {
        ConfigValue<?> model = modelValue();
        if (model != null && !model.verifyRecovery()) {
            return false;
        }
        return revalidatePresentation();
    }

    //      Visibility
    public Setting visibleWhen(Supplier<Boolean> supplier) {
        this.visibility = supplier == null ? () -> true : supplier;
        return this;
    }

    public boolean isVisible() {
        if (SettingIsolation.settingBlocked(this)) return true;
        ConfigValue<?> model = modelValue();
        if (model != null && !model.isVisible()) return false;
        try {
            return visibility.get();
        } catch (RuntimeException e) {
            SettingIsolation.reportSetting(this, "visibility", e);
            return false;
        }
    }

    /**
     * Smooth visibility progress 0..1 for animating show/hide.
     */
    public float updateVisibilityAnim() {
        boolean vis = isVisible();
        long now = System.nanoTime();
        if (!visibilityInitialized) {
            visibilityInitialized = true;
            lastVisible = vis;
            visibilityAnim = vis ? 1f : 0f;
            lastAnimTime = now;
            return visibilityAnim;
        }
        float dt = (now - lastAnimTime) / 1_000_000_000f;
        lastAnimTime = now;
        if (dt <= 0f) dt = 0.0001f;
        dt = Math.min(dt, 0.05f); // avoid huge jumps on long pauses

        if (vis && !lastVisible) {
            visibilityAnim = 0f; // start animating from 0 when becoming visible
        }

        float target = vis ? 1f : 0f;
        float speed = 10f; // higher = faster
        float step = Math.min(0.35f, dt * speed); // cap so it never jumps in a single frame
        visibilityAnim += (target - visibilityAnim) * step;

        // clamp
        if (visibilityAnim < 0.001f) visibilityAnim = 0f;
        if (visibilityAnim > 0.999f) visibilityAnim = 1f;

        lastVisible = vis;
        return visibilityAnim;
    }

    public float getVisibilityAnim() {
        return visibilityAnim;
    }

    public boolean isVisibilityTargetVisible() {
        return lastVisible;
    }

    /**
     * Height scaled by visibility animation, used for layout.
     */
    public float getAnimatedHeight() {
        return getHeight() * visibilityAnim;
    }
}

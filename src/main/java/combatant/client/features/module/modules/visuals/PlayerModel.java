/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.visuals;

import combatant.client.config.DisableSettingI18n;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingId;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.SettingTextMetadataProvider;
import combatant.client.config.model.LoadResult;
import combatant.client.config.values.*;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.playermodel.PlayerModelShaderStyle;
import combatant.client.features.playermodel.PlayerModels;
import combatant.client.features.playermodel.PlayerModelGpuRenderer;
import combatant.client.features.relations.CategoryRules;
import combatant.client.render.engine.world.WorldRenderContributions;
import com.mojang.blaze3d.pipeline.RenderTarget;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.language.I18n;
import org.joml.Matrix4f;


@ModuleInfo(id = "playermodel", displayName = "PlayerModel", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.playermodel.description")
public final class PlayerModel extends Module implements SettingTextMetadataProvider,
        WorldRenderContributions.EntityDepthCaptureParticipant {
    @SettingId
    @DisableSettingI18n(name = false, options = true)
    public final ModeValue model = hiddenModelValue("model");
    // Profile-specific model values are declared dynamically in TargetProfile; text metadata is supplied below.
    @SettingId public final ModeValue textureResolution = createTextureResolutionValue();
    @SettingId public final ModeValue textureFiltering = new ModeValue("texture_filtering", "Linear", "Nearest", "Linear");
    @SettingId public final ModeValue shaderStyle = createShaderStyleValue();
    @SettingId public final BooleanValue replacement = new BooleanValue("replacement", true);
    @SettingId public final BooleanValue firstPersonHands = new BooleanValue("first_person_hands", false).visibleWhen(replacement::get);
    @SettingId public final ModeValue previewPose = new ModeValue("preview_pose", "Live", "Live", "Idle", "Walk", "Sneak", "Swim");
    @SettingId public final NumberValue<Float> offsetX = new NumberValue<Float>("offset_x", 0f, -2f, 2f);
    @SettingId public final NumberValue<Float> offsetY = new NumberValue<Float>("offset_y", 0f, -2f, 2f);
    @SettingId public final NumberValue<Float> offsetZ = new NumberValue<Float>("offset_z", 0f, -2f, 2f);
    @SettingId public final NumberValue<Float> rotationX = new NumberValue<Float>("rotation_x", 0f, -180f, 180f);
    @SettingId public final NumberValue<Float> rotationY = new NumberValue<Float>("rotation_y", 0f, -180f, 180f);
    @SettingId public final NumberValue<Float> rotationZ = new NumberValue<Float>("rotation_z", 0f, -180f, 180f);
    @SettingId public final NumberValue<Float> scale = new NumberValue<Float>("scale", 1f, 0.1f, 4f);
    @SettingId public final NumberValue<Float> pivotX = new NumberValue<Float>("pivot_x", 0f, -2f, 2f);
    @SettingId public final NumberValue<Float> pivotY = new NumberValue<Float>("pivot_y", 0f, -2f, 2f);
    @SettingId public final NumberValue<Float> pivotZ = new NumberValue<Float>("pivot_z", 0f, -2f, 2f);

    /**
     * The SELF target uses unsuffixed configuration keys to preserve existing profiles.
     */
    public enum Target {
        SELF("self"), ENEMIES("enemies"), FRIENDS("friends"), STAFF("staff"), OTHERS("others");
        private final String key;
        Target(String key) { this.key = key; }
        public String key() { return key; }
        public String label() {
            return I18n.get("playermodel.target." + key);
        }
    }

    {
        getSettingDefs();
    }

    public final TargetProfile enemies = new TargetProfile(Target.ENEMIES);
    public final TargetProfile friends = new TargetProfile(Target.FRIENDS);
    public final TargetProfile staff = new TargetProfile(Target.STAFF);
    public final TargetProfile others = new TargetProfile(Target.OTHERS);

    @Override
    public SettingTextMetadata textMetadata(ConfigValue<?> value) {
        if (value == enemies.model || value == friends.model || value == staff.model || value == others.model) {
            return SettingTextMetadata.untranslatedOptions();
        }
        return null;
    }

    @Override
    public void beginEntityDepthCapture(RenderTarget target) {
        PlayerModelGpuRenderer.beginEntityDepthCapture(target);
    }

    @Override
    public void finishEntityDepthCapture(RenderTarget target, Matrix4f view, Matrix4f projection) {
        PlayerModelGpuRenderer.finishEntityDepthCapture(target, view, projection);
    }

    @Override
    public void abortEntityDepthCapture() {
        PlayerModelGpuRenderer.abortEntityDepthCapture();
    }

    public final class TargetProfile {
        public final Target target;
        public final BooleanValue replacement;
        public final ModeValue model;
        public final NumberValue<Float> offsetX, offsetY, offsetZ;
        public final NumberValue<Float> rotationX, rotationY, rotationZ;
        public final NumberValue<Float> scale, pivotX, pivotY, pivotZ;

        private TargetProfile(Target target) {
            this.target = target;
            String prefix = target.key() + "_";
            replacement = new BooleanValue(prefix + "replacement", false);
            setting(SettingDef.bool(replacement));
            model = hiddenModelValue(prefix + "model");
            setting(SettingDef.mode(prefix + "model", model));
            offsetX = new NumberValue<Float>(prefix + "offset_x", 0f, -2f, 2f).visibleWhen(replacement::get);
            offsetY = new NumberValue<Float>(prefix + "offset_y", 0f, -2f, 2f).visibleWhen(replacement::get);
            offsetZ = new NumberValue<Float>(prefix + "offset_z", 0f, -2f, 2f).visibleWhen(replacement::get);
            rotationX = new NumberValue<Float>(prefix + "rotation_x", 0f, -180f, 180f).visibleWhen(replacement::get);
            rotationY = new NumberValue<Float>(prefix + "rotation_y", 0f, -180f, 180f).visibleWhen(replacement::get);
            rotationZ = new NumberValue<Float>(prefix + "rotation_z", 0f, -180f, 180f).visibleWhen(replacement::get);
            scale = new NumberValue<Float>(prefix + "scale", 1f, .1f, 4f).visibleWhen(replacement::get);
            pivotX = new NumberValue<Float>(prefix + "pivot_x", 0f, -2f, 2f).visibleWhen(replacement::get);
            pivotY = new NumberValue<Float>(prefix + "pivot_y", 0f, -2f, 2f).visibleWhen(replacement::get);
            pivotZ = new NumberValue<Float>(prefix + "pivot_z", 0f, -2f, 2f).visibleWhen(replacement::get);
            for (NumberValue<Float> value : List.of(offsetX, offsetY, offsetZ,
                    rotationX, rotationY, rotationZ, scale, pivotX, pivotY, pivotZ)) {
                setting(SettingDef.number(value));
            }
        }

        public Matrix4f fitting() {
            return transform(offsetX.get(), offsetY.get(), offsetZ.get(),
                    rotationX.get(), rotationY.get(), rotationZ.get(), scale.get(),
                    pivotX.get(), pivotY.get(), pivotZ.get());
        }
    }

    public TargetProfile profile(Target target) {
        return switch (target) {
            case SELF -> null;
            case ENEMIES -> enemies;
            case FRIENDS -> friends;
            case STAFF -> staff;
            case OTHERS -> others;
        };
    }

    public ModeValue model(Target target) {
        TargetProfile profile = profile(target);
        return profile == null ? model : profile.model;
    }

    public BooleanValue replacement(Target target) {
        TargetProfile profile = profile(target);
        return profile == null ? replacement : profile.replacement;
    }

    public Matrix4f fitting(Target target) {
        TargetProfile profile = profile(target);
        return profile == null ? fitting() : profile.fitting();
    }

    /** Staff and explicit friends take precedence over enemies; all remaining players use Others. */
    public Target targetFor(AbstractClientPlayer player) {
        if (player == null) return Target.OTHERS;
        if (Minecraft.getInstance().player == player) return Target.SELF;
        String name = player.getGameProfile().name();
        return switch (CategoryRules.determine(name)) {
            case STAFF -> Target.STAFF;
            case FRIEND, BEDWARS_SELF -> Target.FRIENDS;
            case ENEMY, BEDWARS_ENEMY -> Target.ENEMIES;
            default -> Target.OTHERS;
        };
    }

    private static ModeValue hiddenModelValue(String id) {
        ModeValue value = createModelValue(id);
        value.visibleWhen(() -> false);
        return value;
    }

    private static ModeValue createModelValue(String id) {
        return new ModeValue(id, "none", "none") {
            @Override public LoadResult fromJson(Object json) {
                // Preserve a saved selection when a resource pack temporarily removes its model.
                if (json instanceof String id && id.matches("[a-z0-9_./:-]{1,512}")) addOption(id);
                return super.fromJson(json);
            }
        };
    }

    private static ModeValue createTextureResolutionValue() {
        return new ModeValue("texture_resolution", "100%",
                "100%", "75%", "50%", "25%", "12.5%") {
            @Override public LoadResult fromJson(Object json) {
                if (json instanceof String old) {
                    json = switch (old) {
                        case "Original" -> "100%";
                        case "2048" -> "50%";
                        case "1024" -> "25%";
                        case "512" -> "12.5%";
                        default -> old;
                    };
                }
                return super.fromJson(json);
            }
        };
    }

    public PlayerModelShaderStyle shaderStyle() {
        return PlayerModelShaderStyle.fromOption(this.shaderStyle.get());
    }

    private static ModeValue createShaderStyleValue() {
        String[] options = PlayerModelShaderStyle.options().toArray(String[]::new);
        return new ModeValue(PlayerModelShaderStyle.SETTING_ID, PlayerModelShaderStyle.VANILLA.option(), options) {
            @Override public LoadResult fromJson(Object json) {
                // Missing keys keep the default; legacy or hand-edited aliases map to a stable option.
                if (json instanceof String raw) json = PlayerModelShaderStyle.fromOption(raw).option();
                return super.fromJson(json);
            }
        };
    }

    public float textureScale() {
        return switch (textureResolution.get()) {
            case "75%" -> .75f;
            case "50%" -> .5f;
            case "25%" -> .25f;
            case "12.5%" -> .125f;
            default -> 1f;
        };
    }

    public Matrix4f fitting() {
        return transform(offsetX.get(), offsetY.get(), offsetZ.get(),
                rotationX.get(), rotationY.get(), rotationZ.get(), scale.get(),
                pivotX.get(), pivotY.get(), pivotZ.get());
    }

    private static Matrix4f transform(float x, float y, float z, float rx, float ry, float rz,
                                      float scale, float px, float py, float pz) {
        float radians = (float) (Math.PI / 180);
        Matrix4f result = new Matrix4f().translation(x, y, z)
                .translate(px, py, pz)
                .rotateXYZ(rx * radians, ry * radians, rz * radians)
                .scale(scale).translate(-px, -py, -pz);
        if (!result.isFinite() || scale <= 0) throw new IllegalArgumentException("Invalid model fitting transform");
        return result;
    }

    @Override public void onDisable() { PlayerModels.invalidate(); }
}

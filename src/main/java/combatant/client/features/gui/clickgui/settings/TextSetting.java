/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.values.StringValue;
import combatant.client.config.values.FilePathValue;
import combatant.client.util.filedialog.NativeFileDialogService;
import combatant.client.util.logging.DebugLog;
import combatant.client.features.command.CommandOutput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;

import java.util.List;
import combatant.client.util.text.TextSelection;

// TODO: Bind the existing text value and validation to UiTextField or UiTextEditor. Preserve editor launch/commit semantics and remove manual focus, caret and renderer bridge handling
public class TextSetting extends Setting implements TextEditorOwner {

    private final StringValue value;
    private final UiState ui = new UiState();
    private static TextSetting mouseSelectionOwner;

    static void beginMouseSelection(TextSetting setting) { mouseSelectionOwner = setting; }

    public static void dragMouseSelection(float mouseX) {
        TextSetting owner = mouseSelectionOwner;
        if (owner != null && owner.ui.editing) UnifiedSettingRenderer.dragTextSelection(owner, mouseX);
    }

    public static void endMouseSelection() { mouseSelectionOwner = null; }

    public TextSetting(String name, StringValue value) {
        super(name, value);
        this.value = value;
    }

    @Override
    public void refreshFromValue() {
        UiState ui = this.ui;
        ui.editing = false;
        ui.editBuffer = "";
        ui.editCursor = 0;
        ui.editSelection.clear();
        ui.errorAnim = 0f;
        ui.textScroll = 0f;
        ui.cursorBlink = 0f;
        if (mouseSelectionOwner == this) mouseSelectionOwner = null;
    }

    private static String normalizeSingleLine(String text) {
        if (text == null) return "";
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        return normalized.replace('\n', ' ');
    }

    boolean isFilePath() { return value instanceof FilePathValue; }

    void chooseFile() {
        if (!(value instanceof FilePathValue path) || !isAvailable() || NativeFileDialogService.busy()) return;
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        long revision = value.revision();
        var parent = getParent();
        String extensions = String.join(", ", path.extensions());
        NativeFileDialogService.openFile(null, List.of(new NativeFileDialogService.Filter(
                extensions, path.extensions())), client::schedule).whenComplete((result, failure) -> client.schedule(() -> {
            if (value.revision() != revision || getParent() != parent || !isVisible() || !isAvailable()) return;
            if (failure != null) {
                reportFileDialogFailure(failure.toString());
            } else if (result.status() == NativeFileDialogService.Status.SELECTED) {
                applyEditorText(result.path().toString());
            } else if (result.status() != NativeFileDialogService.Status.CANCELLED
                    && result.status() != NativeFileDialogService.Status.BUSY) {
                reportFileDialogFailure(result.detail().isBlank() ? result.status().name() : result.detail());
            }
        }));
    }

    private static void reportFileDialogFailure(String detail) {
        DebugLog.warn("File selection failed: %s", detail);
        CommandOutput.error(I18n.get("setting.filePath.dialogFailed", detail));
    }

    UiState ui() {
        return ui;
    }

    @Override
    public void render(float x, float y, float w, float mx, float my) {
        SettingRendererBridge.render(this, x, y, w, mx, my);
    }

    @Override
    public void mouseClicked(double mx, double my, int button) {
        SettingRendererBridge.mouseClicked(this, mx, my, button);
    }

    @Override
    public void mouseReleased(double mx, double my, int button) {
        if (button == combatant.client.input.InputKeys.MOUSE_LEFT) endMouseSelection();
    }

    @Override
    public void mouseClickedOutside(double mx, double my, int button) {
        SettingRendererBridge.mouseClickedOutside(this, mx, my, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return SettingRendererBridge.keyPressed(this, keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        return SettingRendererBridge.charTyped(this, chr, modifiers);
    }

    @Override
    public float getHeight() {
        return SettingRendererBridge.getHeight(this);
    }

    @Override
    public void applyEditorText(String rawText) {
        String next = normalizeSingleLine(rawText);
        if (value.set(next).isApplied() && getParent() != null) getParent().saveConfig();
    }

    @Override
    public String getEditorText() {
        String current = value.get();
        return current == null ? "" : current;
    }

    @Override
    public boolean isSingleLine() {
        return true;
    }

    static final class UiState {
        final TextSelection editSelection = new TextSelection();
        float fieldX, fieldY, fieldW, fieldH;
        float browseEndX;
        float lastW;
        float textX, textY, textSize;
        float textVisibleW;
        float textScroll;
        float hoverAnim;
        float focusAnim;
        float errorAnim;
        float cursorBlink;
        boolean editing;
        String editBuffer = "";
        int editCursor;
    }
}

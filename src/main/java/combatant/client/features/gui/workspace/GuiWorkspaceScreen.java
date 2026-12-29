/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.workspace;

import combatant.client.config.MainConfig;
import combatant.client.features.gui.adapter.GuiApplicationFactory;
import combatant.client.features.gui.preview.VisualPreviewRegistry;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.hud.HudClimateSurface;
import combatant.client.features.gui.presentation.GuiSound;
import combatant.client.features.module.ModuleStateEvents;
import combatant.client.input.InputKeyCatalog;
import combatant.client.input.InputKeys;
import combatant.client.input.minecraft.CombatantTextInputBridge;
import combatant.client.input.minecraft.CombatantTextInputTarget;
import combatant.client.input.minecraft.MinecraftInputAdapter;
import combatant.client.render.engine.renderer.ui.runtime.input.UiKeyboardEvent;
import combatant.client.util.text.SingleLineTextInput;
import combatant.client.features.gui.application.GuiApplication;
import combatant.client.features.gui.domain.GuiInputSnapshot;
import combatant.client.features.gui.domain.GuiSurface;
import combatant.client.features.gui.presentation.GuiWorkspaceController;
import combatant.client.features.gui.mainmenu.CombatantMainMenuScreen;
import combatant.client.features.gui.mainmenu.MainMenuBackgroundRenderer;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiScrollEvent;
import combatant.client.render.engine.renderer.ui.runtime.render.UiProjectionMode;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderContext;
import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModule;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleHandle;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleId;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptRuntimeError;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.helpers.SystemCursor;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.resources.asset.AssetLoad;
import combatant.client.util.resources.asset.AssetLoadPhase;
import combatant.client.util.resources.asset.UiScriptAsset;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@UiScriptAsset("combatant:modules/clickgui/workspace")
public final class GuiWorkspaceScreen extends Screen {
    private static final UiScriptModuleId SCRIPT_ID =
            UiScriptModuleId.of("combatant:modules/clickgui/workspace");
    private static final UiScriptModuleHandle SCRIPT = new UiScriptModuleHandle(SCRIPT_ID);
    private static final CachedUiScriptRuntime.Reporter REPORTER = new CachedUiScriptRuntime.Reporter() {
        @Override
        public void reportRuntimeError(UiScriptModuleHandle handle, UiScriptRuntimeError error) {
            DebugLog.warnOnce("gui-workspace:runtime:" + error.phase(),
                    "GUI workspace script failed (%s): %s", error.phase(),
                    error.message() == null ? "unknown error" : error.message());
        }

        @Override
        public void reportRenderState(UiScriptModuleHandle handle, UiRuntime runtime, float width, float height) {
        }
    };

    private final Screen parent;
    private final GuiApplication app;
    private final GuiWorkspaceController controller;
    private final CachedUiScriptRuntime scripts = new CachedUiScriptRuntime(REPORTER, true);
    private final ModuleControls controls;
    private final ModuleTransitions transitions = new ModuleTransitions();
    private final SingleLineTextInput search = new SingleLineTextInput(80);
    private UiRuntime runtime;
    private ViewportContext viewport;
    private float mouseX;
    private float mouseY;
    private boolean closing;
    private boolean fading;
    private boolean releaseOnClose;
    private final CombatantTextInputTarget inputTarget = this::insertText;
    private final ModulePresentation presentation;
    private long closeAt;
    private boolean dirty = true;
    private long nextRefresh;
    private float lastWidth, lastHeight;
    private Map<String, Object> props = Map.of();
    private final CachedUiScriptRuntime.PropsFactory propsFactory = new CachedUiScriptRuntime.PropsFactory() {
        @Override
        public Map<String, ?> create() {
            return props;
        }

        @Override
        public boolean stableIdentity() {
            return true;
        }
    };
    private final Map<String, Map<String, ?>> patches = new HashMap<>();
    private String hint = "";
    private Map<String, String> hintPatch = Map.of("text", "");
    private boolean listEdit;
    private float layoutScale = 1;
    private static final List<ClickGuiIslandSections.Section> ISLAND_SECTIONS =
            List.of(new ClickGuiIslandSections.Section(GuiWorkspaceController.SECTION_MODULES, "Modules"));
    private String activeIslandSection = GuiWorkspaceController.SECTION_MODULES;

    public GuiWorkspaceScreen(Screen parent) {
        this(parent, GuiApplicationFactory.create());
    }

    GuiWorkspaceScreen(Screen parent, GuiApplication app) {
        super(Component.literal("Combatant Workspace"));
        this.parent = parent;
        this.app = app;
        this.controller = new GuiWorkspaceController(app);
        this.controls = new ModuleControls(app, controller);
        this.presentation = new ModulePresentation(controller, controls, transitions, search);
    }

    public static void open(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        ClientScreen.show(mc, new GuiWorkspaceScreen(parent));
        GuiSound.OPEN.feedback();
    }

    @AssetLoad(value = AssetLoadPhase.RELOAD, order = 550)
    public static void reloadScript(ResourceManager manager) {
        if (manager != null) SCRIPT.reloadIfChanged(manager);
    }

    public Screen parent() {
        return parent;
    }

    public GuiWorkspaceController controller() {
        return controller;
    }

    public GuiInputSnapshot inputSnapshot() {
        return new GuiInputSnapshot(GuiSurface.MAIN, activeIslandSection,
                controller.searchFocused() || controls.capturing() || controls.editing(), false, false);
    }

    public List<ClickGuiIslandSections.Section> islandSections() {
        return ISLAND_SECTIONS;
    }

    public String activeIslandSectionId() {
        return activeIslandSection;
    }

    public boolean selectIslandSection(String id) {
        if (id == null) return false;
        for (var section : ISLAND_SECTIONS) {
            if (section.id().equals(id)) {
                if (!activeIslandSection.equals(id)) {
                    activeIslandSection = id;
                    dirty = true;
                }
                return true;
            }
        }
        return false;
    }

    /** One while fully open, fading to zero during the workspace's close transition. */
    public float islandLifecycle() {
        if (closing) return 0f;
        if (!fading) return 1f;
        long remaining = closeAt - System.nanoTime();
        return Math.max(0f, Math.min(1f, remaining / 200_000_000f));
    }

    public void closeFromSession() {
        closeInternal(false);
    }

    public void animateClose(boolean releaseModule) {
        if (closing) return;
        releaseOnClose |= releaseModule;
        if (fading) return;
        fading = true;
        closeAt = System.nanoTime() + 200_000_000L;
        invalidateView();
        if (runtime == null) closeInternal(releaseOnClose);
    }

    private void invalidateView() {
        dirty = true;
        if (fading || closing || !controller.searchFocused() && !controls.editing()) {
            CombatantTextInputBridge.blur(inputTarget);
        } else if (!CombatantTextInputBridge.owns(inputTarget)) {
            CombatantTextInputBridge.focus(inputTarget, Math.round(mouseX), Math.round(mouseY),
                    Math.round(mouseX) + 1, Math.round(mouseY) + 22);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        if (fading && System.nanoTime() >= closeAt) {
            closeInternal(releaseOnClose);
            return;
        }
        ViewportContext.beginUnscaledLogical(context);
        SystemCursor.beginFrame(context);
        CombatantRenderSystem.ui().drawContext().beginLayer();
        try {
            viewport = ViewportContext.current();
            updatePointer(context.mouseX(), context.mouseY());
            float tickDelta = context.deltaTracker().getGameTimeDeltaTicks();
            if (parent instanceof CombatantMainMenuScreen) {
                MainMenuBackgroundRenderer.render(viewport.width(), viewport.height(), mouseX, mouseY);
                CombatantRenderSystem.ui().drawContext().backdrop().withLiquidGlassSceneSource(
                        UiBackdropRequest.SceneSource.CURRENT_TARGET, () -> renderWorkspace(context, tickDelta));
            } else {
                renderWorkspace(context, tickDelta);
            }
        } finally {
            SystemCursor.endFrame();
            CombatantRenderSystem.ui().drawContext().endLayer();
            ViewportContext.end(context);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context) {
        // Keep the world available as the glass backdrop.
    }

    private void renderWorkspace(GuiGraphicsExtractor context, float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) return;
        if (!SCRIPT.ensureLoaded(mc.getResourceManager())) {
            DebugLog.warnOnce("gui-workspace:load", "GUI workspace script failed to load: %s", SCRIPT.lastError());
            return;
        }
        if (SCRIPT.consumeChanged()) {
            scripts.reset();
            dirty = true;
            runtime = null;
        }
        if (SCRIPT.isRuntimeBlocked()) return;
        UiScriptModule module = SCRIPT.module();
        if (module == null) return;

        float viewWidth = viewport.width(), viewHeight = viewport.height();
        layoutScale = viewWidth / viewHeight < 1.32f
                ? Math.max(1f, Math.min(viewHeight / 1260f, viewWidth / 1080f)) : 1f;
        float width = viewWidth / layoutScale, height = viewHeight / layoutScale;
        long now = System.nanoTime();
        if (width != lastWidth || height != lastHeight) {
            lastWidth = width;
            lastHeight = height;
            transitions.reset();
            dirty = true;
        }
        if (runtime != null && controls.flushDrag(runtime.input().state().pressedNode())) dirty = true;
        // External changes (locale, theme, module state) do not all originate in this screen.
        if (dirty || now >= nextRefresh || controls.needsRefresh(now)) {
            var next = presentation.build(width, height, listEdit, fading);
            if (!next.equals(props)) {
                props = next;
            }
            dirty = false;
            nextRefresh = now + 250_000_000L;
            if (!controls.editing() && !controller.searchFocused()) CombatantTextInputBridge.blur(inputTarget);
        }
        var ready = scripts.bakeTracked(SCRIPT, module, "gui-workspace",
                width, height, BuiltinFontCatalog.ONEST_MEDIUM.renderer(),
                0.0f, 0.0f, width, height, propsFactory, () -> updatePatches(now), null);
        if (ready == null) return;
        if (runtime != ready) {
            runtime = ready;
            runtime.actions().register("workspace", event -> dispatch(event.ref().argument()));
        }
        LayoutRender2D.flushRenderer();
        HudClimateSurface.withEnabled(ModuleGlass.weather(), () -> runtime.render(new UiRenderContext(CombatantRenderSystem.ui().drawContext(),
                BuiltinFontCatalog.ONEST_MEDIUM.renderer(), context, tickDelta,
                UiProjectionMode.CURRENT, 1.0f).at(0, 0, layoutScale),
                () -> runtime.input().updateHover(runtime.root(), mouseX, mouseY)));
        LayoutRender2D.flushRenderer();
    }

    private boolean dispatch(String argument) {
        try {
            return performAction(argument);
        } finally {
            invalidateView();
        }
    }

    private boolean performAction(String argument) {
        if (fading) return false;
        if (argument.startsWith("preview:")) {
            String[] parts = argument.split(":", 3);
            return parts.length == 3 && VisualPreviewRegistry.openFor(parts[1], parts[2]);
        }
        if (argument.startsWith("filter:") && runtime != null) {
            String target = "groups:" + argument.substring("filter:".length());
            UiNode node = findNode(runtime.root(), target);
            if (node != null) transitions.selectGroup(node);
        }
        if (controls.action(argument)) return true;
        if (argument.equals("search:clear")) {
            search.clear();
            controls.resetActivity("search");
        }
        String action = "workspace:" + argument;
        if (argument.startsWith("module:toggle:")) {
            String id = argument.substring("module:toggle:".length());
            var before = app.catalog.module(id);
            if (!ModuleStateEvents.callWithToggleSoundSuppressed(() -> controller.handleAction(action))) return false;
            before.ifPresent(previous -> app.catalog.module(id)
                    .filter(current -> current.enabled() != previous.enabled())
                    .ifPresent(current -> (current.enabled() ? GuiSound.MODULE_ON_OPEN : GuiSound.MODULE_ON_CLOSE).feedback()));
            return true;
        }
        if (!controller.handleAction(action)) return false;
        if (argument.startsWith("setting:choice:")) {
            GuiSound.CHANGE_MODE.feedback();
        } else if (argument.startsWith("setting:toggle:")) {
            var key = SettingKey.parse(argument.substring("setting:toggle:".length()));
            if (app.catalog.setting(key).orElse(null) instanceof combatant.client.features.gui.domain.setting.BooleanSetting b) {
                GuiSound.booleanFeedback(b.value());
            }
        }
        return true;
    }

    private static UiNode findNode(UiNode node, String key) {
        if (node == null) return null;
        if (key.equals(node.key())) return node;
        for (UiNode child : node.children()) {
            UiNode found = findNode(child, key);
            if (found != null) return found;
        }
        return null;
    }

    private Map<String, Map<String, ?>> updatePatches(long now) {
        patches.clear();
        String hovered = runtime == null || runtime.input().state().hoveredNode() == null
                ? "" : runtime.input().state().hoveredNode().key();
        String message = (String) props.getOrDefault("statusText", "");
        if (message.isEmpty()) message = presentation.description(hovered);
        if (!message.equals(hint)) {
            hint = message;
            hintPatch = Map.of("text", hint);
        }
        patches.put("workspace:hint", hintPatch);
        controls.patch(runtime, patches, now);
        if (presentation.patchRows(runtime == null ? null : runtime.root(), patches, now)) dirty = true;
        transitions.patchOptions(runtime == null ? null : runtime.root(), patches, now);
        transitions.patchIndicators(patches);
        controls.patchColors(runtime, patches, hovered, now);
        return patches;
    }

    private void updatePointer(double x, double y) {
        if (viewport == null) return;
        mouseX = (float) (x * viewport.width() / Math.max(1, width));
        mouseY = (float) (y * viewport.height() / Math.max(1, height));
    }

    @Override
    public void mouseMoved(double x, double y) {
        updatePointer(x, y);
        if (runtime != null) {
            runtime.input().updateHover(runtime.root(), mouseX, mouseY);
            if (controller.searchFocused() && runtime.input().state().pressedNode() != null) {
                SingleLineTextInput.mouseMoved(mouseX / layoutScale);
                dirty = true;
            } else if (controls.selectingText()) {
                controls.mouseMoved(mouseX / layoutScale, mouseY / layoutScale);
                dirty = true;
            }
            if (controls.dragging()) controls.moveTo(mouseX / layoutScale, mouseY / layoutScale);
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent drag, double deltaX, double deltaY) {
        if (fading || runtime == null) return true;
        mouseMoved(drag.x(), drag.y());
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (fading || runtime == null) return true;
        updatePointer(click.x(), click.y());
        if (controls.capture(InputKeyCatalog.mouseEvent(click.button()), false)) {
            dirty = true;
            return true;
        }
        var hit = runtime.input().updateHover(runtime.root(), mouseX, mouseY);
        controls.commitOutside(hit.node());
        int button = pointerButton(click.button());
        if (button == 0 && hit.hit() && "workspace:search:hit".equals(hit.node().key())) {
            controller.focusSearch(true);
            search.beginDrag(mouseX / layoutScale, false);
        } else {
            controller.focusSearch(false);
            search.unfocus();
        }
        runtime.input().pointerDown(runtime.root(), new UiPointerEvent(mouseX, mouseY, button));
        if (button == 0 && hit.hit() && hit.node() == runtime.input().state().pressedNode()) {
            controls.press(hit.node(), mouseX / layoutScale, mouseY / layoutScale, hit.localX(), hit.localY());
        }
        invalidateView();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        updatePointer(click.x(), click.y());
        if (controls.capturing()) dirty = true;
        if (controls.capture(InputKeyCatalog.mouseEvent(click.button()), true)) return true;
        SingleLineTextInput.mouseReleased();
        boolean wasDragging = controls.dragging();
        if (runtime != null && controls.flushDrag(runtime.input().state().pressedNode())) dirty = true;
        controls.release();
        if (wasDragging) dirty = true;
        if (runtime != null) {
            runtime.input().pointerUp(runtime.root(), new UiPointerEvent(mouseX, mouseY, pointerButton(click.button())));
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontalAmount, double verticalAmount) {
        updatePointer(x, y);
        if (runtime != null) {
            if (runtime.input().state().pressedNode() != null) return true;
            var hover = runtime.input().updateHover(runtime.root(), mouseX, mouseY).node();
            boolean groups = false;
            for (var node = hover; node != null; node = node.parent()) {
                if (node.key() != null && node.key().startsWith("groups:")) {
                    groups = true;
                    break;
                }
            }
            if (runtime.input().scroll(runtime.root(), groups
                    ? new UiScrollEvent(mouseX, mouseY, horizontalAmount - verticalAmount, 0)
                    : new UiScrollEvent(mouseX, mouseY, horizontalAmount, -verticalAmount))) GuiSound.SCROLL.feedback();
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        try {
            return handleKey(input);
        } finally {
            invalidateView();
        }
    }

    private boolean handleKey(KeyEvent input) {
        if (fading) return true;
        int key = input.key();
        int modifiers = MinecraftInputAdapter.modifiers(input).mask();
        if (controls.capture(MinecraftInputAdapter.key(input), false) || controls.key(key, input.shortcutKey(), modifiers)) return true;
        if (input.hasControlDownWithQuirk() && (key == InputKeys.F || input.shortcutKey() == 'f')) {
            if (controller.searchFocused()) closeSearch();
            else {
                controller.focusSearch(true);
                search.selectAll();
            }
            return true;
        }
        if (controller.searchFocused()) {
            if (key == InputKeys.ESCAPE) closeSearch();
            else if (key == InputKeys.ENTER || key == InputKeys.KP_ENTER) {
                controller.focusSearch(false);
                search.unfocus();
            } else {
                String before = search.text();
                search.keyPressed(key, input.shortcutKey(), modifiers);
                if (!search.text().equals(before)) controls.touch("search");
                controller.setSearch(search.text());
            }
            return true;
        }
        if (key == InputKeys.ESCAPE) {
            if (controls.collapse()) return true;
            if (!controller.searchQuery().isEmpty()) {
                search.clear();
                controls.resetActivity("search");
                controller.setSearch("");
            } else if (!controller.backFromSettings(hoveredCategory())) onClose();
            return true;
        }
        if (key == InputKeys.E) {
            listEdit = true;
            return true;
        }
        if (key == InputKeys.H && MinecraftInputAdapter.modifiers(input).alt()) {
            var config = MainConfig.get();
            config.setClickGuiModulesHintsEnabled(!config.isClickGuiModulesHintsEnabled());
            return true;
        }
        var focus = runtime == null ? null : runtime.input().state().focusedNode();
        if (focus != null && controls.adjust(focus.events().get("click"), key)) return true;
        if (runtime != null && runtime.input().state().hoveredNode() != null
                && controls.adjust(runtime.input().state().hoveredNode().events().get("click"), key)) return true;
        if (controls.adjustSticky(key)) return true;
        if (runtime != null && (key == InputKeys.UP || key == InputKeys.DOWN)
                && runtime.input().scroll(runtime.root(), new UiScrollEvent(mouseX, mouseY, 0,
                        key == InputKeys.UP ? -1 : 1))) return true;
        if (runtime != null && runtime.input().keyDown(runtime.root(),
                new UiKeyboardEvent(key, input.shortcutKey(), modifiers))) return true;
        return super.keyPressed(input);
    }

    private void closeSearch() {
        search.clear();
        search.unfocus();
        controls.resetActivity("search");
        controller.setSearch("");
        controller.focusSearch(false);
    }

    private String hoveredCategory() {
        if (runtime == null) return null;
        for (var node = runtime.input().state().hoveredNode(); node != null; node = node.parent()) {
            if (node.key() != null && node.key().startsWith("category:")) return node.key().split(":")[1];
        }
        return null;
    }

    @Override
    public boolean keyReleased(KeyEvent input) {
        if (listEdit || controls.capturing()) dirty = true;
        if (input.key() == InputKeys.E) listEdit = false;
        return controls.capture(MinecraftInputAdapter.key(input), true) || super.keyReleased(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (Character.isISOControl(input.codepoint())) return false;
        return insertText(new String(Character.toChars(input.codepoint())));
    }

    private boolean insertText(String text) {
        if (fading || closing || text == null || text.isEmpty()) return false;
        dirty = true;
        if (controls.type(text)) return true;
        if (!controller.searchFocused()) return false;
        String before = search.text();
        search.insert(text);
        if (!search.text().equals(before)) controls.touch("search");
        controller.setSearch(search.text());
        return true;
    }

    @Override
    public void onClose() {
        if (fading) return;
        GuiSound.CLOSE.feedback();
        animateClose(true);
    }

    private void closeInternal(boolean releaseModule) {
        if (closing) return;
        closing = true;
        release();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && ClientScreen.current() == this) ClientScreen.show(mc, parent);
        if (releaseModule) {
            try {
                app.modules.setEnabled("clickgui", false);
            } catch (RuntimeException failure) {
                DebugLog.warnOnce("gui-workspace:disable", "Could not release ClickGui module after closing workspace", failure);
            }
        }
    }

    @Override
    public void removed() {
        release();
        super.removed();
    }

    private void release() {
        listEdit = false;
        SystemCursor.reset();
        CombatantTextInputBridge.blur(inputTarget);
        transitions.reset();
        dirty = true;
        search.unfocus();
        controls.reset();
        scripts.reset();
        runtime = null;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static int pointerButton(int button) {
        return button == InputKeys.MOUSE_LEFT ? 0
                : button == InputKeys.MOUSE_RIGHT ? 1
                : button == InputKeys.MOUSE_MIDDLE ? 2 : button;
    }
}

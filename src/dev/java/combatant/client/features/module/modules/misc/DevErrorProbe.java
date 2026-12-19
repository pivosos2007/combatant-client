/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;

import combatant.client.features.gui.diagnostics.FailureText;
import combatant.client.runtime.error.FailureIsolation;

import combatant.client.config.SettingDef;
import combatant.client.config.SettingId;
import combatant.client.config.model.SettingFailure;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.ModeValue;
import combatant.client.events.Event;
import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.gui.chat.actions.ChatMessageActions;
import combatant.client.features.gui.chat.actions.MessageActionRegistry;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureRegistry;
import combatant.client.runtime.CombatantBuild;
import net.minecraft.client.Minecraft;

/** Failing, resource-free diagnostic fixture. Dev source set only. */
@ModuleInfo(id = "deverrorprobe", displayName = "ErrorHandler Probe", category = ModuleCategory.MISC,
        description = "module.deverrorprobe.description")
public final class DevErrorProbe extends Module {
    @SettingId("scenario") private final ModeValue scenario = new ModeValue("devErrorScenario", "Tick",
            "Tick", "Event", "Setting", "Component", "Enable", "Cleanup", "Recovery");
    @SettingId("trigger") private final BooleanValue trigger = new BooleanValue("devErrorTrigger", false);
    @SettingId("probe_setting") private final BooleanValue probeSetting = new BooleanValue("devErrorSetting", false);
    private final Object componentKey = new Object();
    private boolean failNextEnable;
    private boolean failNextCleanup;
    private boolean eventArmed;
    private int healthyTicks;
    private final MessageActionRegistry.Registration diagnosticActions;

    public DevErrorProbe() {
        if (!CombatantBuild.isDevelopmentBuild())
            throw new IllegalStateException("DevErrorProbe requires a Combatant dev build");
        diagnosticActions = ChatMessageActions.register("combatant.devprobe", new MessageActionRegistry.Provider() {
            private FailureRegistry.Failure resolve(MessageActionRegistry.Context context) {
                if (!"combatant:error".equals(context.type())) return null;
                try { return ErrorHandler.byId(Long.parseLong(context.data("failureId"))); }
                catch (NumberFormatException | NullPointerException e) { return null; }
            }
            @Override public java.util.List<MessageActionRegistry.Action> actions(MessageActionRegistry.Context context) {
                FailureRegistry.Failure f = resolve(context);
                if (f == null || f.scope() != FailureRegistry.Scope.MODULE || !name().equals(f.component()))
                    return java.util.List.of();
                return java.util.List.of(new MessageActionRegistry.Action("reset", FailureText.tr("dev.action.reset"),
                        MessageActionRegistry.Tone.DANGER, ErrorHandler.failure(DevErrorProbe.this) != null));
            }
            @Override public void execute(MessageActionRegistry.Context context, String actionId) {
                FailureRegistry.Failure f = resolve(context);
                if ("reset".equals(actionId) && f != null && name().equals(f.component())
                        && ErrorHandler.failure(DevErrorProbe.this) != null) resetFixture();
            }
        });
    }
    @Override public void onEnable() {
        if (failNextEnable) {
            failNextEnable = false;
            throw new IllegalStateException("DEVELOPMENT TEST: enable/recovery failure");
        }
    }
    @Override public void onDisable() {
        trigger.set(false);
        eventArmed = false;
        if (failNextCleanup) {
            failNextCleanup = false;
            throw new IllegalStateException("DEVELOPMENT TEST: cleanup failure");
        }
    }
    @Override public void onTick() {
        healthyTicks++;
        if (!trigger.get()) return;
        trigger.set(false); // Consume before executing; never an automatic crash loop.
        if ("Tick".equals(scenario.get()))
            throw new IllegalStateException("DEVELOPMENT TEST: module tick failure");
        runScenario(scenario.get());
    }
    @EventHandler public void onProbe(ProbeEvent event) {
        if (eventArmed) {
            eventArmed = false;
            throw new IllegalStateException("DEVELOPMENT TEST: EventBus handler failure");
        }
    }
    public static final class ProbeEvent extends Event { }

    /** Called by the dev-only command or the module's one-shot setting. */
    public void runScenario(String requested) {
        Minecraft mc = Minecraft.getInstance();
        if (!CombatantBuild.isDevelopmentBuild() || mc == null || !mc.isSameThread()) return;
        if (requested == null) return;
        switch (requested.toLowerCase(java.util.Locale.ROOT)) {
            case "tick" -> {
                if (!isEnabled()) { CommandOutput.warning(FailureText.tr("dev.enable_first")); return; }
                // The UI trigger is consumed by onTick; command execution routes through the same module boundary.
                scenario.set("Tick");
                trigger.set(true);
            }
            case "event" -> {
                if (!isEnabled()) { CommandOutput.warning(FailureText.tr("dev.enable_first")); return; }
                eventArmed = true;
                Events.BUS.post(new ProbeEvent());
            }
            case "setting" -> {
                ConfigValue<?> value = getSettingDefs().stream()
                        .filter(def -> "probe_setting".equals(def.id()))
                        .map(SettingDef::value)
                        .findFirst()
                        .orElse(null);
                if (value != null) {
                    SettingFailure.report(value, "dev-test",
                            new IllegalStateException("DEVELOPMENT TEST: setting callback failure"));
                }
            }
            case "component" -> FailureIsolation.reportComponent(componentKey, "DevErrorProbe component", "dev-test",
                    new IllegalStateException("DEVELOPMENT TEST: isolated component failure"));
            case "enable" -> {
                trigger.set(false);
                if (ErrorHandler.blocked(this)) { CommandOutput.warning(FailureText.tr("dev.reset_first")); return; }
                if (isEnabled()) setEnabled(false);
                failNextEnable = true;
                setEnabled(true);
            }
            case "cleanup" -> {
                if (!isEnabled()) { CommandOutput.warning(FailureText.tr("dev.enable_first")); return; }
                failNextCleanup = true;
                throw new IllegalStateException("DEVELOPMENT TEST: failure followed by failing cleanup");
            }
            case "recovery" -> {
                if (ErrorHandler.failure(this) == null) { CommandOutput.warning(FailureText.tr("dev.fail_first")); return; }
                failNextEnable = true;
                FailureIsolation.retryModule(this);
            }
            default -> CommandOutput.warning(FailureText.tr("dev.unknown_scenario", requested));
        }
    }
    public void armScenario(String name) {
        if (!isEnabled()) { CommandOutput.warning(FailureText.tr("dev.enable_first")); return; }
        scenario.set(name);
        trigger.set(true);
    }
    public void armTick() {
        if (!isEnabled()) { CommandOutput.warning(FailureText.tr("dev.enable_first")); return; }
        scenario.set("Tick");
        trigger.set(true);
    }
    public void resetFixture() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isSameThread()) return;
        trigger.set(false);
        failNextEnable = false;
        failNextCleanup = false;
        eventArmed = false;
        // This fixture owns no GPU/native resources. Explicit dev reset is allowed after failed cleanup.
        FailureIsolation.drain();
        if (ErrorHandler.failure(this) != null) {
            if (isLifecycleEnabled()) quarantineAfterFailure();
        } else if (isEnabled()) setEnabled(false);
        if (!isLifecycleEnabled()) FailureIsolation.unregister(this);
        for (ConfigValue<?> value : getConfigValues()) {
            if (ErrorHandler.failure(value) != null) SettingFailure.unregister(value);
        }
        FailureIsolation.unregister(componentKey);
        CommandOutput.success(FailureText.tr("dev.reset"));
    }
    public void status() {
        FailureRegistry.Failure f = ErrorHandler.failure(this);
        CommandOutput.send(FailureText.tr("dev.status", isEnabled(), healthyTicks,
                f == null ? FailureText.tr("dev.none") : "#" + f.id() + " " + FailureText.state(f.state()),
                FailureIsolation.canRetryModule(this)));
        for (ConfigValue<?> value : getConfigValues()) {
            FailureRegistry.Failure sf = ErrorHandler.failure(value);
            if (sf != null) CommandOutput.warning(FailureText.tr("dev.setting_status", value.getName(), sf.id(), FailureText.state(sf.state())));
        }
    }
}

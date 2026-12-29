/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.jtracy.TracyClient;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandAction;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.profiling.CaptureSink;
import combatant.client.profiling.ProfilerBootstrap;
import combatant.client.runtime.RuntimeGate;
import combatant.profiling.agent.TraceBridge;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.time.Instant;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

@CommandInfo(id = "profiler", aliases = "prof",
        descriptionKey = "command.profiler.description")
public final class ProfilerCommand implements ClientCommand {
    @Override
    public boolean isAvailable() {
        return RuntimeGate.canRunClientLogic();
    }

    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        if (ProfilerBootstrap.unavailable()) {
            CommandAction missing = ctx -> CommandOutput.send(Component.translatable("command.profiler.agent_missing"));
            return executes(root.then(executes(argument("args", CommandArguments.greedyString()), missing)), missing);
        }
        return new ProfilerCommandActions().declaration(root);
    }
}

// Verification of these methods resolves the agent's bootstrap classes before the first command runs.
final class ProfilerCommandActions {
    private static boolean lifecycleInstalled;
    private static boolean running;

    private interface ProfilerAction {
        void run(TraceBridge.Controller controller, CommandContext ctx);
    }

    LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        root.then(literal("trace").then(tracePrefix()));
        root.then(regionBranch());
        root.then(drawsBranch());
        root.then(jsBranch());
        root.then(executes(literal("overview"), guarded(this::overview)).then(overviewSeconds()));
        root.then(armBranch());
        root.then(executes(literal("trigger"), guarded((controller, ctx) -> CommandOutput.send(controller.trigger()))));
        root.then(executes(literal("status"), guarded((controller, ctx) -> CommandOutput.send(controller.status()))));
        root.then(executes(literal("stop"), guarded((controller, ctx) -> CommandOutput.send(controller.requestStop()))));
        return executes(root, ctx -> sendUsage());
    }

    private RequiredArgumentBuilder<CommandContext, String> tracePrefix() {
        RequiredArgumentBuilder<CommandContext, String> thread = executes(
                argument("threadFilter", CommandArguments.string()), guarded(this::trace));
        RequiredArgumentBuilder<CommandContext, Integer> js = executes(
                argument("jsProfiles", CommandArguments.integer()), guarded(this::trace));
        js.then(thread);
        RequiredArgumentBuilder<CommandContext, String> gpu = executes(
                argument("gpuMode", CommandArguments.choice("off", "gpu", "js", "all")), guarded(this::trace));
        gpu.then(js);
        RequiredArgumentBuilder<CommandContext, Integer> frames = executes(
                argument("frames", CommandArguments.integer()), guarded(this::trace));
        frames.then(gpu);
        RequiredArgumentBuilder<CommandContext, Integer> seconds = executes(
                argument("seconds", CommandArguments.integer()), guarded(this::trace));
        seconds.then(frames);
        RequiredArgumentBuilder<CommandContext, Long> budget = executes(
                argument("budget", CommandArguments.longValue()), guarded(this::trace));
        budget.then(seconds);
        RequiredArgumentBuilder<CommandContext, Integer> depth = executes(
                argument("depth", CommandArguments.integer()), guarded(this::trace));
        depth.then(budget);
        RequiredArgumentBuilder<CommandContext, String> traceRoot = executes(
                argument("root", CommandArguments.string()), guarded(this::trace));
        traceRoot.then(depth);
        RequiredArgumentBuilder<CommandContext, String> prefix = executes(
                argument("prefix", CommandArguments.string()), guarded(this::trace));
        prefix.then(traceRoot);
        return prefix;
    }

    private LiteralArgumentBuilder<CommandContext> regionBranch() {
        RequiredArgumentBuilder<CommandContext, String> regionRoot = argument("root", CommandArguments.string());
        regionRoot.then(regionMode("lines", true, TraceBridge.RegionMode.LINES));
        regionRoot.then(regionMode("insns", true, TraceBridge.RegionMode.INSTRUCTIONS));
        regionRoot.then(regionMode("blocks", false, TraceBridge.RegionMode.BLOCKS));
        regionRoot.then(regionMode("calls", false, TraceBridge.RegionMode.CALLS));
        return literal("region").then(regionRoot);
    }

    private LiteralArgumentBuilder<CommandContext> regionMode(String name, boolean range, TraceBridge.RegionMode mode) {
        CommandAction action = guarded((controller, ctx) -> region(controller, ctx, mode, range));
        RequiredArgumentBuilder<CommandContext, Integer> seconds = regionSeconds(action);
        LiteralArgumentBuilder<CommandContext> branch = literal(name);
        if (!range) {
            branch = executes(branch, action);
            branch.then(seconds);
            return branch;
        }
        RequiredArgumentBuilder<CommandContext, Integer> last = executes(
                argument("last", CommandArguments.integer()), action);
        last.then(seconds);
        RequiredArgumentBuilder<CommandContext, Integer> first = argument("first", CommandArguments.integer());
        first.then(last);
        branch.then(first);
        return branch;
    }

    private RequiredArgumentBuilder<CommandContext, Integer> regionSeconds(CommandAction action) {
        RequiredArgumentBuilder<CommandContext, String> prefix = executes(
                argument("prefix", CommandArguments.string()), action);
        RequiredArgumentBuilder<CommandContext, String> thread = executes(
                argument("threadFilter", CommandArguments.string()), action);
        thread.then(prefix);
        RequiredArgumentBuilder<CommandContext, Long> budget = executes(
                argument("budget", CommandArguments.longValue()), action);
        budget.then(thread);
        RequiredArgumentBuilder<CommandContext, Integer> seconds = executes(
                argument("seconds", CommandArguments.integer()), action);
        seconds.then(budget);
        return seconds;
    }

    private LiteralArgumentBuilder<CommandContext> drawsBranch() {
        RequiredArgumentBuilder<CommandContext, String> thread = executes(
                argument("threadFilter", CommandArguments.string()), guarded(this::draws));
        RequiredArgumentBuilder<CommandContext, Long> budget = executes(
                argument("budget", CommandArguments.longValue()), guarded(this::draws));
        budget.then(thread);
        RequiredArgumentBuilder<CommandContext, Integer> seconds = executes(
                argument("seconds", CommandArguments.integer()), guarded(this::draws));
        seconds.then(budget);
        RequiredArgumentBuilder<CommandContext, Integer> frames = executes(
                argument("frames", CommandArguments.integer()), guarded(this::draws));
        frames.then(seconds);
        LiteralArgumentBuilder<CommandContext> draws = executes(literal("draws"), guarded(this::draws));
        draws.then(frames);
        return draws;
    }

    private LiteralArgumentBuilder<CommandContext> jsBranch() {
        RequiredArgumentBuilder<CommandContext, String> thread = executes(
                argument("threadFilter", CommandArguments.string()), guarded(this::js));
        RequiredArgumentBuilder<CommandContext, String> gpu = executes(
                argument("gpuMode", CommandArguments.choice("off", "gpu")), guarded(this::js));
        gpu.then(thread);
        RequiredArgumentBuilder<CommandContext, Integer> profiles = executes(
                argument("profiles", CommandArguments.integer()), guarded(this::js));
        profiles.then(gpu);
        RequiredArgumentBuilder<CommandContext, Integer> seconds = executes(
                argument("seconds", CommandArguments.integer()), guarded(this::js));
        seconds.then(profiles);
        RequiredArgumentBuilder<CommandContext, Integer> frames = executes(
                argument("frames", CommandArguments.integer()), guarded(this::js));
        frames.then(seconds);
        LiteralArgumentBuilder<CommandContext> js = executes(literal("js"), guarded(this::js));
        js.then(frames);
        return js;
    }

    private RequiredArgumentBuilder<CommandContext, Integer> overviewSeconds() {
        return executes(argument("seconds", CommandArguments.integer()), guarded(this::overview));
    }

    private LiteralArgumentBuilder<CommandContext> armBranch() {
        RequiredArgumentBuilder<CommandContext, String> thread = executes(
                argument("threadFilter", CommandArguments.string()), guarded(this::arm));
        RequiredArgumentBuilder<CommandContext, Integer> postFrames = executes(
                argument("postFrames", CommandArguments.integer()), guarded(this::arm));
        postFrames.then(thread);
        RequiredArgumentBuilder<CommandContext, Integer> jsProfiles = executes(
                argument("jsProfiles", CommandArguments.integer()), guarded(this::arm));
        jsProfiles.then(postFrames);
        RequiredArgumentBuilder<CommandContext, Integer> depth = executes(
                argument("depth", CommandArguments.integer()), guarded(this::arm));
        depth.then(jsProfiles);
        RequiredArgumentBuilder<CommandContext, Long> budget = executes(
                argument("budget", CommandArguments.longValue()), guarded(this::arm));
        budget.then(depth);
        RequiredArgumentBuilder<CommandContext, String> gpu = executes(
                argument("gpuMode", CommandArguments.choice("off", "gpu", "js", "all")), guarded(this::arm));
        gpu.then(budget);
        RequiredArgumentBuilder<CommandContext, Integer> wait = executes(
                argument("wait", CommandArguments.integer()), guarded(this::arm));
        wait.then(gpu);
        RequiredArgumentBuilder<CommandContext, Integer> post = executes(
                argument("post", CommandArguments.integer()), guarded(this::arm));
        post.then(wait);
        RequiredArgumentBuilder<CommandContext, Integer> pre = executes(
                argument("pre", CommandArguments.integer()), guarded(this::arm));
        pre.then(post);
        RequiredArgumentBuilder<CommandContext, Double> threshold = executes(
                argument("threshold", CommandArguments.doubleValue()), guarded(this::arm));
        threshold.then(pre);
        RequiredArgumentBuilder<CommandContext, String> prefix = executes(
                argument("prefix", CommandArguments.string()), guarded(this::arm));
        prefix.then(threshold);
        LiteralArgumentBuilder<CommandContext> arm = executes(literal("arm"), guarded(this::arm));
        arm.then(prefix);
        return arm;
    }

    private CommandAction guarded(ProfilerAction action) {
        return ctx -> {
            if (!RuntimeGate.canRunClientLogic()) return;
            try {
                action.run(TraceBridge.controller(), ctx);
            } catch (LinkageError failure) {
                CommandOutput.send(Component.translatable("command.profiler.agent_missing"));
            } catch (RuntimeException failure) {
                CommandOutput.send(Component.translatable("command.profiler.error", String.valueOf(failure.getMessage())));
            }
        };
    }

    private void trace(TraceBridge.Controller controller, CommandContext ctx) {
        String prefix = ctx.string("prefix");
        if (prefix == null) return;
        String root = ctx.string("root");
        String rootClass = null;
        String rootMethod = null;
        String descriptor = null;
        if (root != null && !root.equals("-")) {
            int hash = root.indexOf('#');
            if (hash < 1 || hash == root.length() - 1) throw new IllegalArgumentException("Root: class#method(descriptor)");
            rootClass = root.substring(0, hash);
            rootMethod = root.substring(hash + 1);
            int paren = rootMethod.indexOf('(');
            if (paren >= 0) {
                descriptor = rootMethod.substring(paren);
                rootMethod = rootMethod.substring(0, paren);
            }
        }
        int depth = ctx.integer("depth", 8);
        long budget = ctx.longValue("budget", 100_000L);
        int seconds = ctx.integer("seconds", 30);
        int frames = ctx.integer("frames", 0);
        String gpuMode = ctx.string("gpuMode");
        if (gpuMode == null) gpuMode = "off";
        boolean gpu = gpuMode.equals("gpu") || gpuMode.equals("all");
        int jsProfiles = gpuMode.equals("js") || gpuMode.equals("all") ? ctx.integer("jsProfiles", 64) : 0;
        var selection = new TraceBridge.Selection(prefix, rootClass, rootMethod, descriptor, depth, budget,
                null, TraceBridge.ThreadFilter.parse(ctx.string("threadFilter")));
        var options = new TraceBridge.CaptureOptions(capturePath("trace"), seconds, frames, gpu, false, jsProfiles);
        TracyClient.load();
        if (!TracyClient.isAvailable()) throw new IllegalStateException("Tracy unavailable");
        TracyClient.reportAppInfo("Combatant unified profiler");
        installLifecycle();
        running = true;
        CommandOutput.send(controller.trace(selection, options, new CaptureSink(selection, options)));
    }

    private void region(TraceBridge.Controller controller,
                        CommandContext ctx,
                        TraceBridge.RegionMode regionMode,
                        boolean range) {
        String root = ctx.string("root");
        int hash = root.indexOf('#'), paren = root.indexOf('(', hash + 1);
        if (hash < 1 || paren <= hash + 1) throw new IllegalArgumentException("Region root: class#method(JVM descriptor)");
        String rootClass = root.substring(0, hash), rootMethod = root.substring(hash + 1, paren), descriptor = root.substring(paren);
        int first = range ? ctx.integer("first", 0) : 0;
        int last = range ? ctx.integer("last", 0) : 0;
        int seconds = ctx.integer("seconds", 10);
        long budget = ctx.longValue("budget", 100_000L);
        var filter = TraceBridge.ThreadFilter.parse(ctx.string("threadFilter"));
        String prefix = ctx.string("prefix");
        if (prefix == null) prefix = rootClass;
        var selection = new TraceBridge.Selection(prefix, rootClass, rootMethod, descriptor, 8, budget,
                new TraceBridge.RegionSelection(regionMode, first, last), filter);
        var options = new TraceBridge.CaptureOptions(capturePath("region"), seconds, 0, false, false, 0);
        TracyClient.load();
        if (!TracyClient.isAvailable()) throw new IllegalStateException("Tracy unavailable");
        TracyClient.reportAppInfo("Combatant bytecode regions");
        installLifecycle();
        running = true;
        CommandOutput.send(controller.trace(selection, options, new CaptureSink(selection, options)));
    }

    private void draws(TraceBridge.Controller controller, CommandContext ctx) {
        int frames = ctx.integer("frames", 120);
        int seconds = ctx.integer("seconds", 20);
        long budget = ctx.longValue("budget", 100_000L);
        var selection = new TraceBridge.Selection("com.mojang.renderpearl", null, null, null, 8, budget,
                null, TraceBridge.ThreadFilter.parse(ctx.string("threadFilter")));
        var options = new TraceBridge.CaptureOptions(capturePath("draws"), seconds, frames, true, true, 0);
        TracyClient.load();
        if (!TracyClient.isAvailable()) throw new IllegalStateException("Tracy unavailable");
        TracyClient.reportAppInfo("Combatant native GPU inspection");
        installLifecycle();
        running = true;
        CommandOutput.send(controller.trace(selection, options, new CaptureSink(selection, options)));
    }

    private void js(TraceBridge.Controller controller, CommandContext ctx) {
        int frames = ctx.integer("frames", 120);
        int seconds = ctx.integer("seconds", 20);
        int profiles = ctx.integer("profiles", 64);
        if (profiles < 1 || profiles > 256) throw new IllegalArgumentException("JS profile limit: 1–256");
        String gpuMode = ctx.string("gpuMode");
        if (gpuMode == null) gpuMode = "off";
        var selection = new TraceBridge.Selection("combatant.client.render.engine.renderer.ui.runtime.script", null, null, null, 16, 200_000,
                null, TraceBridge.ThreadFilter.parse(ctx.string("threadFilter")));
        var options = new TraceBridge.CaptureOptions(capturePath("js"), seconds, frames, gpuMode.equals("gpu"), false, profiles);
        TracyClient.load();
        if (!TracyClient.isAvailable()) throw new IllegalStateException("Tracy unavailable");
        TracyClient.reportAppInfo("Combatant V8 inspection");
        installLifecycle();
        running = true;
        CommandOutput.send(controller.trace(selection, options, new CaptureSink(selection, options)));
    }

    private void arm(TraceBridge.Controller controller, CommandContext ctx) {
        String prefix = ctx.string("prefix");
        if (prefix == null) prefix = "combatant.client";
        Double thresholdValue = ctx.argument("threshold", Double.class);
        double threshold = thresholdValue == null ? 16.0 : thresholdValue;
        if (!Double.isFinite(threshold) || threshold < 1 || threshold > 60_000) {
            throw new IllegalArgumentException("Frame threshold: 1–60000 ms");
        }
        int pre = ctx.integer("pre", 10);
        int post = ctx.integer("post", 5);
        int wait = ctx.integer("wait", 120);
        String mode = ctx.string("gpuMode");
        if (mode == null) mode = "gpu";
        long budget = ctx.longValue("budget", 200_000L);
        int depth = ctx.integer("depth", 8);
        int profiles = mode.equals("js") || mode.equals("all") ? ctx.integer("jsProfiles", 64) : 0;
        int postFrames = ctx.integer("postFrames", 0);
        var selection = new TraceBridge.Selection(prefix, null, null, null, depth, budget,
                null, TraceBridge.ThreadFilter.parse(ctx.string("threadFilter")));
        var trigger = new TraceBridge.TriggerOptions(Math.round(threshold * 1_000_000), pre, wait);
        var options = new TraceBridge.CaptureOptions(capturePath("arm"), post, postFrames,
                mode.equals("gpu") || mode.equals("all"), false, profiles, trigger);
        TracyClient.load();
        if (!TracyClient.isAvailable()) throw new IllegalStateException("Tracy unavailable");
        TracyClient.reportAppInfo("Combatant triggered capture");
        installLifecycle();
        running = true;
        CommandOutput.send(controller.trace(selection, options, new CaptureSink(selection, options)));
    }

    private void overview(TraceBridge.Controller controller, CommandContext ctx) {
        int seconds = ctx.integer("seconds", 30);
        Path output = capturePath("overview");
        installLifecycle();
        running = true;
        CommandOutput.send(controller.overview(output, seconds));
    }

    private static void installLifecycle() {
        if (lifecycleInstalled) return;
        lifecycleInstalled = true;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!running) return;
            if (!RuntimeGate.canRunClientLogic()) {
                stopIfRunning();
                return;
            }
            try {
                running = TraceBridge.controller().poll();
            } catch (RuntimeException | LinkageError failure) {
                running = false;
                CommandOutput.send(Component.translatable("command.profiler.error", String.valueOf(failure.getMessage())));
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> stopIfRunning());
    }

    private static void stopIfRunning() {
        if (!running) return;
        try {
            TraceBridge.controller().stop();
        } finally {
            running = false;
        }
    }

    private static Path capturePath(String kind) {
        return Path.of("combatant", "profiling", kind + "-" + Instant.now().toEpochMilli()
                + "-" + java.util.UUID.randomUUID() + ".jfr");
    }

    private static void sendUsage() {
        CommandOutput.send(Component.translatable("command.profiler.usage"));
    }
}

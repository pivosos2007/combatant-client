/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.jtracy.TracyClient;
import combatant.client.features.command.ClientCommand;
import combatant.client.profiling.CaptureSink;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.runtime.RuntimeGate;
import combatant.profiling.agent.TraceBridge;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

@CommandInfo(id = "profiler", aliases = "prof", usage = "@profiler trace|region|draws|js|overview|arm|trigger|status|stop ...",
        descriptionKey = "command.profiler.description")
public final class ProfilerCommand implements ClientCommand {
    private static boolean lifecycleInstalled;
    private static boolean running;

    @Override public boolean isAvailable() { return RuntimeGate.canRunClientLogic(); }

    @Override public boolean execute(CommandContext ctx) {
        if (!isAvailable()) return true;
        try {
            TraceBridge.Controller controller = TraceBridge.controller();
            String action = ctx.arg(0);
            if (action == null) { sendUsage(); return true; }
            switch (action) {
                case "trace" -> {
                    String prefix = ctx.arg(1);
                    if (prefix == null) { sendUsage(); return true; }
                    String root = ctx.arg(2);
                    String rootClass = null, rootMethod = null, descriptor = null;
                    if (root != null && !root.equals("-")) {
                        int hash = root.indexOf('#');
                        if (hash < 1 || hash == root.length() - 1) throw new IllegalArgumentException("Root: class#method(descriptor)");
                        rootClass = root.substring(0, hash);
                        rootMethod = root.substring(hash + 1);
                        int paren = rootMethod.indexOf('(');
                        if (paren >= 0) { descriptor = rootMethod.substring(paren); rootMethod = rootMethod.substring(0, paren); }
                    }
                    int depth = ctx.arg(3) == null ? 8 : Integer.parseInt(ctx.arg(3));
                    long budget = ctx.arg(4) == null ? 100_000 : Long.parseLong(ctx.arg(4));
                    int seconds = ctx.arg(5) == null ? 30 : Integer.parseInt(ctx.arg(5));
                    int frames = ctx.arg(6) == null ? 0 : Integer.parseInt(ctx.arg(6));
                    String gpuMode = ctx.arg(7) == null ? "off" : ctx.arg(7);
                    if (!List.of("off", "gpu", "js", "all").contains(gpuMode))
                        throw new IllegalArgumentException("Capture mode: off, gpu, js or all");
                    boolean gpu = gpuMode.equals("gpu") || gpuMode.equals("all");
                    int jsProfiles = gpuMode.equals("js") || gpuMode.equals("all")
                            ? (ctx.arg(8) == null ? 64 : Integer.parseInt(ctx.arg(8))) : 0;
                    var selection = new TraceBridge.Selection(prefix, rootClass, rootMethod, descriptor, depth, budget,
                            null, TraceBridge.ThreadFilter.parse(ctx.arg(9)));
                    var options = new TraceBridge.CaptureOptions(capturePath("trace"), seconds, frames, gpu, false, jsProfiles);
                    TracyClient.load();
                    if (!TracyClient.isAvailable()) throw new IllegalStateException("Tracy unavailable");
                    TracyClient.reportAppInfo("Combatant unified profiler");
                    installLifecycle();
                    running = true;
                    CommandOutput.send(controller.trace(selection, options, new CaptureSink(selection, options)));
                }
                case "region" -> {
                    String root = ctx.arg(1), mode = ctx.arg(2);
                    if (root == null || mode == null) { sendUsage(); return true; }
                    int hash = root.indexOf('#'), paren = root.indexOf('(', hash + 1);
                    if (hash < 1 || paren <= hash + 1) throw new IllegalArgumentException("Region root: class#method(JVM descriptor)");
                    String rootClass = root.substring(0, hash), rootMethod = root.substring(hash + 1, paren), descriptor = root.substring(paren);
                    var regionMode = switch (mode) {
                        case "lines" -> TraceBridge.RegionMode.LINES;
                        case "insns" -> TraceBridge.RegionMode.INSTRUCTIONS;
                        case "blocks" -> TraceBridge.RegionMode.BLOCKS;
                        case "calls" -> TraceBridge.RegionMode.CALLS;
                        default -> throw new IllegalArgumentException("Region mode: lines, insns, blocks or calls");
                    };
                    int index = 3, first = 0, last = 0;
                    if (regionMode == TraceBridge.RegionMode.LINES || regionMode == TraceBridge.RegionMode.INSTRUCTIONS) {
                        if (ctx.arg(index) == null || ctx.arg(index + 1) == null) throw new IllegalArgumentException("Region range requires first and last index");
                        first = Integer.parseInt(ctx.arg(index++)); last = Integer.parseInt(ctx.arg(index++));
                    }
                    int seconds = ctx.arg(index) == null ? 10 : Integer.parseInt(ctx.arg(index)); index++;
                    long budget = ctx.arg(index) == null ? 100_000 : Long.parseLong(ctx.arg(index)); index++;
                    var filter = TraceBridge.ThreadFilter.parse(ctx.arg(index++));
                    String prefix = ctx.arg(index) == null ? rootClass : ctx.arg(index);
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
                case "draws" -> {
                    int frames = ctx.arg(1) == null ? 120 : Integer.parseInt(ctx.arg(1));
                    int seconds = ctx.arg(2) == null ? 20 : Integer.parseInt(ctx.arg(2));
                    long budget = ctx.arg(3) == null ? 100_000 : Long.parseLong(ctx.arg(3));
                    var selection = new TraceBridge.Selection("com.mojang.renderpearl", null, null, null, 8, budget,
                            null, TraceBridge.ThreadFilter.parse(ctx.arg(4)));
                    var options = new TraceBridge.CaptureOptions(capturePath("draws"), seconds, frames, true, true, 0);
                    TracyClient.load();
                    if (!TracyClient.isAvailable()) throw new IllegalStateException("Tracy unavailable");
                    TracyClient.reportAppInfo("Combatant native GPU inspection");
                    installLifecycle();
                    running = true;
                    CommandOutput.send(controller.trace(selection, options, new CaptureSink(selection, options)));
                }
                case "js" -> {
                    int frames = ctx.arg(1) == null ? 120 : Integer.parseInt(ctx.arg(1));
                    int seconds = ctx.arg(2) == null ? 20 : Integer.parseInt(ctx.arg(2));
                    int profiles = ctx.arg(3) == null ? 64 : Integer.parseInt(ctx.arg(3));
                    if (profiles < 1 || profiles > 256) throw new IllegalArgumentException("JS profile limit: 1–256");
                    String gpuMode = ctx.arg(4) == null ? "off" : ctx.arg(4);
                    if (!List.of("off", "gpu").contains(gpuMode)) throw new IllegalArgumentException("GPU mode: gpu or off");
                    var selection = new TraceBridge.Selection("combatant.client.render.engine.renderer.ui.runtime.script", null, null, null, 16, 200_000,
                            null, TraceBridge.ThreadFilter.parse(ctx.arg(5)));
                    var options = new TraceBridge.CaptureOptions(capturePath("js"), seconds, frames, gpuMode.equals("gpu"), false, profiles);
                    TracyClient.load();
                    if (!TracyClient.isAvailable()) throw new IllegalStateException("Tracy unavailable");
                    TracyClient.reportAppInfo("Combatant V8 inspection");
                    installLifecycle();
                    running = true;
                    CommandOutput.send(controller.trace(selection, options, new CaptureSink(selection, options)));
                }
                case "arm" -> {
                    String prefix = ctx.arg(1) == null ? "combatant.client" : ctx.arg(1);
                    double threshold = ctx.arg(2) == null ? 16.0 : Double.parseDouble(ctx.arg(2));
                    if (!Double.isFinite(threshold) || threshold < 1 || threshold > 60_000)
                        throw new IllegalArgumentException("Frame threshold: 1–60000 ms");
                    int pre = ctx.arg(3) == null ? 10 : Integer.parseInt(ctx.arg(3));
                    int post = ctx.arg(4) == null ? 5 : Integer.parseInt(ctx.arg(4));
                    int wait = ctx.arg(5) == null ? 120 : Integer.parseInt(ctx.arg(5));
                    String mode = ctx.arg(6) == null ? "gpu" : ctx.arg(6);
                    if (!List.of("off", "gpu", "js", "all").contains(mode))
                        throw new IllegalArgumentException("Capture mode: off, gpu, js or all");
                    long budget = ctx.arg(7) == null ? 200_000 : Long.parseLong(ctx.arg(7));
                    int depth = ctx.arg(8) == null ? 8 : Integer.parseInt(ctx.arg(8));
                    int profiles = mode.equals("js") || mode.equals("all")
                            ? (ctx.arg(9) == null ? 64 : Integer.parseInt(ctx.arg(9))) : 0;
                    int postFrames = ctx.arg(10) == null ? 0 : Integer.parseInt(ctx.arg(10));
                    var selection = new TraceBridge.Selection(prefix, null, null, null, depth, budget,
                            null, TraceBridge.ThreadFilter.parse(ctx.arg(11)));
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
                case "trigger" -> CommandOutput.send(controller.trigger());
                case "overview" -> {
                    int seconds = ctx.arg(1) == null ? 30 : Integer.parseInt(ctx.arg(1));
                    Path output = capturePath("overview");
                    installLifecycle();
                    running = true;
                    CommandOutput.send(controller.overview(output, seconds));
                }
                case "status" -> CommandOutput.send(controller.status());
                case "stop" -> CommandOutput.send(controller.requestStop());
                default -> sendUsage();
            }
        } catch (LinkageError failure) {
            CommandOutput.send(Component.translatable("command.profiler.agent_missing"));
        } catch (RuntimeException failure) {
            CommandOutput.send(Component.translatable("command.profiler.error", String.valueOf(failure.getMessage())));
        }
        return true;
    }

    private static void installLifecycle() {
        if (lifecycleInstalled) return;
        lifecycleInstalled = true;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!running) return;
            if (!RuntimeGate.canRunClientLogic()) { stopIfRunning(); return; }
            try { running = TraceBridge.controller().poll(); }
            catch (RuntimeException | LinkageError failure) {
                running = false;
                CommandOutput.send(Component.translatable("command.profiler.error", String.valueOf(failure.getMessage())));
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> stopIfRunning());
    }

    private static void stopIfRunning() {
        if (!running) return;
        try { TraceBridge.controller().stop(); }
        finally { running = false; }
    }

    private static Path capturePath(String kind) {
        return Path.of("combatant", "profiling", kind + "-" + Instant.now().toEpochMilli()
                + "-" + java.util.UUID.randomUUID() + ".jfr");
    }

    private static void sendUsage() { CommandOutput.send(Component.translatable("command.profiler.usage")); }

    @Override public List<String> suggest(CommandContext ctx, int argIndex, String token) {
        if (argIndex != 0) return List.of();
        return List.of("trace", "region", "draws", "js", "overview", "arm", "trigger", "status", "stop").stream().filter(s -> s.startsWith(token == null ? "" : token)).toList();
    }
}

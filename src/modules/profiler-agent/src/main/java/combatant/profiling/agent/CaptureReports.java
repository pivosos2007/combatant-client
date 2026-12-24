/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.nio.file.Files;
import java.nio.file.Path;

/** Offline export from a finalized JFR capture. */
public final class CaptureReports {
    private CaptureReports() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Usage: CaptureReports <capture.jfr>");
        Path recording = Path.of(args[0]);
        if (!Files.isRegularFile(recording)) throw new IllegalArgumentException("Recording not found: " + recording);
        System.out.println(write(recording));
    }

    static String write(Path recording) throws Exception {
        String summary = "";
        try {
            Path report = DrawReport.write(recording);
            if (report != null) summary = "draw report=" + report + "; ";
        } catch (Exception failure) {
            summary = "draw summary failed: " + failure + "; ";
        }
        try { summary += DetailedCaptureReport.write(recording) + "; "; }
        catch (Exception failure) { summary += "detail export failed: " + failure + "; "; }
        try { summary += GpuQueueReport.write(recording) + "; "; }
        catch (Exception failure) { summary += "GPU queue export failed: " + failure + "; "; }
        try { summary += JsCaptureReport.write(recording) + "; "; }
        catch (Exception failure) { summary += "JS export failed: " + failure + "; "; }
        DependencyReport.Result dependencies = null;
        try {
            dependencies = DependencyReport.write(recording);
            summary += dependencies.summary() + "; ";
        } catch (Exception failure) { summary += "dependency export failed: " + failure + "; "; }
        VulkanSyncReport.Result sync = null;
        try { sync = VulkanSyncReport.write(recording); summary += sync.summary() + "; "; }
        catch (Exception failure) { summary += "Vulkan synchronization export failed: " + failure + "; "; }
        try { return summary + CausalReport.write(recording, dependencies, sync); }
        catch (Exception failure) { return summary + "causal export failed: " + failure; }
    }
}

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import combatant.client.config.MainConfig;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.render.iris.IrisAaIntegration;
import combatant.client.render.iris.IrisCompatibilityFeature;
import combatant.client.render.iris.IrisCompatibilityProfile;
import combatant.client.render.iris.IrisRuntime;
import combatant.client.render.iris.IrisRuntimeSnapshot;
import combatant.client.render.iris.patch.ShaderPatchEngine;
import combatant.client.runtime.RuntimeGate;

import java.util.List;
import java.util.stream.Collectors;

import static combatant.client.features.command.Commands.executes;

@CommandInfo(
        id = "iris",
        aliases = "shaderpack",
        descriptionKey = "command.iris.description"
)
public final class IrisCommand implements ClientCommand {
    @Override
    public boolean isAvailable() {
        return !RuntimeGate.isPanic();
    }

    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        return executes(root, ctx -> show());
    }

    private static String formatFeature(IrisCompatibilityFeature feature) {
        return feature.name().toLowerCase(java.util.Locale.ROOT);
    }

    private void show() {
        IrisRuntimeSnapshot snapshot = IrisRuntime.snapshot();
        CommandOutput.send(snapshot.shortLine());

        if (!snapshot.modLoaded()) {
            return;
        }
        CommandOutput.send("Iris API: " + (snapshot.apiAvailable() ? "available" : "unavailable")
                + ", status: " + snapshot.status()
                + ", shadow pass: " + snapshot.renderingShadowPass()
                + ", epoch: " + snapshot.integrationEpoch()
                + " (" + snapshot.integrationEpochReason() + ")");

        IrisCompatibilityProfile profile = snapshot.profile();
        String features = profile.features().isEmpty()
                ? "none"
                : profile.features().stream()
                .map(IrisCommand::formatFeature)
                .collect(Collectors.joining(", "));
        CommandOutput.send("Iris profile: " + profile.getId()
                + " (" + profile.displayName() + "), manifest: "
                + (snapshot.patchManifestId().isBlank() ? "none" : snapshot.patchManifestId())
                + ", features: " + features);
        CommandOutput.send("Iris manifest capabilities: "
                + (snapshot.patchFeatures().isEmpty() ? "none" : String.join(", ", snapshot.patchFeatures())));
        CommandOutput.send("Iris " + IrisAaIntegration.resolve(
                MainConfig.get().getAntialiasing3dMode()).shortLine());
        if (!snapshot.patchManifestId().isBlank()) {
            ShaderPatchEngine.PatchApplicationState application =
                    ShaderPatchEngine.applicationState(snapshot.patchManifestId());
            CommandOutput.send("Iris patch application: preflight=" + application.preflightAccepted()
                    + ", complete=" + application.complete()
                    + ", targets=" + application.appliedTargets() + "/" + application.expectedTargets()
                    + ", reason=" + application.reason());
        }
        List<String> patchDiagnostics = ShaderPatchEngine.diagnostics();
        CommandOutput.send("Iris patch compiler: " + (patchDiagnostics.isEmpty() ? "no session data" : "session data follows"));
        for (String diagnostic : patchDiagnostics) {
            CommandOutput.send("patch " + diagnostic);
        }
    }
}

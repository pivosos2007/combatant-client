/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.processor;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.FilerException;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.annotation.processing.SupportedOptions;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;
import javax.tools.FileObject;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Builds a compact runtime index for Combatant's annotated builtin components. */
@SupportedAnnotationTypes("*")
@SupportedOptions(CombatantIndexProcessor.INDEX_NAME_OPTION)
public final class CombatantIndexProcessor extends AbstractProcessor {
    static final String INDEX_NAME_OPTION = "combatant.indexName";

    private static final Map<String, String> TYPE_ANNOTATIONS = Map.ofEntries(
            Map.entry("combatant.client.features.module.ModuleInfo", "MODULE"),
            Map.entry("combatant.client.render.engine.postprocess.PostProcessRegister", "POST_PROCESS"),
            Map.entry("combatant.client.features.gui.hud.HudElementRegister", "HUD"),
            Map.entry("combatant.client.features.gui.hud.HudElementInfo", "HUD"),
            Map.entry("combatant.client.features.command.CommandInfo", "COMMAND"),
            Map.entry("combatant.client.features.gui.clickgui.sections.ClickGuiSectionInfo", "CLICK_GUI"),
            Map.entry("combatant.client.util.sound.SoundCatalog", "SOUND"),
            Map.entry("combatant.client.util.resources.asset.TextureCatalog", "TEXTURE_CATALOG"),
            Map.entry("combatant.client.util.resources.asset.FontCatalog", "FONT_CATALOG"),
            Map.entry("combatant.client.util.resources.asset.ScriptCatalog", "SCRIPT_CATALOG"),
            Map.entry("combatant.client.util.resources.asset.ResourceCatalog", "RESOURCE_CATALOG"),
            Map.entry("combatant.client.util.resources.asset.UiScriptAsset", "UI_SCRIPT")
    );
    private static final String ASSET_LOAD = "combatant.client.util.resources.asset.AssetLoad";
    private static final String MODULE_LIST_INFO_PROVIDER = "combatant.client.features.module.ModuleListInfoProvider";
    private static final String CONFIG_OBJECT = "combatant.client.config.ConfigObject";
    private static final String COMMON_SETTING = "combatant.client.config.CommonSetting";
    private static final String CONFIG_VALUE = "combatant.client.config.values.ConfigValue";
    private static final String PIPELINE_REGISTER =
            "combatant.client.render.engine.pipeline.PipelineRegister";
    private static final String RENDER_PIPELINE = "com.mojang.renderpearl.api.pipeline.RenderPipeline";

    private final Map<String, Set<String>> entries = new TreeMap<>();
    private boolean written;
    private boolean typedWritten;
    private static final String CLIENT_SERVICE = "combatant.client.runtime.discovery.ClientService";
    private static final String SERVICE_PROVIDER = "combatant.client.runtime.discovery.ClientServiceProvider";
    private static final String NOTIFICATION_CHANNEL = "combatant.client.notification.NotificationChannel";
    private static final String CHANNEL_TYPE = "combatant.client.notification.NotificationChannelType";
    private final Map<String, ServiceSpec> services = new TreeMap<>();
    private final Map<String, ChannelSpec> channels = new TreeMap<>();
    private final Map<String, String> moduleIds = new TreeMap<>();
    private final Map<String, String> commandNames = new TreeMap<>();

    private record ServiceSpec(TypeElement type, List<String> requires) { }
    private record ChannelSpec(TypeElement type, String scope) { }

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        if (!roundEnv.processingOver()) {
            for (Element root : roundEnv.getRootElements()) {
                if (root instanceof TypeElement type) collect(type);
            }
            if (isMainIndex() && !typedWritten) {
                validateServices();
                writeTypedIndex();
                typedWritten = true;
            }
            return false;
        }

        if (!written && !roundEnv.errorRaised()) {
            written = true;
            writeIndex();
        }
        return false;
    }

    private void collect(TypeElement type) {
        String binaryName = processingEnv.getElementUtils().getBinaryName(type).toString();
        for (Map.Entry<String, String> annotation : TYPE_ANNOTATIONS.entrySet()) {
            if (hasAnnotation(type, annotation.getKey())) add(annotation.getValue(), binaryName);
        }

        if (hasAnnotation(type, "combatant.client.features.module.ModuleInfo")) validateModuleInfo(type, binaryName);
        if (hasAnnotation(type, "combatant.client.features.command.CommandInfo")) validateCommandInfo(type, binaryName);
        if (hasAnnotation(type, CLIENT_SERVICE)) collectService(type);
        if (hasAnnotation(type, NOTIFICATION_CHANNEL)) collectChannel(type);

        boolean hasAssetHook = false;
        boolean hasModuleListProvider = false;
        for (Element enclosed : type.getEnclosedElements()) {
            if (enclosed.getKind() == ElementKind.METHOD && hasAnnotation(enclosed, ASSET_LOAD)) {
                hasAssetHook = true;
            }
            if (enclosed instanceof ExecutableElement method && hasAnnotation(method, MODULE_LIST_INFO_PROVIDER)) {
                if (hasModuleListProvider) {
                    error(method, "Only one @ModuleListInfoProvider is allowed per module class");
                } else {
                    collectModuleListProvider(type, binaryName, method);
                }
                hasModuleListProvider = true;
            }
            if (enclosed instanceof VariableElement field && hasAnnotation(field, PIPELINE_REGISTER)) {
                collectPipeline(binaryName, field);
            }
            if (enclosed instanceof VariableElement field && hasAnnotation(field, COMMON_SETTING)) {
                validateCommonSetting(field);
            }
            if (enclosed instanceof TypeElement nested) collect(nested);
        }
        if (hasAssetHook) add("ASSET_HOOK", binaryName);
        if (declaresConfigSingleton(type)) add("CONFIG", binaryName);
    }

    private void validateModuleInfo(TypeElement type, String binaryName) {
        Map<String, AnnotationValue> values = annotationValues(type, "combatant.client.features.module.ModuleInfo");
        AnnotationValue idValue = values.get("id");
        String id = idValue != null && idValue.getValue() instanceof String s ? s.trim() : "";
        if (id.isEmpty()) {
            error(type, "@ModuleInfo.id() must not be blank");
            return;
        }
        String normalized = id.toLowerCase(java.util.Locale.ROOT);
        String existing = moduleIds.putIfAbsent(normalized, binaryName);
        if (existing != null && !existing.equals(binaryName)) {
            error(type, "Duplicate @ModuleInfo id '" + normalized + "' already declared by " + existing);
        }
    }

    private void validateCommandInfo(TypeElement type, String binaryName) {
        Map<String, AnnotationValue> values = annotationValues(type, "combatant.client.features.command.CommandInfo");
        AnnotationValue idValue = values.get("id");
        String rawId = idValue != null && idValue.getValue() instanceof String s ? s.trim() : "";
        String id = rawId.startsWith("@") ? rawId.substring(1).trim() : rawId;
        if (id.isEmpty() || id.chars().anyMatch(Character::isWhitespace)) {
            error(type, "@CommandInfo.id() must be a non-blank single token");
            return;
        }
        String normalizedId = id.toLowerCase(java.util.Locale.ROOT);
        String existing = commandNames.putIfAbsent(normalizedId, binaryName);
        if (existing != null && !existing.equals(binaryName)) {
            error(type, "Duplicate @CommandInfo id '" + normalizedId + "' already declared by " + existing);
        }
        AnnotationValue aliasesValue = values.get("aliases");
        if (aliasesValue != null && aliasesValue.getValue() instanceof List<?> aliasList) {
            for (Object item : aliasList) {
                if (!(item instanceof AnnotationValue av) || !(av.getValue() instanceof String rawAlias)) continue;
                String alias = rawAlias.trim();
                if (alias.startsWith("@")) alias = alias.substring(1).trim();
                if (alias.isEmpty() || alias.chars().anyMatch(Character::isWhitespace)) {
                    error(type, "@CommandInfo alias must be a non-blank single token: '" + rawAlias + "'");
                    continue;
                }
                String normalizedAlias = alias.toLowerCase(java.util.Locale.ROOT);
                if (normalizedAlias.equals(normalizedId)) continue;
                String aliasOwner = commandNames.putIfAbsent(normalizedAlias, binaryName);
                if (aliasOwner != null && !aliasOwner.equals(binaryName)) {
                    error(type, "Duplicate @CommandInfo alias '" + normalizedAlias + "' already declared by " + aliasOwner);
                }
            }
        }
    }

    private boolean isMainIndex() {
        return processingEnv.getOptions().getOrDefault(INDEX_NAME_OPTION, "main").equals("main");
    }

    private void error(Element element, String message) {
        processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
    }

    private Map<String, AnnotationValue> annotationValues(TypeElement type, String name) {
        Map<String, AnnotationValue> result = new TreeMap<>();
        for (AnnotationMirror annotation : type.getAnnotationMirrors()) {
            if (!annotation.getAnnotationType().toString().equals(name)) continue;
            processingEnv.getElementUtils().getElementValuesWithDefaults(annotation).forEach(
                    (key, value) -> result.put(key.getSimpleName().toString(), value));
        }
        return result;
    }

    private boolean publicConcreteType(TypeElement type, String contractName) {
        TypeElement contract = processingEnv.getElementUtils().getTypeElement(contractName);
        if (contract == null || type.getKind() != ElementKind.CLASS
                || type.getModifiers().contains(Modifier.ABSTRACT)
                || !type.getTypeParameters().isEmpty()
                || !processingEnv.getTypeUtils().isAssignable(type.asType(), contract.asType())) return false;
        for (Element current = type; current instanceof TypeElement nested; current = nested.getEnclosingElement()) {
            if (!nested.getModifiers().contains(Modifier.PUBLIC)) return false;
            if (nested.getEnclosingElement() instanceof TypeElement
                    && !nested.getModifiers().contains(Modifier.STATIC)) return false;
        }
        return true;
    }

    private void collectService(TypeElement type) {
        if (!isMainIndex()) {
            error(type, "@ClientService belongs to the main builtin index; optional source sets require an explicit extension registration");
            return;
        }
        boolean constructor = type.getEnclosedElements().stream().anyMatch(member ->
                member.getKind() == ElementKind.CONSTRUCTOR && member instanceof ExecutableElement executable
                        && executable.getModifiers().contains(Modifier.PUBLIC)
                        && executable.getParameters().isEmpty() && executable.getThrownTypes().isEmpty());
        if (!publicConcreteType(type, SERVICE_PROVIDER) || !constructor) {
            error(type, "@ClientService requires a public concrete ClientServiceProvider and public no-argument constructor without declared exceptions");
            return;
        }
        if (typedWritten) {
            error(type, "@ClientService must be declared in an initial source file");
            return;
        }
        List<String> dependencies = new ArrayList<>();
        Object raw = annotationValues(type, CLIENT_SERVICE).get("requires").getValue();
        for (Object item : (List<?>) raw) {
            TypeMirror mirror = (TypeMirror) ((AnnotationValue) item).getValue();
            Element element = processingEnv.getTypeUtils().asElement(mirror);
            if (!(element instanceof TypeElement dependency) || !hasAnnotation(dependency, CLIENT_SERVICE)) {
                error(type, "Required service must have @ClientService: " + mirror);
                continue;
            }
            String name = dependency.getQualifiedName().toString();
            if (dependencies.contains(name)) error(type, "Duplicate service dependency: " + name);
            else dependencies.add(name);
        }
        services.put(type.getQualifiedName().toString(), new ServiceSpec(type, List.copyOf(dependencies)));
    }

    private void collectChannel(TypeElement type) {
        if (!isMainIndex()) {
            error(type, "@NotificationChannel belongs to the main builtin index; optional source sets require an explicit extension registration");
            return;
        }
        if (!publicConcreteType(type, CHANNEL_TYPE)) {
            error(type, "@NotificationChannel requires a public concrete NotificationChannelType");
            return;
        }
        if (typedWritten) {
            error(type, "@NotificationChannel must be declared in an initial source file");
            return;
        }
        String scope = ((VariableElement) annotationValues(type, NOTIFICATION_CHANNEL)
                .get("scope").getValue()).getSimpleName().toString();
        channels.put(type.getQualifiedName().toString(), new ChannelSpec(type, scope));
    }

    private void validateServices() {
        for (ServiceSpec service : services.values()) {
            for (String required : service.requires()) {
                if (!services.containsKey(required)) error(service.type(), "Required service is absent from the builtin index: " + required);
            }
        }
        Set<String> complete = new HashSet<>();
        Set<String> active = new HashSet<>();
        for (String name : services.keySet()) visitService(name, complete, active);
    }

    private void visitService(String name, Set<String> complete, Set<String> active) {
        ServiceSpec service = services.get(name);
        if (service == null || complete.contains(name)) return;
        if (!active.add(name)) {
            error(service.type(), "Service dependency cycle at " + name);
            return;
        }
        for (String dependency : service.requires()) visitService(dependency, complete, active);
        active.remove(name);
        complete.add(name);
    }

    private void writeTypedIndex() {
        String name = "combatant.client.runtime.discovery.GeneratedClientIndex";
        List<Element> origins = new ArrayList<>();
        services.values().forEach(spec -> origins.add(spec.type()));
        channels.values().forEach(spec -> origins.add(spec.type()));
        try {
            JavaFileObject source = processingEnv.getFiler().createSourceFile(name, origins.toArray(Element[]::new));
            try (Writer writer = source.openWriter()) {
                writer.write("/* Generated by CombatantIndexProcessor. */\npackage combatant.client.runtime.discovery;\n\n");
                writer.write("import java.util.List;\nimport combatant.client.notification.NotificationChannels;\nimport combatant.client.notification.NotificationChannelDefinition;\n\n");
                writer.write("public final class GeneratedClientIndex {\n    private GeneratedClientIndex() {}\n");
                writer.write("    public static List<ClientServices.Entry<?>> services() {\n        return List.of(\n");
                List<String> rows = new ArrayList<>();
                for (ServiceSpec service : services.values()) {
                    String type = service.type().getQualifiedName().toString();
                    String dependencies = String.join(", ", service.requires().stream().map(dependency -> dependency + ".class").toList());
                    rows.add("            new ClientServices.Entry<>(" + type + ".class, List.of("
                            + dependencies + "), " + type + "::new)");
                }
                writer.write(String.join(",\n", rows));
                writer.write("\n        );\n    }\n    public static List<NotificationChannels.Entry> notificationChannels() {\n        return List.of(\n");
                rows.clear();
                for (ChannelSpec channel : channels.values()) {
                    String type = channel.type().getQualifiedName().toString();
                    rows.add("            new NotificationChannels.Entry(" + type + ".class, NotificationChannelDefinition.Scope."
                            + channel.scope() + ")");
                }
                writer.write(String.join(",\n", rows));
                writer.write("\n        );\n    }\n}\n");
            }
        } catch (IOException error) {
            throw new IllegalStateException("Failed to generate " + name, error);
        }
    }

    private void collectModuleListProvider(TypeElement owner, String binaryName, ExecutableElement method) {
        TypeElement module = processingEnv.getElementUtils().getTypeElement("combatant.client.features.module.Module");
        if (module == null || !processingEnv.getTypeUtils().isAssignable(owner.asType(), module.asType())
                || method.getKind() != ElementKind.METHOD
                || method.getModifiers().contains(Modifier.STATIC)
                || method.getModifiers().contains(Modifier.ABSTRACT)
                || !method.getParameters().isEmpty()
                || !method.getReturnType().toString().equals("java.lang.String")) {
            error(method, "@ModuleListInfoProvider requires a concrete, non-static, zero-argument String method on a Module");
            return;
        }
        add("MODULE_LIST_INFO_PROVIDER", binaryName + "#" + method.getSimpleName());
    }

    private void collectPipeline(String binaryName, VariableElement field) {
        Set<Modifier> modifiers = field.getModifiers();
        boolean validModifiers = modifiers.contains(Modifier.PUBLIC)
                && modifiers.contains(Modifier.STATIC)
                && modifiers.contains(Modifier.FINAL);
        boolean validType = processingEnv.getTypeUtils().erasure(field.asType()).toString()
                .equals(RENDER_PIPELINE);
        if (!validModifiers || !validType) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "@PipelineRegister requires a public static final RenderPipeline field",
                    field
            );
            return;
        }
        add("PIPELINE", binaryName + "#" + field.getSimpleName());
    }

    private void validateCommonSetting(VariableElement field) {
        TypeElement configValue = processingEnv.getElementUtils().getTypeElement(CONFIG_VALUE);
        if (configValue != null && !processingEnv.getTypeUtils().isAssignable(
                processingEnv.getTypeUtils().erasure(field.asType()),
                processingEnv.getTypeUtils().erasure(configValue.asType()))) {
            error(field, "@CommonSetting may only be placed on ConfigValue fields");
            return;
        }
        for (AnnotationMirror annotation : field.getAnnotationMirrors()) {
            if (!annotation.getAnnotationType().toString().equals(COMMON_SETTING)) continue;
            var values = processingEnv.getElementUtils().getElementValuesWithDefaults(annotation);
            for (var entry : values.entrySet()) {
                if (!entry.getKey().getSimpleName().toString().equals("value")) continue;
                Object raw = entry.getValue().getValue();
                if (!(raw instanceof List<?> list) || list.isEmpty()) {
                    error(field, "@CommonSetting requires at least one non-blank key");
                    return;
                }
                for (Object item : list) {
                    Object str = ((AnnotationValue) item).getValue();
                    if (!(str instanceof String s) || s.isBlank()) {
                        error(field, "@CommonSetting keys must be non-blank strings");
                        return;
                    }
                }
            }
        }
    }

    private boolean declaresConfigSingleton(TypeElement type) {
        TypeElement configObject = processingEnv.getElementUtils().getTypeElement(CONFIG_OBJECT);
        if (configObject == null) return false;
        TypeMirror configType = processingEnv.getTypeUtils().erasure(configObject.asType());
        for (Element enclosed : type.getEnclosedElements()) {
            if (!(enclosed instanceof VariableElement field) || !field.getModifiers().contains(Modifier.STATIC)) {
                continue;
            }
            if (processingEnv.getTypeUtils().isAssignable(
                    processingEnv.getTypeUtils().erasure(field.asType()), configType)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasAnnotation(Element element, String annotationName) {
        for (AnnotationMirror annotation : element.getAnnotationMirrors()) {
            if (annotation.getAnnotationType().toString().equals(annotationName)) return true;
        }
        return false;
    }

    private void add(String kind, String binaryName) {
        entries.computeIfAbsent(kind, ignored -> new TreeSet<>()).add(binaryName);
    }

    private void writeIndex() {
        String indexName = processingEnv.getOptions().getOrDefault(INDEX_NAME_OPTION, "main");
        String resource = "META-INF/combatant/index/" + sanitize(indexName) + ".idx";
        try {
            FileObject output = processingEnv.getFiler().createResource(StandardLocation.CLASS_OUTPUT, "", resource);
            try (Writer writer = output.openWriter()) {
                writer.write("# Generated by CombatantIndexProcessor\n");
                for (Map.Entry<String, Set<String>> group : entries.entrySet()) {
                    for (String binaryName : group.getValue()) {
                        writer.write(group.getKey());
                        writer.write('\t');
                        writer.write(binaryName);
                        writer.write('\n');
                    }
                }
            }
        } catch (FilerException ignored) {
            // Another final round already produced the aggregating resource.
        } catch (IOException error) {
            throw new IllegalStateException("Failed to write " + resource, error);
        }
    }

    private static String sanitize(String value) {
        String clean = value == null ? "main" : value.replaceAll("[^A-Za-z0-9_.-]", "");
        return clean.isBlank() ? "main" : clean;
    }
}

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
import javax.lang.model.type.TypeKind;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Builds a compact runtime index for Combatant's annotated builtin components. */
@SupportedAnnotationTypes({
        "combatant.client.render.engine.postprocess.PostProcessRegister",
        "combatant.client.features.gui.hud.HudElementRegister",
        "combatant.client.features.gui.hud.HudElementInfo",
        "combatant.client.features.gui.clickgui.sections.ClickGuiSectionInfo",
        "combatant.client.util.sound.SoundCatalog",
        "combatant.client.util.resources.asset.TextureCatalog",
        "combatant.client.util.resources.asset.FontCatalog",
        "combatant.client.util.resources.asset.ScriptCatalog",
        "combatant.client.util.resources.asset.ResourceCatalog",
        "combatant.client.util.resources.asset.UiScriptAsset",
        "combatant.client.features.module.ModuleInfo",
        "combatant.client.features.module.ModuleListInfoProvider",
        "combatant.client.features.command.CommandInfo",
        "combatant.client.events.EventHandler",
        "combatant.client.config.SettingId",
        "combatant.client.config.BindSetting",
        "combatant.client.config.SettingPicker",
        "combatant.client.config.CommonSetting",
        "combatant.client.config.DisableSettingI18n",
        "combatant.client.util.resources.asset.AssetLoad",
        "combatant.client.render.engine.pipeline.PipelineRegister",
        "combatant.client.runtime.discovery.ClientService",
        "combatant.client.notification.NotificationChannel",
        "combatant.client.config.ConfigSingleton"
})
@SupportedOptions(CombatantIndexProcessor.INDEX_NAME_OPTION)
public final class CombatantIndexProcessor extends AbstractProcessor {
    static final String INDEX_NAME_OPTION = "combatant.indexName";

    private static final Map<String, String> TYPE_ANNOTATIONS = Map.ofEntries(
            Map.entry("combatant.client.render.engine.postprocess.PostProcessRegister", "POST_PROCESS"),
            Map.entry("combatant.client.features.gui.hud.HudElementRegister", "HUD"),
            Map.entry("combatant.client.features.gui.hud.HudElementInfo", "HUD"),
            Map.entry("combatant.client.features.gui.clickgui.sections.ClickGuiSectionInfo", "CLICK_GUI"),
            Map.entry("combatant.client.util.sound.SoundCatalog", "SOUND"),
            Map.entry("combatant.client.util.resources.asset.TextureCatalog", "TEXTURE_CATALOG"),
            Map.entry("combatant.client.util.resources.asset.FontCatalog", "FONT_CATALOG"),
            Map.entry("combatant.client.util.resources.asset.ScriptCatalog", "SCRIPT_CATALOG"),
            Map.entry("combatant.client.util.resources.asset.ResourceCatalog", "RESOURCE_CATALOG"),
            Map.entry("combatant.client.util.resources.asset.UiScriptAsset", "UI_SCRIPT")
    );
    private static final String MODULE_INFO = "combatant.client.features.module.ModuleInfo";
    private static final String MODULE = "combatant.client.features.module.Module";
    private static final String COMMAND_INFO = "combatant.client.features.command.CommandInfo";
    private static final String CLIENT_COMMAND = "combatant.client.features.command.ClientCommand";
    private static final String EVENT_HANDLER = "combatant.client.events.EventHandler";
    private static final String EVENT = "combatant.client.events.Event";
    private static final String SETTING_ID = "combatant.client.config.SettingId";
    private static final String BIND_SETTING = "combatant.client.config.BindSetting";
    private static final String SETTING_PICKER = "combatant.client.config.SettingPicker";
    private static final String COMMON_SETTING = "combatant.client.config.CommonSetting";
    private static final String DISABLE_SETTING_I18N = "combatant.client.config.DisableSettingI18n";
    private static final String CONFIG_VALUE = "combatant.client.config.values.ConfigValue";
    private static final String ACTION_BIND = "combatant.client.config.values.ActionBind";
    private static final String KEY_BIND_VALUE = "combatant.client.config.values.KeyBindValue";
    private static final String SET_VALUE = "combatant.client.config.values.SetValue";
    private static final String ITEM_ID_SET_VALUE = "combatant.client.config.values.ItemIdSetValue";
    private static final String COLOR_LIST_VALUE = "combatant.client.config.values.ColorListValue";
    private static final String ASSET_LOAD = "combatant.client.util.resources.asset.AssetLoad";
    private static final String MODULE_LIST_INFO_PROVIDER = "combatant.client.features.module.ModuleListInfoProvider";
    private static final String CONFIG_OBJECT = "combatant.client.config.ConfigObject";
    private static final String CONFIG_SINGLETON = "combatant.client.config.ConfigSingleton";
    private static final String PIPELINE_REGISTER =
            "combatant.client.render.engine.pipeline.PipelineRegister";
    private static final String RENDER_PIPELINE = "com.mojang.blaze3d.pipeline.RenderPipeline";

    private final Map<String, Set<String>> entries = new TreeMap<>();
    private final Set<String> processedTypes = new HashSet<>();
    private final Map<String, String> moduleIds = new TreeMap<>();
    private final Map<String, String> moduleAliases = new TreeMap<>();
    private final Map<String, String> commandIds = new TreeMap<>();
    private final Map<String, String> commandAliases = new TreeMap<>();
    private boolean written;
    private boolean typedWritten;
    private static final String CLIENT_SERVICE = "combatant.client.runtime.discovery.ClientService";
    private static final String SERVICE_PROVIDER = "combatant.client.runtime.discovery.ClientServiceProvider";
    private static final String NOTIFICATION_CHANNEL = "combatant.client.notification.NotificationChannel";
    private static final String CHANNEL_TYPE = "combatant.client.notification.NotificationChannelType";
    private final Map<String, ServiceSpec> services = new TreeMap<>();
    private final Map<String, ChannelSpec> channels = new TreeMap<>();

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
        if (!processedTypes.add(binaryName)) return;
        if (hasAnnotation(type, MODULE_INFO) && validateModule(type)) add("MODULE", binaryName);
        if (hasAnnotation(type, COMMAND_INFO) && validateCommand(type)) add("COMMAND", binaryName);
        for (Map.Entry<String, String> annotation : TYPE_ANNOTATIONS.entrySet()) {
            if (hasAnnotation(type, annotation.getKey())) add(annotation.getValue(), binaryName);
        }

        if (hasAnnotation(type, CLIENT_SERVICE)) collectService(type);
        if (hasAnnotation(type, NOTIFICATION_CHANNEL)) collectChannel(type);

        boolean hasAssetHook = false;
        boolean hasModuleListProvider = false;
        Map<String, Element> explicitSettingIds = new TreeMap<>();
        for (Element enclosed : type.getEnclosedElements()) {
            if (enclosed.getKind() == ElementKind.METHOD && hasAnnotation(enclosed, ASSET_LOAD)) {
                hasAssetHook = true;
            }
            if (enclosed instanceof ExecutableElement method) {
                if (hasAnnotation(method, EVENT_HANDLER)) validateEventHandler(method);
                if (hasAnnotation(method, MODULE_LIST_INFO_PROVIDER)) {
                    if (hasModuleListProvider) {
                        error(method, "Only one @ModuleListInfoProvider is allowed per module class");
                    } else {
                        collectModuleListProvider(type, binaryName, method);
                    }
                    hasModuleListProvider = true;
                }
            }
            if (enclosed instanceof VariableElement field) {
                if (hasAnnotation(field, PIPELINE_REGISTER)) collectPipeline(binaryName, field);
                validateSettingField(field, explicitSettingIds);
            }
            if (enclosed instanceof TypeElement nested) collect(nested);
        }
        if (hasAssetHook) add("ASSET_HOOK", binaryName);
        if (hasAnnotation(type, CONFIG_SINGLETON)) {
            if (declaresConfigSingleton(type)) add("CONFIG", binaryName);
            else error(type, "@ConfigSingleton requires a static ConfigObject field");
        }
    }

    private boolean validateModule(TypeElement type) {
        boolean valid = true;
        if (!concreteClass(type)) {
            error(type, "@ModuleInfo requires a concrete top-level or static nested class");
            return false;
        }
        if (!isSubtype(type.asType(), MODULE)) {
            error(type, "@ModuleInfo requires a Module subclass");
            valid = false;
        }
        if (!hasNoArgConstructor(type)) {
            error(type, "@ModuleInfo requires a no-argument constructor");
            valid = false;
        }
        Map<String, AnnotationValue> values = annotationValues(type, MODULE_INFO);
        String id = stringValue(values, "id");
        if (invalidIdentifier(id)) {
            error(type, "@ModuleInfo id must be non-blank and contain no whitespace");
            valid = false;
        }
        String displayName = stringValue(values, "displayName");
        if (displayName == null || displayName.isBlank()) {
            error(type, "@ModuleInfo displayName must not be blank");
            valid = false;
        }
        String owner = type.getQualifiedName().toString();
        String idKey = normalizeKey(id);
        if (!idKey.isEmpty()) {
            String existingAlias = moduleAliases.get(idKey);
            if (existingAlias != null && !existingAlias.equals(owner)) {
                error(type, "Duplicate @ModuleInfo id '" + id + "': conflicts with alias declared by " + existingAlias);
                valid = false;
            }
            String existingId = moduleIds.putIfAbsent(idKey, owner);
            if (existingId != null && !existingId.equals(owner)) {
                error(type, "Duplicate @ModuleInfo id '" + id + "'; already declared by " + existingId);
                valid = false;
            }
        }
        Set<String> localAliases = new HashSet<>();
        for (String alias : stringList(values, "aliases")) {
            if (invalidIdentifier(alias)) {
                error(type, "@ModuleInfo alias must be non-blank and contain no whitespace: '" + alias + "'");
                valid = false;
                continue;
            }
            String aliasKey = normalizeKey(alias);
            if (aliasKey.equals(idKey)) {
                error(type, "@ModuleInfo alias must differ from its module id: '" + alias + "'");
                valid = false;
                continue;
            }
            if (!localAliases.add(aliasKey)) {
                error(type, "Duplicate @ModuleInfo alias on " + owner + ": '" + alias + "'");
                valid = false;
                continue;
            }
            String existingId = moduleIds.get(aliasKey);
            if (existingId != null && !existingId.equals(owner)) {
                error(type, "@ModuleInfo alias '" + alias + "' conflicts with module id declared by " + existingId);
                valid = false;
                continue;
            }
            String existingAlias = moduleAliases.putIfAbsent(aliasKey, owner);
            if (existingAlias != null && !existingAlias.equals(owner)) {
                error(type, "Duplicate @ModuleInfo alias '" + alias + "'; already declared by " + existingAlias);
                valid = false;
            }
        }
        for (String mod : stringList(values, "requiredMods")) {
            if (invalidIdentifier(mod)) {
                error(type, "@ModuleInfo requiredMods entries must be non-blank and contain no whitespace: '" + mod + "'");
                valid = false;
            }
        }
        return valid;
    }

    private boolean validateCommand(TypeElement type) {
        boolean valid = true;
        if (!concreteClass(type)) {
            error(type, "@CommandInfo requires a concrete top-level or static nested class");
            return false;
        }
        if (!isSubtype(type.asType(), CLIENT_COMMAND)) {
            error(type, "@CommandInfo requires a ClientCommand implementation");
            valid = false;
        }
        if (!hasNoArgConstructor(type)) {
            error(type, "@CommandInfo requires a no-argument constructor");
            valid = false;
        }
        Map<String, AnnotationValue> values = annotationValues(type, COMMAND_INFO);
        String rawId = stringValue(values, "id");
        String id = normalizeCommandId(rawId);
        if (id == null) {
            error(type, "@CommandInfo id must be non-blank and contain no whitespace");
            valid = false;
        }
        String owner = type.getQualifiedName().toString();
        if (id != null) {
            String existingAlias = commandAliases.get(id);
            if (existingAlias != null && !existingAlias.equals(owner)) {
                error(type, "Duplicate @CommandInfo id '" + rawId + "': conflicts with alias declared by " + existingAlias);
                valid = false;
            }
            String existingId = commandIds.putIfAbsent(id, owner);
            if (existingId != null && !existingId.equals(owner)) {
                error(type, "Duplicate @CommandInfo id '" + rawId + "'; already declared by " + existingId);
                valid = false;
            }
        }
        Set<String> localAliases = new HashSet<>();
        for (String rawAlias : stringList(values, "aliases")) {
            String alias = normalizeCommandId(rawAlias);
            if (alias == null) {
                error(type, "@CommandInfo alias must be non-blank and contain no whitespace: '" + rawAlias + "'");
                valid = false;
                continue;
            }
            if (alias.equals(id)) {
                error(type, "@CommandInfo alias must differ from its command id: '" + rawAlias + "'");
                valid = false;
                continue;
            }
            if (!localAliases.add(alias)) {
                error(type, "Duplicate @CommandInfo alias on " + owner + ": '" + rawAlias + "'");
                valid = false;
                continue;
            }
            String existingId = commandIds.get(alias);
            if (existingId != null && !existingId.equals(owner)) {
                error(type, "@CommandInfo alias '" + rawAlias + "' conflicts with command id declared by " + existingId);
                valid = false;
                continue;
            }
            String existingAlias = commandAliases.putIfAbsent(alias, owner);
            if (existingAlias != null && !existingAlias.equals(owner)) {
                error(type, "Duplicate @CommandInfo alias '" + rawAlias + "'; already declared by " + existingAlias);
                valid = false;
            }
        }
        return valid;
    }

    private void validateEventHandler(ExecutableElement method) {
        if (method.getParameters().size() != 1) {
            error(method, "@EventHandler requires exactly one Event parameter");
        } else if (!isSubtype(method.getParameters().get(0).asType(), EVENT)) {
            error(method, "@EventHandler parameter must be an Event subclass");
        }
        if (method.getReturnType().getKind() != TypeKind.VOID) {
            error(method, "@EventHandler method must return void");
        }
        if (method.getModifiers().contains(Modifier.ABSTRACT)) {
            error(method, "@EventHandler method must not be abstract");
        }
    }

    private void validateSettingField(VariableElement field, Map<String, Element> explicitSettingIds) {
        boolean settingId = hasAnnotation(field, SETTING_ID);
        boolean bind = hasAnnotation(field, BIND_SETTING);
        boolean picker = hasAnnotation(field, SETTING_PICKER);
        boolean common = hasAnnotation(field, COMMON_SETTING);
        boolean disableI18n = hasAnnotation(field, DISABLE_SETTING_I18N);
        if (!(settingId || bind || picker || common || disableI18n)) return;

        if (field.getModifiers().contains(Modifier.STATIC)) {
            error(field, "Setting annotations require an instance field");
            return;
        }
        boolean configValue = isSubtype(field.asType(), CONFIG_VALUE);
        boolean actionBind = isSubtype(field.asType(), ACTION_BIND);
        if (settingId || bind) {
            if (!configValue && !actionBind) {
                error(field, "@SettingId/@BindSetting requires a ConfigValue or ActionBind field");
            } else if (actionBind) {
                if (settingId && !bind) error(field, "@BindSetting is required for an ActionBind field");
            } else if (bind && !isSubtype(field.asType(), KEY_BIND_VALUE)) {
                error(field, "@BindSetting field must be ActionBind or KeyBindValue");
            }
        }
        if (picker) {
            if (!settingId) error(field, "@SettingPicker requires @SettingId");
            if (!isSubtype(field.asType(), SET_VALUE)
                    && !isSubtype(field.asType(), ITEM_ID_SET_VALUE)
                    && !isSubtype(field.asType(), COLOR_LIST_VALUE)) {
                error(field, "@SettingPicker requires a SetValue, ItemIdSetValue or ColorListValue field");
            }
        }
        if (common) {
            List<String> keys = stringList(annotationValues(field, COMMON_SETTING), "value");
            if (keys.isEmpty()) error(field, "@CommonSetting requires at least one translation key");
            for (String key : keys) {
                if (key == null || key.isBlank()) error(field, "@CommonSetting translation keys must not be blank");
            }
        }
        if (settingId) {
            String explicit = stringValue(annotationValues(field, SETTING_ID), "value");
            if (explicit != null && !explicit.isBlank()) {
                if (explicit.chars().anyMatch(Character::isWhitespace) || !explicit.equals(explicit.trim())) {
                    error(field, "@SettingId value must not contain whitespace: '" + explicit + "'");
                } else {
                    Element previous = explicitSettingIds.putIfAbsent(explicit, field);
                    if (previous != null) {
                        error(field, "Duplicate @SettingId '" + explicit + "' in " + field.getEnclosingElement());
                    }
                }
            }
        }
    }

    private boolean concreteClass(TypeElement type) {
        if (type.getKind() != ElementKind.CLASS || type.getModifiers().contains(Modifier.ABSTRACT)) return false;
        return !(type.getEnclosingElement() instanceof TypeElement) || type.getModifiers().contains(Modifier.STATIC);
    }

    private boolean hasNoArgConstructor(TypeElement type) {
        boolean declared = false;
        for (Element enclosed : type.getEnclosedElements()) {
            if (enclosed.getKind() != ElementKind.CONSTRUCTOR) continue;
            declared = true;
            if (((ExecutableElement) enclosed).getParameters().isEmpty()) return true;
        }
        return !declared;
    }

    private boolean isSubtype(TypeMirror candidate, String contractName) {
        TypeElement contract = processingEnv.getElementUtils().getTypeElement(contractName);
        if (contract == null) return false;
        return processingEnv.getTypeUtils().isAssignable(
                processingEnv.getTypeUtils().erasure(candidate),
                processingEnv.getTypeUtils().erasure(contract.asType()));
    }

    private static String stringValue(Map<String, AnnotationValue> values, String key) {
        AnnotationValue value = values.get(key);
        Object raw = value == null ? null : value.getValue();
        return raw instanceof String string ? string : null;
    }

    private static List<String> stringList(Map<String, AnnotationValue> values, String key) {
        AnnotationValue value = values.get(key);
        if (value == null || !(value.getValue() instanceof List<?> raw)) return List.of();
        List<String> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            if (item instanceof AnnotationValue entry && entry.getValue() instanceof String string) out.add(string);
        }
        return out;
    }

    private static boolean invalidIdentifier(String value) {
        return value == null || value.isBlank() || value.chars().anyMatch(Character::isWhitespace)
                || !value.equals(value.trim());
    }

    private static String normalizeKey(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeCommandId(String raw) {
        if (raw == null) return null;
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (!value.isEmpty() && value.charAt(0) == '@') value = value.substring(1);
        if (value.isEmpty() || value.chars().anyMatch(Character::isWhitespace)) return null;
        return value;
    }

    private boolean isMainIndex() {
        return processingEnv.getOptions().getOrDefault(INDEX_NAME_OPTION, "main").equals("main");
    }

    private void error(Element element, String message) {
        processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
    }

    private Map<String, AnnotationValue> annotationValues(Element element, String name) {
        Map<String, AnnotationValue> result = new TreeMap<>();
        for (AnnotationMirror annotation : element.getAnnotationMirrors()) {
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

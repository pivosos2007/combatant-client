# Combatant Client

Combatant is an open-source utility and PvP client for **Minecraft 26.3 on Fabric**.

The project provides configurable combat, movement, visual, automation, HUD, and UI features, together with an addon API. The current source version is **0.4.1**.

Combatant is already usable, but it is not feature-complete. Some areas still need refinement, compatibility coverage is incomplete, and the public documentation is still being prepared.

## Screenshots

### HUD

![Combatant HUD](img-readme/hud.png)

### ClickGUI modules

![Combatant ClickGUI modules](img-readme/modules.png)

### Theme menu

![Combatant theme menu](img-readme/themes.png)

## Guides

- [`Configs and HUD Guide`](CONFIGS_AND_HUD.md) - config profiles, `.cbcfg` files, loading profiles, and HUD element setup.
- [`Client Commands`](CLIENT_COMMANDS.md) - command syntax, aliases, descriptions, and optional mod requirements.
- [`Changelog`](CHANGELOG.md) - history of client updates, anticheat presets, modules, and performance improvements.

## Features

Combatant includes:

- configurable PvP, movement, utility, and automation systems;
- visual information, world customization, and post-processing effects;
- a custom ClickGUI, HUD editor, theme system, and shareable `.cbcfg` configuration profiles;
- custom rendering and scripting infrastructure;
- built-in food and saturation information through AppleSkin, and equipment comparisons through GearDiff;
- an addon API for extending the client;
- optional integration with supported third-party mods.

The guides above cover configuration profiles, HUD setup, and client commands.

## Requirements

Combatant requires:

- Minecraft 26.3
- Fabric Loader 0.19.5 or newer
- Fabric API [`0.163.0+26.3`](https://modrinth.com/mod/fabric-api/version/0.163.0%2B26.3)
- Java 25
- Sodium [`0.9.2` for Minecraft 26.3](https://modrinth.com/mod/sodium/version/mc26.3-0.9.2-fabric)

The build versions are defined in [`gradle.properties`](gradle.properties); runtime dependency constraints are declared in [`fabric.mod.json`](src/main/resources/fabric.mod.json).

Addon/API projects should target the same Minecraft, Fabric Loader, Fabric API, Java, and Sodium versions as the client.

## Bundled integrations

The client jar includes these dependencies; separate installation is not required:

- **AppleSkin 3.0.10**: food, saturation, exhaustion, and healing previews, configured through Combatant's food settings.
- **GearDiff 1.3.0**: equipment comparison tooltips with configurable comparison details. Its attribute math also supports Combatant's equipment selection.
- **GeckoLib 5.5.7**: model and animation support.

AppleSkin and GearDiff settings are available in **ClickGUI → Settings → Main Settings**, in their respective sections.

## Optional mod compatibility

Combatant includes compatibility integrations for Iris, ImmediatelyFast, ViaFabricPlus, Entity Culling, More Culling, Sodium Extra, Litematica, SeedCrackerX, Xaero's Minimap, and Xaero's World Map. Install the corresponding mod and its dependencies to use its integration.

The Xaero integration can create, list, and remove waypoints through the `@xaero` command; see [`Client Commands`](CLIENT_COMMANDS.md) for syntax and optional mod requirements.

## How to install

1. Install Minecraft 26.3 with Fabric Loader 0.19.5.
2. Use Java 25 for the game profile.
3. Download the Combatant jar for Minecraft 26.3 from the project's GitHub release, or build it from source.
4. Download the required dependency jars:
   - Fabric API [`0.163.0+26.3`](https://modrinth.com/mod/fabric-api/version/0.163.0%2B26.3)
   - Sodium [`0.9.2` for 26.3](https://modrinth.com/mod/sodium/version/mc26.3-0.9.2-fabric)
5. Put the Combatant jar, Fabric API, and Sodium into your Minecraft `mods` folder.
6. Start the Fabric 26.3 profile.

## Renderer backends

Combatant supports both renderer backends available for Minecraft 26.3:

- OpenGL
- Vulkan

Combatant's Iris shaderpack integration targets the OpenGL backend.

## Contributing

Contributions are welcome.

Contributions can be small or large: serious feature work, bug fixes, compatibility updates, visual polish, UI refinements, documentation, localization, diagnostics, and addon API improvements are all useful.

Changes should be useful beyond one private setup. Features tied to one specific server, map, minigame, or network configuration are generally discouraged and are usually better implemented as addons.

Anticheat-specific improvements are acceptable when they provide practical value beyond one server and are supported by clear in-game evidence.

Read [`CONTRIBUTING.md`](CONTRIBUTING.md) before opening a pull request.

## Addons

Combatant includes an addon loader and a versioned addon API.

Use the [`combatant-addon-template`](https://github.com/pivosos2007/combatant-addon-template) repository for a minimal addon project structure, examples, and build instructions.

The addon API is usable, but API stability is not guaranteed before version 1.0.0.

## Shaderpack patches

Combatant includes Iris shaderpack patch manifests for selected shaderpacks. See [`SHADERPACK_PATCHES.md`](SHADERPACK_PATCHES.md) for the currently targeted shaderpack versions and validation workflow.

## Building

Use a **Java 25 JDK** and the repository's Gradle wrapper. The maintained development environment is Windows with IntelliJ IDEA; SVG asset generation uses PowerShell.

```powershell
.\gradlew.bat build
```

The current build produces `build/libs/combatant-0.4.1.jar` for Minecraft **26.3**. To include the development source set and metadata, use:

```powershell
.\gradlew.bat buildDev
```

See [`BUILDING_GUIDELINES.md`](BUILDING_GUIDELINES.md) for native-library and asset-generation details. Use [`gradle.properties`](gradle.properties) and [`build.gradle`](build.gradle) as the source of truth for dependency versions.

## License

Combatant's original source code is licensed under the **GNU General Public License v3.0 only**, unless a file-level notice states otherwise.

Some parts of the project are derived from, adapted from, or designed with reference to other open-source projects and retain their applicable attribution and licensing information.

See:

- [`LICENSE`](LICENSE)
- [`CREDITS.md`](CREDITS.md)
- [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)
- [`THIRD_PARTY_LICENSES/`](THIRD_PARTY_LICENSES/)

## Disclaimer

Combatant is provided without warranty.

Users are responsible for following the rules of the servers and services they use. The maintainers are not responsible for bans, account restrictions, data loss, incompatibilities, or other consequences resulting from use of the client.

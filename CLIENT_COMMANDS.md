# Client Commands

Combatant client commands start with `@` and are handled locally instead of being sent to the server. Use `@help` in chat to browse the commands available in the current installation.

| Command | Aliases | Usage | Description | Requirement |
| --- | --- | --- | --- | --- |
| `@addons` | — | `@addons [list\|scan\|enable\|disable] [id]` | Lists, scans, enables, or disables client addons. | — |
| `@bind` | `@binds`, `@keybind` | `@bind <module> [<key\|combo\|none>]` or `@bind list` | Changes module key binds and lists existing binds. | — |
| `@chataction` | — | `@chataction <token> <action>` | Executes a local action attached to a chat message. | — |
| `@config` | `@cfg`, `@settings` | `@config [save\|load\|reload\|path\|folder]` | Saves, reloads, or locates the active client config. | — |
| `@coordinates` | `@coords`, `@position`, `@pos` | `@coordinates` | Shows the current player coordinates. | — |
| `@echest` | `@enderchest`, `@ec` | `@echest` | Shows the cached ender chest contents. | Enable EnderChestPlus |
| `@enemy` | `@enemies`, `@e` | `@enemy [list\|add\|remove\|toggle\|clear] [player]` | Manages the client enemy list. | — |
| `@errors` | — | `@errors [list\|show <id>\|retry <module>]` | Inspects component failures and retries isolated modules. | — |
| `@friend` | `@friends`, `@f` | `@friend [list\|add\|remove\|toggle\|clear] [player]` | Manages the client friend list. | — |
| `@help` | `@commands`, `@cmds` | `@help [page\|command]` | Shows every available client command with clickable pages. | — |
| `@hide` | `@modulevisibility`, `@showmodule` | `@hide <module> [on\|off\|toggle]` | Hides or shows a module in ModuleList without disabling it. | — |
| `@loadout` | `@hotbar` | `@loadout [save\|show\|apply] [1–3]` or `@loadout cancel` | Saves, previews or restores one of three hotbars. | Enable InventoryPresets to apply |
| `@modules` | `@modulelist`, `@mods` | `@modules [all\|enabled\|combat\|movement\|player\|visuals\|misc] [page]` | Lists modules by state or category. | — |
| `@ping` | `@latency` | `@ping` | Shows the current server latency. | Multiplayer server |
| `@runtime` | `@panic`, `@jarreplace` | `@runtime [status\|panic\|resume\|jar\|replace\|source]` | Shows or changes the client runtime and panic state. | — |
| `@schematic` | `@schem`, `@litematic`, `@build` | `@schematic [menu\|load <name>\|origin [here\|look]\|layer <n\|up\|down>\|materials\|supply [clear\|off]\|unload]` | Opens the schematic menu, loads `.litematic`, `.schem` and `.nbt` files from `schematics/`, sets the origin, picks the layer, lists materials, or marks a supply container. | Litematica |
| `@serverinfo` | `@server`, `@sinfo` | `@serverinfo` | Shows information about the current world or server. | — |
| `@staff` | `@staffs`, `@admin` | `@staff [list\|add\|remove\|toggle\|clear] [player]` | Manages the client staff list. | — |
| `@toggle` | `@t` | `@toggle <module> [on\|off\|toggle]` | Enables, disables, or toggles a module. | — |
| `@tps` | `@servertps` | `@tps` | Shows estimated server ticks per second. | Multiplayer server |
| `@username` | `@name`, `@ign`, `@whoami` | `@username` | Shows the current Minecraft username and UUID. | — |
| `@waypoint` | `@wp`, `@waypoints` | `@waypoint [add\|set <name> [<x> <y> <z>]\|remove <name>\|list\|clear]` | Adds, removes, or lists Combatant waypoints for the current world. | In a world |
| `@xaero` | `@xmark`, `@xwp`, `@marker` | `@xaero here [name...]`; `@xaero [add\|mark\|set] <x\|~> <y\|~> <z\|~> [name...]`; `@xaero [remove\|delete\|rm\|clear] [all\|#\|name]`; `@xaero list` | Adds, lists, or removes Xaero waypoints. `~` uses the current coordinate. | Xaero's Minimap or Xaero's World Map |

Command and argument suggestions appear in chat while typing. `@waypoint` manages Combatant's built-in waypoints; `@xaero` edits Xaero waypoints and requires Xaero's Minimap or Xaero's World Map. Commands supplied by addons may extend this list.

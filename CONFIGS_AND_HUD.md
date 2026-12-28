# Configs and HUD Guide

This guide explains how Combatant profiles work, how to load them, and how to set up HUD elements.

## Config profiles

Combatant config profiles are `.cbcfg` files. They are used to save and load parts of your setup without replacing the whole client config by hand.

The Configs screen has three profile types:

- `Modules` - module enabled state and module settings.
- `Hud` - HUD elements, draggable layout, and HUD element settings.
- `Themes` - ClickGUI/theme settings.

A full shared setup is usually at least one `Modules` profile plus one `Hud` profile. If somebody sends only a modules profile, it will not necessarily include their HUD layout.

Profiles are stored in:

```text
config/combatant/profiles/
```

Inside that folder, profiles are split by type:

```text
config/combatant/profiles/modules/
config/combatant/profiles/hud/
config/combatant/profiles/themes/
```

For a normal Minecraft install this is inside the game directory, usually `.minecraft/config/combatant/profiles/`.

## Configs screen

Open the ClickGUI, go to `Settings`, then open `Configs`.

![Configs screen](img-readme/configs-screen.png)

Use the top tabs to choose what you are working with:

- `Modules` for module profiles.
- `Hud` for HUD profiles.
- `Themes` for theme profiles.

Basic controls:

- `Save` creates a new `.cbcfg` profile from the currently selected type.
- Left click a profile card to select it.
- Click the profile name to rename it.
- The diff button opens a comparison between the selected profile and your current setup.
- The download/apply button loads that profile into the current setup.
- The trash button deletes the profile and its backup. Click it twice in a row to confirm; the first click highlights the button in red and expires after about three seconds. Selecting another profile or switching tabs cancels the pending delete.

`Save` on the main Configs screen creates a new profile. To overwrite an existing selected profile, open its diff panel and use the save action there.

When renaming, `Enter` confirms the new name and `Esc` cancels text editing.

To load a `.cbcfg` file received from someone else, you can put it anywhere under:

```text
config/combatant/profiles/
```

Combatant reads the profile header, detects whether it is a `Modules`, `Hud`, or `Themes` profile, and moves it into the correct folder automatically.

You can also drop `.cbcfg` files directly onto the open `Settings -> Configs` screen. Drag-and-drop imports the files into the correct profile folder, but does not apply them. Select the imported profile and press the apply button when you actually want to use it.

Manual folder placement also works:

- Module profiles go into `config/combatant/profiles/modules/`.
- HUD profiles go into `config/combatant/profiles/hud/`.
- Theme profiles go into `config/combatant/profiles/themes/`.

Then open the Configs screen, select the matching tab, and apply the profile. Files placed under the profiles folder are picked up automatically within a couple of seconds, including while the Configs screen is already open.

## Multiplayer profiles

To keep a separate layout for a server such as Donut SMP, save a `Hud` profile and open its server and world assignments. Choose `This server` while connected, or enter the address you use in Minecraft. Save the assignment. The profile loads on the next connection. Assign a `Modules` profile separately if you also want server-specific module settings.

Host names ignore case, a trailing dot and the default port 25565. Alternate host names and non-default ports need their own assignments. Each address can have one profile of each type. Changes to a loaded, assigned profile are saved automatically.

- **Scoreboard** keeps lines in the body when the server hides every numeric score. Long text is shortened to fit the available width. Choose the vanilla font if the server uses a custom resource pack.
- **InventoryMove** now respects server inventory closes by default in Grim mode. Older profiles may still have `Ignore server inventory close` enabled. Turn it off to let the server manage the inventory screen. Queued clicks are discarded when the server replaces a menu.
- **AutoReconnect** waits on the disconnect screen for the configured delay and stops at the attempt limit. Leave the disconnect screen to cancel a pending retry.

## Hotbar presets

Use `Player → Automation → InventoryPresets` to select one of three hotbars and set optional save and apply keys. The layouts are part of your Modules profile. Enabling the module alone does not move items.

1. Arrange your hotbar. Run `@loadout save 1` to replace preset 1.
2. Run `@loadout show 1` to preview all nine slots. A dash means that slot has no required item. Items in those slots can still supply other slots.
3. Enable InventoryPresets, close any container, and run `@loadout apply 1`. Stand still while it swaps stacks. The result reports any missing stacks.
4. Press the apply key again or run `@loadout cancel` to stop. Manual inventory edits, opening a menu, switching worlds or the five-second timeout also stop the operation. Completed swaps stay in place.

Omit the number to use the selected preset. Presets match item IDs and base potion types. Enchantments, custom names, durability and stack sizes do not distinguish items. The module only swaps whole stacks in your main inventory and hotbar. It leaves armor, offhand and external containers alone.

## QuickDeposit

Enable `Player → Automation → QuickDeposit` and assign its hold key. Turn off ChestStealer first. Open a chest or shulker box, then hold the key while standing still. QuickDeposit moves stackable items from your backpack only when the container already has a matching item with the same components. It can fill empty slots and leaves your hotbar untouched.

Release the key to stop. Changing containers or editing a slot manually requires a new press. Only use the key in storage you intend to fill. Some multiplayer menus look like chests and can assign other actions to inventory clicks.

## Crosshair feedback and crowded hubs

Search for these modules in the ClickGUI. They start disabled.

- **RangeFinder** displays the distance to the current first-person crosshair hit in metres. Choose blocks, entities or both, then set the precision and vertical offset.
- **HitMarker** flashes four fading lines around the crosshair when the server attributes damage to you. Adjust the color, gap, length and duration.
- **KillSound** plays a local cue for deaths following your damage. A later hit from another source clears your credit. Enable mob sounds separately.
- **PlayerHider** hides nearby player models and name tags locally. The default radius is 16 blocks and friends remain visible. Hidden players still have collision and can be targeted.

## Building and navigation

Search for these optional modules in the ClickGUI. They start disabled and save their settings in the Modules profile.

- **LightOverlay** marks sturdy floors with two air blocks above them. A red cross means zero block light. An amber dash means the light is above zero and at or below your threshold. Set the threshold to zero to see only crosses. The overlay ignores skylight and checks loaded areas every four ticks, up to two blocks above and below your feet. It does not predict mob spawns.
- **PlaceAnimation** briefly outlines a block when local placement succeeds. Adjust the glow, outline and duration. The effect can appear before a multiplayer server confirms placement.
- **Compass** shows the direction your camera faces. North is 0° and east is 90°. Adjust the distance from the top to clear other HUD elements, or turn off the numeric bearing.

## Personal effects

- **Wings** and **Halo** are local third-person cosmetics. Choose two colors and a scale for each. Set flap strength to zero to hold the wings still, or disable the halo's motion. Wings hide while wearing an elytra.
- **LowFire** moves the first-person flames down. Increase the offset to lower them further. NoRender can still hide the flames entirely.
- **KeySounds** plays a wood, bamboo or stone click for each gameplay key press. Adjust volume and pitch under Misc → Client. Held-key repeats, chat and menus stay silent.

## HUD element list

Open `Settings -> HUD` to manage draggable HUD elements.

![HUD settings screen](img-readme/hud_settings_screen.png)

Basic controls:

- `LMB` toggles a HUD element on or off.
- `RMB` opens settings for that HUD element.
- Open an element's settings to edit its widget position.
- `Esc` closes the ClickGUI.
- `Alt+H` hides the on-screen hints.

If a HUD element is enabled but still not visible, check its own settings and make sure it is not placed off-screen or hidden by a condition.

## Editing a HUD element

Right click a HUD element to open its settings panel.

![HUD element editor](img-readme/hud_element_editor.png)

The editor can contain toggles, sliders, mode selectors, colors, and other settings depending on the element. The example above shows `HudNotifier`, but the same idea applies to other HUD elements.

Useful controls:

- Change values directly in the settings panel.
- Use `Only this` when you want to focus on one element while editing.
- Hold `Alt` while dragging if you need to move without widget linking.
- Press `Esc` to close the editor.
- Press `Alt+H` to hide hints.

After editing, save a `Hud` profile if you want to keep or share the layout.

## Main settings

`Settings -> Main Settings` contains global Combatant behavior.

![Main settings](img-readme/mainsettings.png)

The left list switches setting groups. The right panel contains the actual settings for the selected group.

Basic controls:

- `LMB` changes a focused setting.
- Use the left list to switch setting groups.
- Use the mouse wheel to scroll long setting lists.
- `Alt+H` hides the on-screen hints.

## FAQ

### What is a `.cbcfg` file?

A `.cbcfg` file is a Combatant profile file. It can store module settings, HUD settings, or theme settings depending on which profile tab created it.

### Does one profile contain everything?

No. Profiles are split by type. To share a full setup, share the relevant `Modules`, `Hud`, and optionally `Themes` profiles.

### Can I share profiles with another user?

Yes. Send the `.cbcfg` file. The other user can drag it onto `Settings -> Configs` or put it anywhere under `config/combatant/profiles/`; Combatant will detect the profile type from the file.

### Why did applying a profile skip some settings?

The profile may reference modules, HUD elements, settings, or addons that are not present in the current install. The apply status can report missing owners or missing values.

### How do I back up my setup?

Save the profiles you care about, then back up `config/combatant/profiles/`. For a full setup, include `modules`, `hud`, and `themes`.

### How do I reset a bad HUD layout?

Apply a known good `Hud` profile, disable the broken element from `Settings -> HUD`, or move it again through position editing.

### Do addon modules work with profiles?

Addon module settings can be part of module profiles, but the same addon must be installed when the profile is applied. If the addon is missing, those entries may be skipped.

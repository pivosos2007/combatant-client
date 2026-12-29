export function modulesFixture(width, height, progress = 1) {
  const palette = { surface: '#FF111521', raised: '#FF222532', field: '#FF191B21', text: '#FFFFFFFF',
    muted: '#FFC3C4C6', border: '#55333333', accent: '#FFEE9955', accentSoft: '#FFFABC66',
    onAccent: '#FF000000', selected: '#FF444444', danger: '#FFFF8888' };
  const panels = ['combat', 'movement', 'player', 'visuals', 'misc'].map(id => ({
    id, label: id, icon: 'swords', groups: [{ id: 'basic', label: 'General', labelWidth: 19 }], filter: 'basic',
    modules: [{ id, label: 'Very long example module label', enabled: true, available: true }],
  }));
  panels[1].modules.push(...Array.from({ length: 40 }, (_, i) =>
    ({ id: 'list-' + i, label: 'Module ' + i, enabled: false, available: true })));
  panels[1].groups.push(...Array.from({ length: 8 }, (_, i) => ({ id: 'group-' + i, label: 'Group ' + i, labelWidth: 18 })));
  panels[0] = { ...panels[0], moduleId: 'alpha', title: 'Alpha', previews: [], settings: [
    { key: 'mode', kind: 'choice', label: 'Mode', editable: true, expanded: progress > 0, progress,
      options: [{ id: 'a', label: 'A', labelWidth: 5, selected: true }, { id: 'b', label: 'B', labelWidth: 5, action: 'workspace:option:b' }] },
    { key: 'flag', kind: 'boolean', label: 'Boolean', editable: true, selected: true, action: 'workspace:flag' },
    { key: 'color', kind: 'color', label: 'Color', editable: true, expanded: progress > 0, progress,
      value: '#FF2299AA', hueColor: '#FF00FFFF', alphaAllowed: true, rainbow: true,
      hue: 0.5, saturation: 0.7, brightness: 0.75, alpha: 1 },
    { key: 'range', kind: 'number', label: 'Distance', editable: true, numericValue: 3, min: 0, max: 10, value: '3' },
    { key: 'items', kind: 'item_list', label: 'Items', value: '8', editable: true },
  ] };
  return { width, height, panels, palette, search: '', glass: { liquidGlass: true, glassTint: "#FFB4DBF3", glassPreset: "hud-large", glassTintStrength: 0.16, glassBlurScale: 1.65, glassRefraction: 0.012,
    glassThemeBlend: 0.3 } };
}

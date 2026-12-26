/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { SpectrumFoundation } from '../../api/kits/adobe/spectrum2/foundation.js';
import { SpectrumActionButton } from '../../api/kits/adobe/spectrum2/action-button.js';
import { SpectrumTextField } from '../../api/kits/adobe/spectrum2/text-field.js';
import { SpectrumListView } from '../../api/kits/adobe/spectrum2/list-view.js';

const action = id => `assignments:${id}`;
const at = (node, x, y, w, h) => ui.stack({
  key: `${node.key}:position`, style: ui.absolute(Math.max(0, x), Math.max(0, y), Math.max(1, w), Math.max(1, h)),
  children: [node]
});
const content = (node, w, h) => ui.stack({
  key: `${node.key}:content`, style: {width: Math.max(1, w), height: Math.max(1, h), shrink: 0}, children: [node]
});

const labelOf = (labels, key) => typeof labels[key] === 'string' ? labels[key] : '';
const textNode = (colors, id, value, x, y, width, height, size = 18, strong = false, wrap = false) =>
  SpectrumFoundation.text(`assignments:${id}`, value ?? '', x, y, Math.max(1, width), Math.max(1, height),
    {size, strong, color: colors.text, ...(wrap ? {wrap: true, maxLines: 3} : {ellipsis: true})});
const buttonNode = (colors, id, label, x, y, width, height = 42, fontSize = 17, enabled = true) => {
  const safeWidth = Math.max(32, width);
  const disabled = !enabled;
  const rendered = SpectrumActionButton.render({
    key: `assignments:${id}`, label: label ?? '', width: safeWidth, height, fontSize,
    size: 'L', colors, disabled, onClick: action(id)
  });
  // ConfigBindingsView patches retained button nodes in place; keep the action
  // reference present and let native disabled state fence focus and dispatch.
  const node = {
    ...rendered,
    props: {...rendered.props, disabled, interactive: true},
    events: {...rendered.events, click: action(id)}
  };
  return at(node, x, y, safeWidth, height);
};

// A bindings editor is scoped to the config card which opened it. No profile picker.
export function render(ctx) {
  const p = ctx.props || {};
  const w = Math.max(1, ui.num(ctx.width, 716));
  const h = Math.max(1, ui.num(ctx.height, 422));
  const f = SpectrumFoundation;
  const colors = f.colors(p.colors || {});
  const labels = p.labels && typeof p.labels === 'object' ? p.labels : {};
  const rows = [];
  if (Array.isArray(p.rows)) {
    for (let i = 0; i < p.rows.length; i++) {
      const row = p.rows[i];
      const context = ui.str(row && row.context, '');
      if (!context.length) continue;
      rows.push({
        context,
        label: ui.str(row && row.label, context),
        description: ui.str(row && row.description, '')
      });
    }
  }
  const local = p.local === true;
  const pendingRemoval = p.pendingRemoval === true;
  const fieldDisabled = p.fieldDisabled === true || pendingRemoval;
  const fieldEditing = p.fieldEditing === true && !fieldDisabled;
  const canSave = p.canSave === true;
  const canCancel = p.canCancel === true;
  const canRemove = p.canRemove === true;
  const currentAvailable = p.currentAvailable === true;
  const selectedIds = [];
  for (let i = 0; i < rows.length; i++) {
    if (rows[i].context === p.context) {
      selectedIds.push(p.context);
      break;
    }
  }

  const compact = w < 620 || h < 390;
  let left, right, rx, fieldY, quickY, statusY, footerY, third, listY, listH, editY, editH, kindX, kindW, labelY, labelH;
  if (!compact) {
    const gap = 28;
    left = Math.floor((w - gap) * .48);
    rx = left + gap;
    right = Math.max(1, w - rx);
    fieldY = Math.min(184, Math.max(162, h - 193));
    quickY = fieldY + 57;
    statusY = quickY + 47;
    footerY = Math.max(0, h - 44);
    third = Math.max(1, (right - 16) / 3);
    listY = 130;
    listH = Math.max(1, h - listY);
    editY = 91;
    editH = 27;
    kindX = rx;
    kindW = right;
    labelY = Math.max(0, fieldY - 28);
    labelH = 23;
  } else {
    left = w;
    rx = 0;
    right = w;
    const footerH = 40, statusH = 28, quickH = 40, fieldH = 46, labelH0 = 22, editH0 = 24;
    footerY = Math.max(0, h - footerH - 6);
    statusY = Math.max(0, footerY - statusH - 4);
    quickY = Math.max(0, statusY - quickH - 4);
    fieldY = Math.max(0, quickY - fieldH - 6);
    labelY = Math.max(0, fieldY - labelH0 - 2);
    editY = Math.max(0, labelY - editH0 - 4);
    editH = editH0;
    labelH = labelH0;
    kindX = Math.min(w, Math.max(1, Math.floor((w - 8) * .58) + 8));
    kindW = Math.max(1, w - kindX);
    third = Math.max(1, (w - 16) / 3);
    listY = 108;
    listH = Math.max(1, Math.max(listY, editY - 6) - listY);
  }

  const backW = compact ? Math.min(104, Math.max(64, Math.floor(w * .26))) : 104;
  const titleX = Math.min(w, backW + 12);
  const titleW = Math.max(1, w - titleX);
  const profileY = compact ? 46 : 50;
  const profileH = compact ? 28 : 31;
  const connectionsY = compact ? 78 : 91;
  const connectionsH = compact ? 24 : 27;
  const editModeW = compact ? Math.max(1, Math.min(w, Math.floor((w - 8) * .58))) : right;
  const kindWidth = compact ? kindW : right;
  const listContentH = Math.max(76, 12 + rows.length * 75);
  const listItems = [];
  for (let i = 0; i < rows.length; i++) {
    const row = rows[i];
    listItems.push({
      id: row.context, label: row.label, description: row.description,
      onClick: action(`edit:${row.context}`)
    });
  }
  const listView = SpectrumListView.render({
    key: 'assignments:rows', width: Math.max(1, left - 8), quiet: true,
    density: 'spacious', titleSize: 19, descriptionSize: 16,
    selectionMode: 'single', selectedIds, colors, allowReservedKeys: true,
    items: listItems
  });
  const emptyVisible = rows.length === 0 ? 1 : 0;
  const emptySurface = f.rect('assignments:empty:surface', 0, 0, Math.max(1, left - 8), 82, 10,
    f.withOpacity(colors.surface, 0.55), f.withOpacity(colors.border, 0.35), 0.8,
    {style: {opacity: emptyVisible}});
  const emptyBase = textNode(colors, 'empty', labelOf(labels, 'empty_profile'), 8, 12, left - 16, 70, 17, false, true);
  const empty = {
    ...emptyBase,
    style: {...emptyBase.style, opacity: emptyVisible},
    props: {...emptyBase.props, interactive: false, pointerEvents: 'none'}
  };
  const fieldH = compact ? 46 : 50;
  const fieldFontSize = compact ? 18 : 20;
  const currentW = compact ? Math.max(1, Math.floor((w - 8) / 2)) : Math.max(1, (right - 10) / 2);
  const newServerX = compact ? currentW + 8 : rx + Math.max(1, (right + 10) / 2);
  const newServerW = compact ? Math.max(1, w - newServerX) : Math.max(1, (right - 10) / 2);
  const footerH = compact ? 40 : 42;
  const footerFont = compact ? 15 : 16;
  const quickH = compact ? 40 : 42;
  const quickFont = compact ? 15 : 16;

  const children = [
    buttonNode(colors, 'back', labelOf(labels, 'back'), 0, 0, backW, 42),
    textNode(colors, 'title', labelOf(labels, 'title'), titleX, 0, titleW, 42, compact ? 20 : 21, true, true),
    textNode(colors, 'profile_name', p.profileName, 0, profileY, w, profileH, compact ? 19 : 21, true, true),
    textNode(colors, 'connections', labelOf(labels, 'connections'), 0, connectionsY, left, connectionsH, compact ? 16 : 18, true, true),
    ui.scroll({key:'assignments:list', style:ui.absolute(0,listY,left,listH,{overflow:'scroll-y'}),
      wheelStep:48,children:[
        emptySurface,
        content(listView, Math.max(1, left - 8), Math.max(listContentH, compact ? listH : 0)),
        empty
      ]}),
    textNode(colors, 'edit_mode', pendingRemoval ? labelOf(labels, 'deleting_assignment') :
      p.editingExisting === true ? labelOf(labels, 'editing_assignment') : labelOf(labels, 'new_assignment'),
      rx, editY, editModeW, editH, compact ? 16 : 18, true, true),
    textNode(colors, 'kind', labelOf(labels, local ? 'local' : 'server'), compact ? kindX : rx,
      compact ? editY : 117, compact ? kindWidth : right, compact ? editH : 23, 17),
    textNode(colors, 'address_label', labelOf(labels, local ? 'world_folder' : 'server_address'), rx, labelY, right, labelH,
      compact ? 16 : 17, true, true),
    at(SpectrumTextField.render({key:'assignments:address',width:right,labelHidden:true,
      fontSize:fieldFontSize,fieldHeight:fieldH,disabled:fieldDisabled,focused:fieldEditing,
      value:fieldEditing?'':ui.str(p.value,''),
      placeholder:fieldEditing?'':labelOf(labels,local?'world_hint':'server_hint'),
      colors,onClick:action('address')}),rx,fieldY,right,fieldH),
    buttonNode(colors, 'current_world', ui.str(p.currentLabel, labelOf(labels, local ? 'current_world' : 'current_server')),
      rx, quickY, currentW, quickH, quickFont, currentAvailable),
    buttonNode(colors, 'new_server', labelOf(labels, 'new_server'), newServerX, quickY, newServerW, quickH, quickFont),
    textNode(colors, 'assigned', p.assignedSummary, rx, statusY, right, compact ? 28 : 34, compact ? 15 : 16, false, true),
    buttonNode(colors, 'remove', labelOf(labels, 'remove'), rx, footerY, third, footerH, footerFont, canRemove),
    buttonNode(colors, 'cancel', labelOf(labels, 'cancel'), rx + third + 8, footerY, third, footerH, footerFont, canCancel),
    buttonNode(colors, 'save', ui.str(p.saveLabel, labelOf(labels, 'save')), rx + 2 * (third + 8), footerY, third, footerH, footerFont, canSave)
  ];
  return ui.stack({key:'assignments:root',style:ui.absolute(0,0,w,h,{overflow:'hidden'}),children});
}

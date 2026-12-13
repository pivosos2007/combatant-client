/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { settingControl } from './setting-control.js';
import { readCompositePresentation, settings } from './settings.js';
import { range } from './range.js';

// Persisted ItemCooldownRulesValue.Rule domains; the native model admits the whole proposal.
const BOUNDS = Object.freeze({seconds: Object.freeze([0, 3600]), uses: Object.freeze([1, 64]),
  windowSeconds: Object.freeze([0, 3600])});
const CHOICES = Object.freeze({scope: Object.freeze(['always', 'pvp_only', 'pvp_grace']),
  trigger: Object.freeze(['interact_accept', 'consume_finish', 'totem_pop']),
  blockMode: Object.freeze(['none', 'cooldown', 'window', 'any'])});
const KIND = 'cooldown-rules';

function checkDefinition(ruleId, present) {
  if (typeof ruleId !== 'string' || !ruleId.trim() || ruleId.length > 256 || typeof present !== 'function') {
    throw new TypeError('Expected a fixed cooldown rule ID and presentation.');
  }
}

function findRule(rows, id) {
  return Array.isArray(rows) ? rows.find(row => row?.id === id) ?? null : null;
}

function renderProps(props) {
  if (props === null || typeof props !== 'object' || Array.isArray(props) ||
      Object.keys(props).some(key => key !== 'key' && key !== 'state' && key !== 'modifiers')) {
    throw new TypeError('Cooldown rule controls accept only key, state and modifiers.');
  }
  return props;
}

function projectedState(state, ruleId, valid) {
  const current = readCompositePresentation(KIND, state);
  if (current === null) return null;
  const row = findRule(current.display, ruleId);
  if (row === null) return null;
  if (!valid(row)) throw new TypeError('Invalid projected cooldown rule field.');
  return current;
}

function replacement(rows, row, field, value, preview) {
  if (row[field] === value) return preview ? rows : null;
  return settings.collectionProposal(KIND, rows,
    {type: 'replace', id: row.id, item: {...row, [field]: value}});
}

/** A fixed rule/field numeric slider uses one existing native DRAG catalog owner.
 * The callback always builds its replacement from the fresh complete committed list. */
function defineNumeric(ruleId, field, hops, present) {
  checkDefinition(ruleId, present);
  if (typeof field !== 'string' || !Object.hasOwn(BOUNDS, field)) throw new TypeError('Unknown numeric cooldown rule field.');
  const [min, max] = BOUNDS[field];
  const valid = row => Number.isInteger(row[field]) && row[field] >= min && row[field] <= max;
  const Owner = settingControl.defineComposite(KIND, hops, {}, (_props, _scope, controlled) => {
    const row = findRule(controlled.value, ruleId);
    return present(Object.freeze({ruleId, field, value: row[field], min, max,
      editing: controlled.editing, readOnly: controlled.readOnly, disabled: controlled.disabled,
      onClick: controlled.onClick}));
  });
  return Object.freeze({
    render(props) {
      return Owner({...renderProps(props), state: projectedState(props.state, ruleId, valid)});
    },
    edit(props) {
      const row = findRule(props?.committed, ruleId);
      if (row === null || !valid(row)) {
        if (props?.event?.type === 'dragBegin') return null;
        if (props?.event?.type === 'dragEnd') {
          const action = props.event.action;
          return typeof action === 'string' && !action.includes(':') ? settingControl.cancelEdit(props) : null;
        }
      }
      return settingControl.dragComposite(props, KIND, current => {
        const target = findRule(current.committed, ruleId);
        const value = range.pointerValue('i32', current.event, min, max);
        return target === null || !valid(target) || value === null ? null :
          replacement(current.committed, target, field, value, true);
      });
    },
  });
}

/** A fixed rule/field boolean or enum selector uses an existing passive CLICK shell.
 * Intents are local to the fixed declaration, never an index or a model write capability. */
function defineDiscrete(ruleId, field, hops, present) {
  checkDefinition(ruleId, present);
  const toggle = field === 'enabled';
  if (!toggle && (typeof field !== 'string' || !Object.hasOwn(CHOICES, field))) throw new TypeError('Unknown discrete cooldown rule field.');
  const choices = toggle ? null : CHOICES[field];
  const valid = row => toggle ? typeof row[field] === 'boolean' : choices.includes(row[field]);
  const Owner = settingControl.defineCompositeActions(KIND, hops, {}, (_props, _scope, member) => {
    const row = findRule(member.value, ruleId);
    return present(Object.freeze({ruleId, field, key: member.key, choice: toggle ? row[field] : member.intent,
      selected: member.selected, disabled: member.disabled, readOnly: member.readOnly, onClick: member.onClick}));
  });
  return Object.freeze({
    render(props) {
      renderProps(props);
      const state = projectedState(props.state, ruleId, valid);
      const row = state === null ? null : findRule(state.display, ruleId);
      const members = row === null ? [] : toggle ? [{key: 'toggle', intent: 'toggle', disabled: false,
        selected: row[field]}] : choices.map(choice => ({key: choice, intent: choice, disabled: false,
        selected: choice === row[field]}));
      return Owner({...props, state, members});
    },
    edit(props) {
      const intent = settingControl.primaryIntent(props);
      const row = findRule(props?.committed, ruleId);
      if (intent === null || row === null || !valid(row)) return null;
      if (toggle ? intent !== 'toggle' : !choices.includes(intent)) return null;
      const proposal = replacement(props.committed, row, field, toggle ? !row[field] : intent, false);
      return proposal === null ? null : settingControl.applyComposite(props, KIND, proposal);
    },
  });
}

export const cooldownRuleControl = Object.freeze({defineNumeric, defineDiscrete});

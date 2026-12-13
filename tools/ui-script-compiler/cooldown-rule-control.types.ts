/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { cooldownRuleControl } from '../../src/main/resources/assets/combatant/ui/api/cooldown-rule-control.js';
import { slider } from '../../src/main/resources/assets/combatant/ui/api/slider.js';
import { control } from '../../src/main/resources/assets/combatant/ui/api/control.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import type { UiCompositeCatalogState } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
import type { UiSettingCallbackProps, UiCooldownRule } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
const Slider=slider.define('Rule',{present:p=>({children:ui.text(String(p.value))})});
const Radio=control.defineButton('Choice','radio',{present:()=>({})});
const Seconds=cooldownRuleControl.defineNumeric('minecraft:ender_pearl','seconds',1,c=>{
  const field:'seconds'=c.field;void field;return Slider({key:'seconds',...c});
});
const Scope=cooldownRuleControl.defineDiscrete('minecraft:ender_pearl','scope',1,c=>{
  const choice:UiCooldownRule['scope']=c.choice;void choice;
  return Radio({key:c.key,selected:c.selected,disabled:c.disabled,onClick:c.onClick});
});
declare const state:UiCompositeCatalogState<'cooldown-rules'>;
declare const color:UiCompositeCatalogState<'color'>;
declare const callback:UiSettingCallbackProps<readonly UiCooldownRule[]>;
Seconds.render({key:'seconds',state});Scope.render({key:'scope',state});Seconds.edit(callback);
// @ts-expect-error a color binding is not a cooldown rule binding
Seconds.render({key:'seconds',state:color});
// @ts-expect-error no slots are silently consumed
Scope.render({key:'scope',state,children:'not supported'});
// @ts-expect-error no alternate numeric domain
cooldownRuleControl.defineNumeric('id','enabled',1,()=>ui.box({}));
// @ts-expect-error only bool and enum choices
cooldownRuleControl.defineDiscrete('id','seconds',1,()=>ui.box({}));
// @ts-expect-error the render projection cannot authorize a command
Seconds.edit(state);

/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { settings, type UiSettingView } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
import type { UiInt64, UiRenderContext } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import type { UiMountedActionRef } from '../../src/main/resources/assets/combatant/ui/api/actions.js';
import { settingControl, type UiBooleanGroupState, type UiSettingReadOnlyReasons, type UiSettingCallbackProps, type UiSettingEditCommand, type UiSettingScalarPreview } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
import { control } from '../../src/main/resources/assets/combatant/ui/api/control.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
const booleanView: UiSettingView<'boolean'> = { revision: 1n, committed: false, display:false, editing:false, writable:true };
const longView: UiSettingView<'long'> = { revision: 0, committed: 9007199254740993n, display:9007199254740993n, editing:false,writable:true };
const a: UiMountedActionRef<'toggle'> | undefined = settings.toggle(booleanView,'toggle')?.onClick;
const exact: UiInt64 | undefined = settings.read('long',longView)?.display;
export function render(ctx: UiRenderContext<{ flag: UiSettingView<'boolean'> | null }>) {
  return settings.toggle(ctx.props.flag,'toggle',1);
}
// @ts-expect-error a numeric view is not a boolean binding
settings.toggle(longView,'toggle');
// @ts-expect-error the declared kind fixes the scalar type
settings.read('string',longView);
// @ts-expect-error missing is distinct from explicitly unavailable
settings.read('boolean',undefined);
// @ts-expect-error unsupported native scalar kind
settings.read('color',booleanView);
// @ts-expect-error view is read-only
booleanView.committed = true;
// @ts-expect-error safe transport may return bigint
const numberOnly: number | undefined = exact;
void a; void numberOnly;

const memberKit = control.defineButton('TypedMember','checkbox',{present:()=>({children:ui.text('Option')})});
const Group = settingControl.defineGroup(1, {}, (props, scope, member) => {
  if (member.readOnly) {
    const reason: string = member.reason;
    void reason;
  } else {
    const reason: null = member.reason;
    void reason;
  }
  return memberKit({key:member.key,selected:member.selected,disabled:member.disabled,onClick:member.onClick});
});
declare const groupState: UiBooleanGroupState;
const reasons: UiSettingReadOnlyReasons = {MODEL_READ_ONLY:'model',HOST_READ_ONLY:'host',GROUP_READ_ONLY:'group'};
Group({key:'group',state:groupState,options:['first'],reasons});
Group({key:'group',state:null,options:[],reasons});
// @ts-expect-error catalog group requires explicit localized reason mapping
Group({key:'group',state:groupState,options:['first']});
// @ts-expect-error scalar view is not a group
Group({key:'group',state:{...booleanView,available:true},options:['first'],reasons});
// @ts-expect-error localized reason map must cover all known read-only states
Group({key:'group',state:groupState,options:['first'],reasons:{MODEL_READ_ONLY:'model'}});

// Wire kinds fix both the callback value type and the proposed value type.
declare const booleanInput: UiSettingCallbackProps<boolean>;
declare const longInput: UiSettingCallbackProps<UiInt64>;
declare const numberInput: UiSettingCallbackProps<number>;
declare const textCallback: UiSettingCallbackProps<string>;
const longApply: UiSettingEditCommand | null = settingControl.applyScalar(longInput,'i64',9007199254740993n);
const clearDraft: UiSettingScalarPreview<'f32'> | null = settingControl.previewScalar(numberInput,'f32',null);
settingControl.applyScalar(booleanInput,'boolean',false);
settingControl.applyScalar(textCallback,'text','');
settingControl.beginEdit(numberInput);
settingControl.commitEdit(numberInput);
settingControl.cancelEdit(numberInput);
// @ts-expect-error a text proposal is not an i64
settingControl.applyScalar(longInput,'i64','1');
// @ts-expect-error a boolean callback is not an i32 callback
settingControl.applyScalar(booleanInput,'i32',1);
// @ts-expect-error f32 is not an i64 bigint channel
settingControl.previewScalar(numberInput,'f32',1n);
// @ts-expect-error null is an explicit invalid preview, not a scalar apply
settingControl.applyScalar(numberInput,'f32',null);
// @ts-expect-error composite color is not a scalar command
settingControl.applyScalar(numberInput,'color',1);
// @ts-expect-error discriminated wire tuple rejects the wrong scalar payload
const bad: UiSettingEditCommand = ['apply',1,2,3,'i64','1'];
void longApply; void clearDraft; void bad;

// A numeric catalog slider consumes the current detached snapshot and explicit host bounds.
import { slider } from '../../src/main/resources/assets/combatant/ui/api/slider.js';
const RangeKit = slider.define<{editing: boolean}>('TypedRange',{
  present: (props, projection) => ({children:ui.text(String(props.value + projection.fraction))})
});
const BoundSlider = settingControl.defineSlider('double',1,{},(props,scope,controlled)=>
  RangeKit({key:'range',...controlled}));
BoundSlider({key:'range',min:0,max:10,state:{available:true,revision:0,committed:1,display:2,editing:true,writable:true}});
BoundSlider({key:'range',min:0,max:10,state:null});
// @ts-expect-error exact i64 is not a binary64 slider display
settingControl.defineSlider('long',1,{},()=>ui.button({}));
// @ts-expect-error bounds belong to host props, not presentation defaults
settingControl.defineSlider('double',1,{min:0},()=>ui.button({}));
// @ts-expect-error missing host maximum
BoundSlider({key:'range',min:0,state:null});
// @ts-expect-error controlled value is not a presentation default
settingControl.defineSlider('double',1,{value:0},()=>ui.button({}));
// @ts-expect-error native activation is not a presentation default
settingControl.defineSlider('double',1,{onClick:'fake'},()=>ui.button({}));
// @ts-expect-error read-only policy is not a presentation default
settingControl.defineSlider('float',1,{readOnly:false},()=>ui.button({}));
// @ts-expect-error boolean state is not a numeric slider snapshot
BoundSlider({key:'range',min:0,max:10,state:{...booleanView,available:true}});

import { textField } from '../../src/main/resources/assets/combatant/ui/api/text-field.js';
const TextKit = textField.define<{editing: boolean}>('TypedText',{
  present: props => ({children:ui.text(props.text)})
});
const BoundText = settingControl.defineTextField(1,{},(props,scope,controlled)=>
  TextKit({key:'editor',...controlled}));
BoundText({key:'name',state:{available:true,revision:0,committed:'a',display:'',editing:true,writable:true}});
BoundText({key:'name',state:null});
// @ts-expect-error a numeric view is not a text snapshot
BoundText({key:'name',state:{...longView,available:true}});
// @ts-expect-error text is owned by the native snapshot
settingControl.defineTextField(1,{text:'fake'},()=>ui.button({}));
// @ts-expect-error a setting snapshot is required
BoundText({key:'name'});

import type { UiColorSettingSnapshot, UiSettingCompositeApply, UiSettingCompositePreview } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
declare const colorInput: UiSettingCallbackProps<UiColorSettingSnapshot>;
declare const listInput: UiSettingCallbackProps<readonly string[]>;
const colorApply: UiSettingCompositeApply<'color'> | null = settingControl.applyComposite(colorInput,'color',{argb:-1,rainbow:true});
const listPreview: UiSettingCompositePreview<'string-list'> | null = settingControl.previewComposite(listInput,'string-list',['b','a']);
const compositeEdit: UiSettingEditCommand | null = settingControl.previewComposite(colorInput,'color',null);
settingControl.beginEdit(colorInput);
settingControl.commitEdit(listInput);
settingControl.cancelEdit(colorInput);
// @ts-expect-error color callback is not an ordered list snapshot
settingControl.applyComposite(colorInput,'string-list',['a']);
// @ts-expect-error semantic color is not a resolved ARGB scalar
settingControl.applyComposite(colorInput,'color',-1);
// @ts-expect-error null is a preview-only invalid proposal
settingControl.applyComposite(listInput,'string-list',null);
// @ts-expect-error native wire uses a color tuple, not the semantic proposal object
const badComposite: UiSettingEditCommand = ['apply',1,2,3,'color',{argb:-1,rainbow:true}];
void colorApply; void listPreview; void compositeEdit; void badComposite;

import type { UiColorListSnapshot, UiCooldownRule, UiGradientSettingSnapshot } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
declare const colorsInput: UiSettingCallbackProps<UiColorListSnapshot>;
declare const rulesInput: UiSettingCallbackProps<readonly UiCooldownRule[]>;
declare const gradientInput: UiSettingCallbackProps<UiGradientSettingSnapshot>;
const colorsApply: UiSettingCompositeApply<'color-list'> | null =
  settingControl.applyComposite(colorsInput,'color-list',[{id:'a',override:null}]);
const rulesApply: UiSettingEditCommand | null = settingControl.applyComposite(rulesInput,'cooldown-rules',rulesInput.committed);
const gradientPreview: UiSettingCompositePreview<'gradient'> | null =
  settingControl.previewComposite(gradientInput,'gradient',gradientInput.display);
settingControl.beginEdit(gradientInput);
settingControl.commitEdit(colorsInput);
// @ts-expect-error fallback and revision metadata are not the color-list proposal
settingControl.applyComposite(colorsInput,'color-list',colorsInput.committed);
// @ts-expect-error null override is explicit, not an omitted field
settingControl.applyComposite(colorsInput,'color-list',[{id:'a'}]);
// @ts-expect-error invalid scope literal
settingControl.applyComposite(rulesInput,'cooldown-rules',[{...rulesInput.committed[0],scope:'ALWAYS'}]);
// @ts-expect-error gradient stops use stable string IDs, not indices
settingControl.previewComposite(gradientInput,'gradient',{enabled:true,angleDegrees:0,stops:[{id:0,position:0,argb:-1,rainbow:false}]});
// @ts-expect-error wire gradient is a tuple, not the read snapshot
const badGradient: UiSettingEditCommand = ['apply',1,2,3,'gradient',gradientInput.committed];
void colorsApply; void rulesApply; void gradientPreview; void badGradient;

import type { UiBooleanSettingState, UiCatalogSliderState, UiCatalogTextState,
  UiSettingCatalogReceipt, UiScalarCatalogState } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
const scalarReceipt = {receiptSequence:9007199254740993n,receiptResult:'COMMITTED',receiptEditId:0} as const;
const scalarFlags = {available:true,revision:0,editing:false,writable:true} as const;
const receivedBoolean: UiBooleanSettingState = {...scalarFlags,committed:true,display:true,...scalarReceipt};
const receivedSlider: UiCatalogSliderState<'double'> = {...scalarFlags,committed:2,display:2,...scalarReceipt};
const receivedText: UiCatalogTextState = {...scalarFlags,committed:'name',display:'name',...scalarReceipt};
const receiptOnly = (state: UiScalarCatalogState<'boolean' | 'double' | 'string'>): UiSettingCatalogReceipt | null =>
  state?.available === true ? state : null;
receiptOnly(receivedBoolean); receiptOnly(receivedSlider); receiptOnly(receivedText);
const ReceiptSlider = settingControl.defineSlider('double',1,{},(props,_scope,c)=>{
  const result: UiSettingCatalogReceipt['receiptResult'] = props.state?.receiptResult;
  void result;
  return RangeKit({key:'range',...c});
});
ReceiptSlider({key:'range',min:0,max:10,state:receivedSlider});
BoundText({key:'name',state:receivedText});
// @ts-expect-error receipt fields are published as a complete triplet
const partialReceipt: UiCatalogSliderState<'double'> = {...scalarFlags,committed:2,display:2,receiptResult:'COMMITTED'};
// @ts-expect-error busy commands do not replace the admitted receipt
const busyReceipt: UiCatalogTextState = {...receivedText,receiptResult:'BUSY'};
// @ts-expect-error unavailable state must not expose a receipt
const redactedReceipt: UiBooleanSettingState = {available:false,editing:false,writable:false,...scalarReceipt};
// @ts-expect-error a detached presentation is not an edit capability
settingControl.applyScalar(receivedSlider,'f64',2);
void partialReceipt; void busyReceipt; void redactedReceipt;

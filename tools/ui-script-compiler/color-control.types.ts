/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { colorControl, type UiColorControlProps } from '../../src/main/resources/assets/combatant/ui/api/color-control.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { paint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
const Control = colorControl.define<{label: string}>('color', {
  present: (props, projection, scope) => ({children: [ui.text({text: props.label + projection.hex}),
    ui.box({key: scope.localKey, ...paint.linear(projection.transparent, projection.opaque)})]}),
});
const props: UiColorControlProps = {value: -2147483648, channel:'alpha', hueHint:30, supportsAlpha:true, onClick:'activate'};
Control({...props,label:'Opacity',key:'alpha'});
// @ts-expect-error a resolved color is a signed numeric value, not a string
Control({...props,label:'Opacity',value:'#80000000'});
// @ts-expect-error the host must supply a finite hue hint
Control({value:0,channel:'alpha',supportsAlpha:true,onClick:'activate',label:'Opacity'});
// @ts-expect-error unsupported channels
Control({...props,label:'Opacity',channel:'red'});
// @ts-expect-error only primary activation is supported
Control({...props,label:'Opacity',onSecondaryClick:'other'});
// @ts-expect-error color projections are read-only
colorControl.project(0,0).alphaByte = 12;

import { settings, type UiCompositeCatalogState, type UiCatalogColorChannelProps } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
import type { UiColorSettingSnapshot, UiGradientSettingSnapshot } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
declare const colorState: UiCompositeCatalogState<'color'>;
declare const gradientState: UiCompositeCatalogState<'gradient'>;
declare const listState: UiCompositeCatalogState<'string-list'>;
const colorView: UiColorSettingSnapshot | undefined = settings.readComposite('color',colorState)?.display;
const gradientView: UiGradientSettingSnapshot | undefined = settings.readComposite('gradient',gradientState)?.display;
const channelProps: UiCatalogColorChannelProps | null = settings.catalogColorChannel(colorState,'hue',0,'@mounted.1.settingEdit');
if (channelProps) Control({key:'channel',label:'Hue',...channelProps});
settings.readComposite('string-list',listState);
settings.readComposite('color-list',null);
settings.readComposite('cooldown-rules',{available:false,writable:false,editing:false});
// @ts-expect-error a gradient view is not a color snapshot
settings.catalogColorChannel(gradientState,'hue',0,'action');
// @ts-expect-error kind fixes the native payload type
settings.readComposite('color',listState);
// @ts-expect-error receipt metadata is readonly
if (colorState?.available) colorState.receiptSequence = 1;
// @ts-expect-error missing state is not an explicit unavailable snapshot
settings.readComposite('gradient',undefined);
void colorView; void gradientView;

import type { UiColorListSnapshot, UiCooldownRule, UiSettingCallbackProps } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
import { settingControl } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
declare const listCallback: UiSettingCallbackProps<readonly string[]>;
declare const colorsCallback: UiSettingCallbackProps<UiColorListSnapshot>;
declare const rulesCallback: UiSettingCallbackProps<readonly UiCooldownRule[]>;
const moved = settings.collectionProposal('string-list',listCallback.committed,{type:'step',id:'a',direction:'later'});
if (moved !== null) settingControl.applyComposite(listCallback,'string-list',moved);
const inserted = settings.collectionProposal('color-list',colorsCallback.committed,{type:'insert',item:{id:'x',override:null},beforeId:null});
if (inserted !== null) settingControl.applyComposite(colorsCallback,'color-list',inserted);
const reordered = settings.collectionProposal('cooldown-rules',rulesCallback.committed,{type:'move',id:'x',beforeId:'y'});
if (reordered !== null) settingControl.applyComposite(rulesCallback,'cooldown-rules',reordered);
// @ts-expect-error stable IDs are strings, not visible indices
settings.collectionProposal('string-list',listCallback.committed,{type:'remove',id:0});
// @ts-expect-error insertion requires an explicit anchor or null
settings.collectionProposal('string-list',listCallback.committed,{type:'insert',item:'x'});
// @ts-expect-error the kind fixes the row type
settings.collectionProposal('color-list',colorsCallback.committed,{type:'replace',id:'x',item:'x'});
// @ts-expect-error gradient has separate endpoint and position semantics
settings.collectionProposal('gradient',gradientView!,{type:'remove',id:'x'});
// @ts-expect-error returned proposal is readonly
if (moved !== null) moved.push('x');

import type { UiGradientProposalOperation } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
import type { UiGradientSettingProposal } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
declare const gradientCallback: UiSettingCallbackProps<UiGradientSettingSnapshot>;
const gradientOperation: UiGradientProposalOperation = {type:'move',id:'start',position:0,beforeId:null};
const gradientProposal: UiGradientSettingProposal | null = settings.gradientProposal(gradientCallback.committed,gradientOperation);
if (gradientProposal !== null) settingControl.previewComposite(gradientCallback,'gradient',gradientProposal);
settings.gradientProposal(gradientCallback.committed,{type:'insert',stop:{id:'new',position:0.5,argb:-1,rainbow:false}});
settings.gradientProposal(gradientCallback.committed,{type:'recolor',id:'start',color:{argb:-1,rainbow:false}});
// @ts-expect-error native capability metadata is necessary for constructing a proposal
settings.gradientProposal({enabled:true,angleDegrees:0,stops:[]},{type:'remove',id:'a'});
// @ts-expect-error stable stop IDs are not numeric indices
settings.gradientProposal(gradientCallback.committed,{type:'move',id:0,position:0.5});
// @ts-expect-error move must provide a position
settings.gradientProposal(gradientCallback.committed,{type:'move',id:'start'});
// @ts-expect-error new stop must carry its complete semantic color
settings.gradientProposal(gradientCallback.committed,{type:'insert',stop:{id:'new',position:0.5,argb:-1}});
// @ts-expect-error result is readonly
if (gradientProposal !== null) gradientProposal.stops[0].position = 0.1;

// A mounted composite wrapper accepts only its declared native catalog kind.
const MountedColor = settingControl.defineColorChannel('alpha',1,{},(_props,_scope,controlled)=>{
  const channel: 'alpha' = controlled.channel;
  void channel;
  return Control({key:'channel',label:'Alpha',...controlled});
});
MountedColor({key:'color',state:colorState,hueHint:30});
MountedColor({key:'color',state:null,hueHint:30});
// @ts-expect-error a different catalog kind cannot supply a color channel
MountedColor({key:'color',state:gradientState,hueHint:30});
// @ts-expect-error host hue hint is required
MountedColor({key:'color',state:colorState});
// @ts-expect-error native activation is not a presentation default
settingControl.defineColorChannel('area',1,{onClick:'other'},()=>ui.button({}));
// @ts-expect-error channel is fixed in the definition
settingControl.defineColorChannel('hue',1,{channel:'alpha'},()=>ui.button({}));
const MountedGradient = settingControl.defineComposite('gradient',1,{},(_props,_scope,controlled)=>{
  const value: UiGradientSettingSnapshot = controlled.value;
  return ui.button({onClick:controlled.onClick,disabled:controlled.disabled,children:ui.text(String(value.angleDegrees))});
});
MountedGradient({key:'gradient',state:gradientState});
MountedGradient({key:'gradient',state:null});
// @ts-expect-error gradient snapshot cannot be replaced with a color snapshot
MountedGradient({key:'gradient',state:colorState});
// @ts-expect-error controlled value is not a presentation default
settingControl.defineComposite('gradient',1,{value:gradientView},()=>ui.button({}));

import type { UiCompositeActionMember, UiCatalogCompositeActionPresentation } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
import { control } from '../../src/main/resources/assets/combatant/ui/api/control.js';
const ActionMember = control.defineButton('TypedCompositeAction','action',{present:()=>({children:ui.text('Action')})});
const SelectActionMember = control.defineButton('TypedCompositeSelect','checkbox',{present:()=>({children:ui.text('Select')})});
const actionMembers: readonly UiCompositeActionMember[] = [{key:'remove:a',intent:'remove:a',disabled:false}];
const BoundActions = settingControl.defineCompositeActions('string-list',1,{},(_props,_scope,controlled)=>{
  const view: UiCatalogCompositeActionPresentation<'string-list'> = controlled;
  const data: readonly string[] = view.value;
  void data;
  const button = {key:controlled.key,onClick:controlled.onClick,disabled:controlled.disabled};
  return controlled.selected === undefined ? ActionMember(button) : SelectActionMember({...button,selected:controlled.selected});
});
BoundActions({key:'list',state:listState,members:actionMembers});
BoundActions({key:'list',state:null,members:[]});
const intent: string | null = settingControl.primaryIntent(listCallback);
// @ts-expect-error a different payload kind is not a string-list catalog state
BoundActions({key:'list',state:gradientState,members:actionMembers});
// @ts-expect-error per-member disabled decision is explicit
BoundActions({key:'list',state:listState,members:[{key:'a',intent:'remove:a'}]});
// @ts-expect-error stable member key is a string, not an array index
BoundActions({key:'list',state:listState,members:[{key:0,intent:'remove:a',disabled:false}]});
// @ts-expect-error host member projection cannot be a presentation default
settingControl.defineCompositeActions('string-list',1,{members:actionMembers},()=>ui.button({}));
// @ts-expect-error render catalog state is not a fresh input callback
settingControl.primaryIntent(listState);
void intent;

import type { UiCollectionRowPolicy, UiCollectionIntentOperation } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
import type { UiSettingCompositeApply } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
const rowPolicy: UiCollectionRowPolicy = {canRemove:true,canMoveEarlier:true,canMoveLater:false};
const rowMembers: readonly UiCompositeActionMember[] = settings.collectionRowActions('string-list','a',rowPolicy);
BoundActions({key:'list',state:listState,members:rowMembers});
settings.collectionRowActions('color-list',{id:'a',override:null},rowPolicy);
settings.collectionRowActions('cooldown-rules',rulesCallback.committed[0],rowPolicy);
const rowOperation: UiCollectionIntentOperation | null = settings.collectionIntentOperation('string-list',rowMembers[0].intent);
const rowApply: UiSettingCompositeApply<'string-list'> | null = settingControl.applyCollectionIntent(listCallback,'string-list');
// @ts-expect-error collection kind fixes the row shape
settings.collectionRowActions('string-list',{id:'a',override:null},rowPolicy);
// @ts-expect-error full-source policy must explicitly include both directions
settings.collectionRowActions('string-list','a',{canRemove:true,canMoveEarlier:true});
// @ts-expect-error gradient stops use a separate editor contract
settings.collectionRowActions('gradient',gradientCallback.committed.stops[0],rowPolicy);
// @ts-expect-error callback type is determined by the declared collection kind
settingControl.applyCollectionIntent(colorsCallback,'string-list');
// @ts-expect-error a render snapshot is not a fresh callback
settingControl.applyCollectionIntent(listState,'string-list');
void rowOperation; void rowApply;

import type { UiCompositeActionRow } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
const typedRows: readonly UiCompositeActionRow<string>[] = [{key:'a',data:'Alpha',members:rowMembers}];
const BoundRows = settingControl.defineCompositeRows('string-list',1,{},
  (_props,_scope,row: UiCompositeActionRow<string>)=>ui.text(row.data),
  (_props,_scope,row,controlled)=>ActionMember({key:controlled.key,onClick:controlled.onClick,disabled:controlled.disabled}));
BoundRows({key:'rows',state:listState,rows:typedRows});
BoundRows({key:'rows',state:null,rows:[]});
// @ts-expect-error a different payload kind is not a string-list catalog state
BoundRows({key:'rows',state:gradientState,rows:typedRows});
// @ts-expect-error row data is typed by the declaration
BoundRows({key:'rows',state:listState,rows:[{key:'a',data:1,members:rowMembers}]});
// @ts-expect-error rows cannot be retained in presentation defaults
settingControl.defineCompositeRows('string-list',1,{rows:typedRows},()=>null,()=>ui.button({}));

import type { UiVirtualCompositeAccess, UiVirtualCompositeRow, UiCatalogVirtualCompositeActionPresentation } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
declare const access: UiVirtualCompositeAccess;
type VirtualRowData = Readonly<{value: string; policy: UiCollectionRowPolicy}>;
const typedWindowRows: readonly UiVirtualCompositeRow<VirtualRowData>[] = [{key:'a',data:{value:'a',policy:rowPolicy}}];
const BoundWindow = settingControl.defineCompositeVirtualRows('string-list','list-index',2,{},
  (row: UiVirtualCompositeRow<VirtualRowData>)=>settings.collectionRowActions('string-list',row.data.value,row.data.policy),
  (_props,_scope,row)=>ui.text(row.data.value),
  (_props,_scope,_row,c: UiCatalogVirtualCompositeActionPresentation)=>{
    // @ts-expect-error full model data is only available to native callbacks, not window members
    void c.committed;
    return ActionMember({key:c.key,onClick:c.onClick,disabled:c.disabled});
  });
BoundWindow({key:'window',access,rows:typedWindowRows,viewportStyle:{width:150,height:90}});
BoundWindow({key:'window',access:null,rows:[]});
// @ts-expect-error the full state is not part of a virtual window projection
BoundWindow({key:'window',access,rows:typedWindowRows,state:listState});
// @ts-expect-error do not smuggle the full native state through the compact access field
BoundWindow({key:'window',access:listState,rows:typedWindowRows});
// @ts-expect-error row payload stays typed
BoundWindow({key:'window',access,rows:[{key:'a',data:1}]});
// @ts-expect-error virtual payload must not carry precomputed actions
BoundWindow({key:'window',access,rows:[{...typedWindowRows[0],members:rowMembers}]});
// @ts-expect-error the virtual owner owns its structural style
BoundWindow({key:'window',access,rows:[],viewportStyle:{overflow:'hidden'}});
// @ts-expect-error gradient editing has a separate stop lifecycle
settingControl.defineCompositeVirtualRows('gradient','index',2,{},()=>[],()=>null,()=>ui.button({}));

import type { UiSettingDragCommand, UiSettingScalarPreview, UiSettingCompositePreview } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
declare const numericDragCallback: UiSettingCallbackProps<number>;
const numericDrag: UiSettingDragCommand<UiSettingScalarPreview<'f32'>> | null =
  settingControl.dragScalar(numericDragCallback,'f32',p=>{
    const phase: 'dragUpdate' = p.event.type;
    const button: 0 = p.event.button;
    const editing: true = p.editing;
    void phase; void button; void editing;
    return p.event.width > 0 ? p.event.localX / p.event.width : null;
  });
const compositeDrag: UiSettingDragCommand<UiSettingCompositePreview<'gradient'>> | null =
  settingControl.dragComposite(gradientCallback,'gradient',p=>settings.gradientProposal(p.committed,
    {type:'move',id:'left',position:p.event.localX/p.event.width}));
// @ts-expect-error scalar proposer cannot return a string for numeric kind
settingControl.dragScalar(numericDragCallback,'i32',()=> '42');
// @ts-expect-error gradient kind requires a gradient callback snapshot
settingControl.dragComposite(listCallback,'gradient',()=>null);
// @ts-expect-error the projector returns a complete semantic proposal, not a wire tuple
settingControl.dragComposite(gradientCallback,'gradient',()=>[true,0,[]]);
// @ts-expect-error read-side state is not an authoritative callback
settingControl.dragComposite(gradientState,'gradient',()=>null);
void numericDrag; void compositeDrag;

import type { UiSettingFocusedCommand, UiSettingScalarApply } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
declare const textCallback: UiSettingCallbackProps<string>;
const focusedTextCommand: UiSettingFocusedCommand<UiSettingScalarApply<'text'>, UiSettingScalarPreview<'text'>> | null =
  settingControl.focusedScalar(textCallback,'text',p=>{
    if(p.event.type==='textInput') {
      const value = p.display+p.event.text;
      return p.editing ? {type:'preview',value} : {type:'apply',value};
    }
    const repeat: boolean = p.event.repeat;
    return repeat || !p.editing ? null : {type:'cancel'};
  });
const focusedGradientCommand: UiSettingFocusedCommand<UiSettingCompositeApply<'gradient'>, UiSettingCompositePreview<'gradient'>> | null =
  settingControl.focusedComposite(gradientCallback,'gradient',p=>({type:'preview',value:
    settings.gradientProposal(p.committed,{type:'set-angle',angleDegrees:90})}));
// @ts-expect-error a text proposal must be a complete string
settingControl.focusedScalar(textCallback,'text',()=>({type:'apply',value:42}));
// @ts-expect-error only Preview accepts a null value
settingControl.focusedScalar(textCallback,'text',()=>({type:'apply',value:null}));
// @ts-expect-error a render snapshot is not a native input callback
settingControl.focusedComposite(gradientState,'gradient',()=>({type:'cancel'}));
// @ts-expect-error the router accepts semantic proposals, not wire tuples
settingControl.focusedComposite(gradientCallback,'gradient',()=>({type:'preview',value:[true,90,[]]}));
// @ts-expect-error drag coordinates are not part of focused input
settingControl.focusedScalar(textCallback,'text',p=>({type:'apply',value:String(p.event.localX)}));
void focusedTextCommand; void focusedGradientCommand;

import { range, type UiPointerGeometry } from '../../src/main/resources/assets/combatant/ui/api/range.js';
import type { UiColorSettingProposal } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
declare const geometry: UiPointerGeometry;
declare const colorPointerCallback: UiSettingCallbackProps<UiColorSettingSnapshot>;
const sliderPointer = settingControl.dragScalar(numericDragCallback,'f32',p=>range.pointerValue('f32',p.event,0,1));
const colorPointer = settingControl.dragComposite(colorPointerCallback,'color',p=>
  colorControl.pointerProposal(p.committed,'alpha',0,p.event,'y',true));
const stopPointer = settingControl.dragComposite(gradientCallback,'gradient',p=>{
  const position=range.pointerFraction(p.event);
  return position===null?null:settings.gradientProposal(p.committed,{type:'move',id:'left',position});
});
if(colorView) {
  const proposal: UiColorSettingProposal | null = colorControl.pointerProposal(colorView,'area',90,geometry);
  // @ts-expect-error SV orientation is fixed
  colorControl.pointerProposal(colorView,'area',90,geometry,'y');
  // @ts-expect-error a semantic color proposal is readonly
  if(proposal) proposal.argb=0;
}
// @ts-expect-error i64 cannot use approximate pointer interpolation
range.pointerValue('i64',geometry,0,100);
// @ts-expect-error axis is a closed union
range.pointerFraction(geometry,'z');
// @ts-expect-error local geometry requires the native extent
range.pointerFraction({localX:2,localY:1});
// @ts-expect-error raw color bits do not carry the native color capabilities
colorControl.pointerProposal(-1,'hue',0,geometry);
void sliderPointer; void colorPointer; void stopPointer;

import { textField, type UiTextSelection } from '../../src/main/resources/assets/combatant/ui/api/text-field.js';
const parsedInt: number | null = range.parseValue('i32','42');
const parsedLong: number | bigint | null = range.parseValue('i64','9223372036854775807');
const parsedFloat: number | null = range.parseValue('f32','0.1');
const selection: UiTextSelection = {start:0,end:1};
const replacement: string | null = textField.replaceSelection('ab',selection,'界');
// @ts-expect-error a numeric editor token is a string, not an already parsed value
range.parseValue('i32',42);
// @ts-expect-error not a numeric wire kind
range.parseValue('text','42');
// @ts-expect-error i64 proposals may require bigint
const inexactLong: number | null = range.parseValue('i64','9223372036854775807');
// @ts-expect-error both host selection offsets are required
textField.replaceSelection('ab',{start:0},'x');
// @ts-expect-error selection uses numeric UTF-16 offsets
textField.replaceSelection('ab',{start:'0',end:1},'x');
// @ts-expect-error a rejected replacement is nullable
const nonnullableReplacement: string = textField.replaceSelection('ab',selection,'x');
void parsedInt; void parsedLong; void parsedFloat; void replacement; void inexactLong; void nonnullableReplacement;


// Native event and receipt discriminants: no visual state or new runtime exports.
import type { UiSettingControlEvent, UiSettingPointerEvent, UiSettingEditReceipt,
  UiSettingCatalogReceipt, UiBooleanGroupApply, UiBooleanGroupPreview, UiSettingEditCommand } from
  '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
type ExtractedDragUpdate = Extract<UiSettingControlEvent, {type: 'dragUpdate'}>;
const exactUpdate: ExtractedDragUpdate = {type:'dragUpdate',action:'@mounted.settingEdit',button:0,
  x:1,y:2,localX:1,localY:2,width:100,height:20};
const exactPointer: UiSettingPointerEvent<'dragUpdate'> = exactUpdate;
// @ts-expect-error a distinct phase cannot inhabit the extracted update event
const wrongPhase: ExtractedDragUpdate = {...exactUpdate,type:'dragBegin'};
declare const nativeReceipt: UiSettingEditReceipt;
if(nativeReceipt.status === 'DELIVERED') {
  const exactId: number | bigint = nativeReceipt.bindingId;
  const exactSequence: number | bigint = nativeReceipt.sequence;
  void exactId; void exactSequence;
} else {
  const absent: undefined = nativeReceipt.result;
  void absent;
}
const delivered: UiSettingEditReceipt = {status:'DELIVERED',bindingId:1,sequence:2,
  acceptedThrough:2,result:'PREVIEWED',editId:0};
const noCommand: UiSettingEditReceipt = {status:'NO_COMMAND'};
// @ts-expect-error DELIVERED requires a complete reply
const incompleteReceipt: UiSettingEditReceipt = {status:'DELIVERED',result:'COMMITTED'};
// @ts-expect-error PENDING is not exposed as a previous receipt
const pendingReceipt: UiSettingEditReceipt = {status:'PENDING'};
// @ts-expect-error a delivery failure carries no semantic reply
const failedReceipt: UiSettingEditReceipt = {status:'FAILED',result:'INVALID'};
// @ts-expect-error semantic results are a closed native enum
const wrongResult: UiSettingEditReceipt = {...delivered,result:'SUCCESS'};
const catalogReceipt: UiSettingCatalogReceipt = {receiptSequence:2,receiptResult:'PREVIEWED',receiptEditId:0};
const noCatalogReceipt: UiSettingCatalogReceipt = {};
// @ts-expect-error native catalog publishes all receipt fields together
const incompleteCatalogReceipt: UiSettingCatalogReceipt = {receiptResult:'PREVIEWED'};
// @ts-expect-error busy commands cannot replace a catalog receipt
const busyCatalogReceipt: UiSettingCatalogReceipt = {...catalogReceipt,receiptResult:'BUSY'};
const groupPreview: UiBooleanGroupPreview = ['preview',1,3,2,'boolean-group',null];
const groupCommand: UiSettingEditCommand = groupPreview;
// @ts-expect-error Apply must contain a complete proposal
const invalidGroupApply: UiBooleanGroupApply = ['apply',1,2,0,'boolean-group',null];
declare const groupInput: UiSettingCallbackProps<Readonly<Record<string,boolean>>>;
const groupApply: UiBooleanGroupApply | null = settingControl.toggleGroupOption(groupInput);
const groupOptionApply: UiBooleanGroupApply | null = settingControl.toggleOption(groupInput,'a');
const booleanApply: UiSettingScalarApply<'boolean'> | null = settingControl.toggleBoolean(
  {} as UiSettingCallbackProps<boolean>);
void exactPointer; void wrongPhase; void noCommand; void incompleteReceipt; void pendingReceipt;
void failedReceipt; void wrongResult; void noCatalogReceipt; void incompleteCatalogReceipt;
void busyCatalogReceipt; void groupCommand; void invalidGroupApply; void groupApply;
void groupOptionApply; void booleanApply;

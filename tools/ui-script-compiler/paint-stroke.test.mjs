/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { ui } = await import(new URL('ui.js', api));
globalThis.ui = ui;
const { paint, color } = await import(new URL('paint.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));
const { buildTemplate } = await import(new URL('../modules/clickgui/settings_panel.js', api));

// BEGIN FIXTURE
let checks = 0;
const eq = (a,b) => { assert.deepEqual(a,b); checks++; };
const bad = f => { assert.throws(f, TypeError); checks++; };
const find = (n,k) => n.key === k ? n : n.children.map(c => find(c,k)).find(Boolean);
for (const [a,b] of [['#00123456','#FF654321'],['#FF123456','#00654321'],
  ['#80123456','#80654321'],['#00123456','#00654321'],['#abcdef','#10123456']]) {
  const input = paint.linear(a,b,37.25,-2.5), stroke = paint.stroke(input);
  const start = color.normalize(a), end = color.normalize(b);
  eq(stroke,{stroke:color.alphaByte(start)>=color.alphaByte(end)?start:end,
    strokeStartColor:start,strokeEndColor:end,strokeAngle:37.25,strokeOffset:-2.5});
  eq(Object.isFrozen(stroke),true);
  const node = ui.box({key:'box',...paint.linear('#000000','#FFFFFF'),...stroke,strokeWidth:1});
  eq(node.props.strokeStartColor,start);
  eq(node.props.strokeEndColor,end);
}
const solid = paint.stroke(paint.solid('#123456'));
eq(solid,{stroke:'#FF123456',strokeTopLeftColor:'#FF123456',strokeTopRightColor:'#FF123456',
  strokeBottomRightColor:'#FF123456',strokeBottomLeftColor:'#FF123456'});
const corners = paint.stroke(paint.corners('#00000000','#22334455','#FFAABBCC','#80123456'));
eq(corners,{stroke:'#FFAABBCC',strokeTopLeftColor:'#00000000',strokeTopRightColor:'#22334455',
  strokeBottomRightColor:'#FFAABBCC',strokeBottomLeftColor:'#80123456'});
const fill = {startColor:'#00123456',endColor:'#FF654321',angle:90,offset:0};
const result = renderTracked(ctx=>paint.stroke(ctx.props.fill),{props:{fill}});
for (const field of Object.keys(fill)) eq(result.dependencies.some(([kind,path]) =>
  kind==='value' && path.join('.')==='props.fill.'+field),true);
eq(result.tree,paint.stroke(fill));
for (const input of [null, [], {}, {fill:'#123456',...fill}, {fill:'#bad'},
  {...fill,angle:Infinity},{...fill,offset:'0'}, {...fill,[Symbol('extra')]:1},
  Object.defineProperty({},'fill',{value:'#123456'}),Object.create({fill:'#123456'})]) bad(()=>paint.stroke(input));
let reads=0;
bad(()=>paint.stroke({get fill(){reads++;return '#123456'}})); eq(reads,0);
bad(()=>paint.stroke(new Proxy(fill,{get(t,k,r){return k==='angle'?12:Reflect.get(t,k,r)}})));
// Text paint uses the same fill validation but a distinct native props channel.
const solidText = paint.text(paint.solid('#123456'));
eq(solidText,{color:'#FF123456',textGradient:false});
eq(Object.isFrozen(solidText),true);
const linearText = paint.text(paint.linear('#80123456','#00abcdef',37.2));
eq(linearText,{color:'#80123456',textGradient:true,gradientStartColor:'#80123456',
  gradientEndColor:'#00ABCDEF',gradientAngle:Math.fround(37.2)});
eq(Object.isFrozen(linearText),true);
const textNode = ui.text({key:'painted',text:'label',props:linearText});
eq(textNode.type,'text'); eq(textNode.key,'painted');
eq(textNode.props,{text:'label',...linearText});
const cleared = ui.text({text:'label',props:{...linearText,...solidText}});
eq(cleared.props.textGradient,false); eq(cleared.props.color,'#FF123456');
const trackedText = renderTracked(ctx=>ui.text({text:'label',props:paint.text(ctx.props.fill)}),{props:{fill}});
for (const field of Object.keys(fill)) eq(trackedText.dependencies.some(([kind,path]) =>
  kind==='value' && path.join('.')==='props.fill.'+field),true);
eq(trackedText.tree.props.gradientEndColor,'#FF654321');
eq(paint.text({...fill,offset:-0}).gradientAngle,90);
for (const input of [null, [], {}, paint.corners('#000000','#FFFFFF','#FF0000','#00FF00'),
  paint.stroke(paint.solid('#123456')), {...fill,offset:1}, {...fill,offset:-1},
  {...fill,offset:Number.MIN_VALUE}, {...fill,offset:'0'}, {...fill,angle:Infinity},
  {...fill,endColor:'#bad'}, {...fill,extra:1}, {...fill,[Symbol('extra')]:1},
  Object.defineProperty({},'fill',{value:'#123456'}),Object.create({fill:'#123456'})]) bad(()=>paint.text(input));
reads=0;
bad(()=>paint.text({get fill(){reads++;return '#123456'}})); eq(reads,0);
bad(()=>paint.text(new Proxy(fill,{get(t,k,r){return k==='angle'?12:Reflect.get(t,k,r)}})));
// Exercise the real SettingsPanel publication, not just a synthetic fragment.
for (const [a,b] of [['#00123456','#FF654321'],['#FF123456','#00654321'],['#00123456','#00654321']]) {
  for (const open of [0,.5,1]) {
    const root = buildTemplate({props:{width:180,height:220,open,hudContext:true,strokeA:a,strokeB:b}});
    for (const key of ['settings-panel:stroke','settings-panel:hud-stroke']) {
      const p=find(root,key).props;
      eq(color.alphaByte(p.stroke),Math.max(color.alphaByte(p.strokeStartColor),color.alphaByte(p.strokeEndColor)));
      const factor=key==='settings-panel:stroke'?1:.66;
      eq(p.strokeStartColor,ui.color.alpha(ui.color.alpha(a,open),factor));
      eq(p.strokeEndColor,ui.color.alpha(ui.color.alpha(b,open),factor));
      eq(p.strokeWidth>0,true);
    }
  }
}
// END FIXTURE
console.log('Paint stroke authoring: '+checks+' assertions passed.');

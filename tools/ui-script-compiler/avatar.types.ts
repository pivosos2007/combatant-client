/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { avatar } from '../../src/main/resources/assets/combatant/ui/api/avatar.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
interface Member { id: string | bigint; name: string }
const Group=avatar.defineGroup<Member,{ color:string }>('avatars',{
  renderMember: (member,key,size,ctx)=>avatar.surface({key:String(key),size,
    content:ui.text({text:member.name,style:{color:ctx.color}})}),
  renderOverflow: (hidden)=>ui.text('+'+hidden),
});
Group({key:'team',items:[{id:1n,name:'A'}],size:32,overlap:8,context:{color:'#FFFFFF'}});
// @ts-expect-error a member ID is not a window ordinal or arbitrary object
Group({key:'team',items:[{id:1,name:'A'}],size:32,context:{color:'#FFFFFF'}});
// @ts-expect-error context is typed
Group({key:'team',items:[],size:32,context:{color:1}});
// @ts-expect-error fixed logical size is numeric
avatar.surface({key:'x',size:'32'});

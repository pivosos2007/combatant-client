/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { portal } from "../../src/main/resources/assets/combatant/ui/api/portal.js";
import type { UiPortalOpening, UiPortalOptions } from "../../src/main/resources/assets/combatant/ui/api/portal.js";

const options: UiPortalOptions = {width:120,height:48,side:"bottom",minAnchorWidth:true};
const declaration: UiPortalOpening = portal.opening(options);
const modal: UiPortalOpening = portal.opening({...options,mode:"modal",outsidePrimary:false});
const width: number = modal.width;
const flip: boolean = declaration.flip;
void width; void flip;
// @ts-expect-error required preferred height
portal.opening({width:120});
// @ts-expect-error unsupported placement
portal.opening({width:120,height:48,side:"auto"});
// @ts-expect-error no unknown fields
portal.opening({width:120,height:48,owner:"screen"});
// @ts-expect-error boolean policy is not numeric
portal.opening({width:120,height:48,escape:1});
// @ts-expect-error no coercion of dimensions
portal.opening({width:"120",height:48});
// @ts-expect-error detached declaration is immutable
modal.width = 80;

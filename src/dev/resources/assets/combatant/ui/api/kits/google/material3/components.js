/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/*
 * Combatant - Google Material 3 component skin. All component behavior, geometry and
 * state handling are inherited from the shared AbstractKit; this module contributes
 * only the verified Material 3 palette, typography and design dimensions.
 * Reference: https://github.com/material-components/material-web (Apache-2.0, Google LLC).
 */
import { defineKitFamily } from '../../common/family.js';
import { AbstractKit } from '../../common/abstract.js';
import { kitTheme } from '../../common/base.js';

export class GoogleMaterial3 extends AbstractKit {
  static kitLabel = 'Material 3';
  static font = 'Montserrat';
  static theme = kitTheme;
  static dark = Object.freeze({
    primary: '#FFD0BCFF', onPrimary: '#FF381E72', primaryContainer: '#FF4F378B',
    onPrimaryContainer: '#FFEADDFF', secondaryContainer: '#FF4A4458',
    onSecondaryContainer: '#FFE8DEF8', surface: '#FF141218',
    surfaceContainerLow: '#FF1D1B20', surfaceContainer: '#FF211F26',
    surfaceContainerHigh: '#FF2B2930', surfaceContainerHighest: '#FF36343B',
    onSurface: '#FFE6E0E9', onSurfaceVariant: '#FFCAC4D0',
    outline: '#FF938F99', outlineVariant: '#FF49454F',
    error: '#FFF2B8B5', onError: '#FF601410', inverseSurface: '#FFE6E0E9',
    inverseOnSurface: '#FF322F35', inversePrimary: '#FF6750A4',
  });
  static dimensions = Object.freeze({
    buttonHeight: 40, buttonRadius: 20, switchWidth: 52, switchHeight: 32,
    checkboxTarget: 40, checkboxBox: 18, tabsHeight: 48, chipHeight: 32,
    textFieldHeight: 56, radioTarget: 40, radioOuter: 20,
    iconButtonSize: 40, fabSize: 56, extendedFabHeight: 56,
    sliderHeight: 40, listItemHeight: 56,
  });
}

export const Material3Kit = defineKitFamily('material3', {
  fontFamily: GoogleMaterial3.font,
  palette: { ...GoogleMaterial3.dark, accent: GoogleMaterial3.dark.primary },
});

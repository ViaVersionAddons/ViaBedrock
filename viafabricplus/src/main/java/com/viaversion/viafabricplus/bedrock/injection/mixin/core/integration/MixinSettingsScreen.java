/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2027 RK_01/RaphiMC and contributors
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.viaversion.viafabricplus.bedrock.injection.mixin.core.integration;

import com.viaversion.viafabricplus.api.settings.base.Setting;
import com.viaversion.viafabricplus.bedrock.screen.impl.settings.ActionListEntry;
import com.viaversion.viafabricplus.bedrock.settings.base.ActionSetting;
import com.viaversion.viafabricplus.screen.base.list.VFPListEntry;
import com.viaversion.viafabricplus.screen.impl.SettingsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SettingsScreen.class, remap = false)
public abstract class MixinSettingsScreen {

    @Inject(method = "entry", at = @At("HEAD"), cancellable = true)
    private static void createActionEntry(final Setting setting, final CallbackInfoReturnable<VFPListEntry> cir) {
        if (setting instanceof final ActionSetting actionSetting) {
            cir.setReturnValue(new ActionListEntry(actionSetting));
        }
    }

}

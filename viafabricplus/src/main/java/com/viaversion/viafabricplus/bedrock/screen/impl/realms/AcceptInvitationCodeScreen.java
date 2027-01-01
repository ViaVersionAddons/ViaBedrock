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
package com.viaversion.viafabricplus.bedrock.screen.impl.realms;

import com.viaversion.viafabricplus.screen.base.VFPScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.NonNull;

import java.util.function.Consumer;

public final class AcceptInvitationCodeScreen extends VFPScreen {

    private static final int FIELD_WIDTH = 200;
    private static final int FIELD_HEIGHT = 20;

    private final Consumer<String> codeHandler;

    public AcceptInvitationCodeScreen(final Consumer<String> codeHandler) {
        super(Component.translatable("screen.viafabricplus.accept_invite"), true);

        this.codeHandler = codeHandler;
    }

    @Override
    protected void init() {
        super.init();

        final EditBox codeField = this.addRenderableWidget(new EditBox(this.font, (this.width - FIELD_WIDTH) / 2, this.height / 2 - FIELD_HEIGHT, FIELD_WIDTH, FIELD_HEIGHT, Component.empty()));
        codeField.setHint(Component.translatable("base.viafabricplus.code"));

        this.addFooter(Button.builder(Component.translatable("base.viafabricplus.accept"), _ -> {
            this.codeHandler.accept(codeField.getValue());
            this.onClose();
        }).build());
    }

    @Override
    public void extractRenderState(final @NonNull GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        this.renderScreenTitle(graphics);
    }

}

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
package net.raphimc.viabedrock.viaproxy;

import net.lenni0451.commons.unchecked.function.ThrowingFunction;
import net.lenni0451.reflect.stream.RStream;
import net.raphimc.minecraftauth.msa.model.MsaDeviceCode;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import net.raphimc.viaproxy.ViaProxy;
import net.raphimc.viaproxy.saves.impl.accounts.Account;
import net.raphimc.viaproxy.ui.I18n;
import net.raphimc.viaproxy.ui.ViaProxyWindow;

import javax.swing.*;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.function.Consumer;

final class BedrockUi {

    private BedrockUi() {
    }

    static void install(final ViaProxyWindow window) {
        final Properties language = new Properties();
        load(language, "en_US");
        if (I18n.getCurrentLocale() != null) {
            load(language, I18n.getCurrentLocale());
        }

        final RStream accounts = RStream.of(window.accountsTab);
        final JButton microsoft = accounts.fields().by("addMicrosoftAccountButton").get();
        final JButton bedrock = new JButton(language.getProperty("tab.accounts.add_bedrock.label"));
        microsoft.addPropertyChangeListener("enabled", e -> bedrock.setEnabled(microsoft.isEnabled()));
        bedrock.addActionListener(e -> {
            microsoft.setEnabled(false);
            try {
                final ThrowingFunction<Consumer<MsaDeviceCode>, Account> login = ViaBedrockPlugin::login;
                accounts.methods().by("handleLogin", ThrowingFunction.class).invokeArgs(login);
            } catch (final Throwable t) {
                microsoft.setEnabled(true);
                ViaProxyWindow.showException(t);
            }
        });
        microsoft.getParent().add(bedrock);
        microsoft.getParent().revalidate();

        final JComboBox<?> version = RStream.of(window.generalTab).fields().by("serverVersion").get();
        version.addItemListener(e -> warn(version, language));
        new BedrockRealmsTab(window).add(window.contentPane);
        warn(version, language);
    }

    private static void warn(final JComboBox<?> version, final Properties language) {
        if (!BedrockProtocolVersion.BEDROCK_LATEST.equals(version.getSelectedItem())) {
            return;
        }
        if (ViaProxy.getSaveManager().uiSave.get("notice.bedrock_warning") != null) {
            return;
        }
        ViaProxy.getSaveManager().uiSave.put("notice.bedrock_warning", "true");
        ViaProxy.getSaveManager().save();
        ViaProxyWindow.showWarning("<html><div style='text-align: center;'>" + language.getProperty("tab.general.warning.bedrock_warning.line1") + "<br><b>" + I18n.get("tab.general.warning.risk") + "</b></div></html>");
    }

    private static void load(final Properties language, final String locale) {
        try (InputStream stream = BedrockUi.class.getResourceAsStream("/assets/viabedrock/viaproxy/" + locale + ".properties")) {
            if (stream != null) {
                language.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            }
        } catch (final IOException e) {
            throw new IllegalStateException("Failed to load Bedrock translations", e);
        }
    }

}

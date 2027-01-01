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

import net.lenni0451.commons.swing.GBC;
import net.lenni0451.commons.swing.layouts.VerticalLayout;
import net.lenni0451.reflect.stream.RStream;
import net.raphimc.minecraftauth.MinecraftAuth;
import net.raphimc.minecraftauth.extra.realms.exception.RealmsRequestException;
import net.raphimc.minecraftauth.extra.realms.model.RealmsJoinInformation;
import net.raphimc.minecraftauth.extra.realms.model.RealmsServer;
import net.raphimc.minecraftauth.extra.realms.service.impl.BedrockRealmsService;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viaproxy.ViaProxy;
import net.raphimc.viaproxy.protocoltranslator.viaproxy.ViaProxyConfig;
import net.raphimc.viaproxy.saves.impl.accounts.Account;
import net.raphimc.viaproxy.saves.impl.accounts.BedrockAccount;
import net.raphimc.viaproxy.ui.I18n;
import net.raphimc.viaproxy.ui.UITab;
import net.raphimc.viaproxy.ui.ViaProxyWindow;
import net.raphimc.viaproxy.util.logging.Logger;

import javax.swing.*;
import java.awt.*;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class BedrockRealmsTab extends UITab {

    private Account currentAccount;

    public BedrockRealmsTab(final ViaProxyWindow frame) {
        super(frame, "realms");
    }

    @Override
    public void add(final JTabbedPane tabs) {
        final int javaRealmsIndex = tabs.indexOfTab(this.getName());
        if (javaRealmsIndex >= 0) {
            tabs.setTitleAt(javaRealmsIndex, "Java " + this.getName());
        }
        tabs.addTab("Bedrock " + this.getName(), this.contentPane);
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedComponent() == this.contentPane) {
                this.onTabOpened();
            }
        });
    }

    @Override
    protected void onTabOpened() {
        this.currentAccount = ViaProxy.getConfig().getProxy().getAccount();
        this.contentPane.removeAll();
        this.init(this.contentPane);
        this.contentPane.revalidate();
        this.contentPane.repaint();
    }

    @Override
    protected void init(final JPanel contentPane) {
        contentPane.setLayout(new BorderLayout());
        final JPanel body = new JPanel(new GridBagLayout());
        contentPane.add(body, BorderLayout.NORTH);
        final JLabel status = new JLabel();
        status.setFont(status.getFont().deriveFont(20F));
        body.add(status);

        if (!(this.currentAccount instanceof BedrockAccount account)) {
            status.setText(I18n.get(this.currentAccount == null ? "tab.realms.no_account" : "tab.realms.unsupported_account"));
            return;
        }

        status.setText(I18n.get("tab.realms.availability_check"));
        final BedrockRealmsService service = new BedrockRealmsService(MinecraftAuth.createHttpClient(), ProtocolConstants.BEDROCK_VERSION_NAME, account.getAuthManager().getRealmsXstsToken());
        service.isCompatibleAsync().thenComposeAsync(compatible -> {
            if (!compatible) {
                status.setText(I18n.get("tab.realms.unavailable"));
                return CompletableFuture.completedFuture(null);
            }
            status.setText(I18n.get("tab.realms.loading_worlds"));
            return service.getWorldsAsync();
        }, SwingUtilities::invokeLater).whenCompleteAsync((servers, error) -> {
            if (body.getParent() != contentPane) {
                return;
            }
            if (error != null) {
                status.setText(I18n.get("tab.realms.error_generic_label"));
                Logger.LOGGER.error("Failed to load Bedrock Realms", error);
                ViaProxyWindow.showError(I18n.get("tab.realms.error_generic", error.getMessage()));
            } else if (servers != null) {
                if (servers.isEmpty()) {
                    status.setText(I18n.get("tab.realms.no_worlds"));
                    return;
                }
                status.setText(I18n.get("tab.realms.account", account.getDisplayString()));
                final JPanel worlds = new JPanel(new VerticalLayout(5, 5));
                this.addRealms(worlds, service, servers);
                final JScrollPane scroll = new JScrollPane(worlds);
                scroll.getVerticalScrollBar().setUnitIncrement(10);
                contentPane.add(scroll, BorderLayout.CENTER);
                contentPane.revalidate();
                contentPane.repaint();
            }
        }, SwingUtilities::invokeLater);
    }

    private void addRealms(final JPanel parent, final BedrockRealmsService realmsService, final List<RealmsServer> servers) {
        servers.sort(Comparator.comparing(server -> server.isExpired() || !server.isCompatible()));
        for (RealmsServer server : servers) {
            final JPanel panel = new JPanel();
            panel.setLayout(new GridBagLayout());
            panel.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Table.gridColor")));

            String nameString = "";
            if (server.getOwnerName() != null) {
                nameString += server.getOwnerName() + " - ";
            }
            String versionString = "";
            if (server.getActiveVersion() != null) {
                versionString += " - " + server.getActiveVersion();
            }
            GBC.create(panel).grid(0, 0).weightx(1).insets(5, 5, 0, 5).fill(GBC.HORIZONTAL).add(new JLabel(nameString + server.getNameOr("") + " (" + server.getState() + ")"));
            GBC.create(panel).grid(1, 0).insets(5, 5, 0, 5).anchor(GBC.LINE_END).add(new JLabel(server.getWorldType() + versionString));
            GBC.create(panel).grid(0, 1).insets(5, 5, 0, 5).fill(GBC.HORIZONTAL).add(new JLabel(server.getMotdOr("")));
            final JButton join = new JButton(I18n.get("tab.realms.join"));
            if (server.isExpired()) {
                join.setEnabled(false);
                join.setToolTipText(I18n.get("tab.realms.expired"));
            } else if (!server.isCompatible()) {
                join.setEnabled(false);
                join.setToolTipText(I18n.get("tab.realms.incompatible"));
            }
            GBC.create(panel).grid(1, 1).insets(5, 0, 5, 5).anchor(GBC.LINE_END).add(join);
            join.addActionListener(event -> {
                join.setEnabled(false);
                join.setText(I18n.get("tab.realms.joining"));
                realmsService.joinWorldAsync(server).thenAccept(joinInformation -> SwingUtilities.invokeLater(() -> {
                    join.setEnabled(true);
                    join.setText(I18n.get("tab.realms.join"));
                    if (SwingUtilities.isDescendingFrom(join, this.contentPane) && this.currentAccount == ViaProxy.getConfig().getProxy().getAccount()) {
                        this.setServerAddressAndStartViaProxy(joinInformation);
                    }
                })).exceptionally(e -> {
                    final Throwable cause = e.getCause();
                    SwingUtilities.invokeLater(() -> {
                        join.setEnabled(true);
                        join.setText(I18n.get("tab.realms.join"));
                        if (cause instanceof RealmsRequestException realmsRequestException && realmsRequestException.getErrorCode() == RealmsRequestException.ERROR_TIMELINE_OPT_IN_REQUIRED) {
                            join.setEnabled(false);
                            realmsService.updateWorldStorySettingsAsync(server, null, true).whenCompleteAsync((result, failure) -> {
                                join.setEnabled(true);
                                if (failure == null) {
                                    join.doClick(0);
                                } else {
                                    ViaProxyWindow.showError(I18n.get("tab.realms.error_generic", failure.getMessage()));
                                }
                            }, SwingUtilities::invokeLater);
                        } else {
                            Logger.LOGGER.error("Failed to join realm", cause);
                            ViaProxyWindow.showError(I18n.get("tab.realms.error_generic", cause.getMessage()));
                        }
                    });
                    return null;
                });
            });

            parent.add(panel);
        }
    }

    private void setServerAddressAndStartViaProxy(final RealmsJoinInformation joinInformation) {
        final RStream general = RStream.of(this.viaProxyWindow.generalTab);
        final JButton stateButton = general.fields().by("stateButton").get();
        final JTextField serverAddress = general.fields().by("serverAddress").get();
        final JComboBox<?> serverVersion = general.fields().by("serverVersion").get();
        final JComboBox<?> authMethod = general.fields().by("authMethod").get();
        if (stateButton.isEnabled()) {
            if (!stateButton.getText().equals(I18n.get("tab.general.state.start"))) {
                stateButton.doClick(0); // Stop the running proxy
            }

            switch (joinInformation.getNetworkProtocol()) {
                case RealmsJoinInformation.PROTOCOL_DEFAULT -> serverAddress.setText(joinInformation.getAddress());
                case RealmsJoinInformation.PROTOCOL_NETHERNET -> serverAddress.setText("nethernet-xbox://" + joinInformation.getAddress());
                case RealmsJoinInformation.PROTOCOL_NETHERNET_JSONRPC -> serverAddress.setText("nethernet-xbox-json-rpc://" + joinInformation.getAddress());
                default -> throw new IllegalArgumentException("Unknown realms network protocol: " + joinInformation.getNetworkProtocol());
            }

            serverVersion.setSelectedItem(BedrockProtocolVersion.BEDROCK_LATEST);
            authMethod.setSelectedItem(ViaProxyConfig.AuthMethod.ACCOUNT);
            stateButton.doClick(0);
            this.viaProxyWindow.contentPane.setSelectedIndex(0);
        }
    }

}

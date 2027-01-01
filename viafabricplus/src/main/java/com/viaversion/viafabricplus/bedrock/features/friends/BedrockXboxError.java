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
package com.viaversion.viafabricplus.bedrock.features.friends;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;

public final class BedrockXboxError {

    private BedrockXboxError() {
    }

    public static XboxRequestException response(final String operation, final HttpResponse<String> response) {
        String code = "";
        String message = "";
        try {
            final JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();
            final JsonObject details = body.has("error") && body.get("error").isJsonObject()
                ? body.getAsJsonObject("error") : body;
            code = first(details, "code", "errorCode", "errorcode", "xErr", "XErr");
            message = first(details, "message", "errorMessage", "errormessage", "errorMsg", "description");
            if (message.isBlank() && details != body) {
                message = first(body, "message", "errorMessage", "errorMsg");
            }
        } catch (final RuntimeException _) {
            // Some Xbox endpoints send an empty body for an HTTP error
        }
        return new XboxRequestException(operation, response.statusCode(), code, message);
    }

    public static Component describe(final Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof XboxRequestException request) {
                if (request.status == 401) {
                    return Component.translatable("bedrock_friends.viafabricplus.error.auth");
                }
                if (request.status == 429) {
                    return Component.translatable("bedrock_friends.viafabricplus.error.rate_limit");
                }
                if (request.status >= 500) {
                    return Component.translatable("bedrock_friends.viafabricplus.error.unavailable", request.status);
                }
                if (!request.serviceMessage.isBlank()) {
                    final String code = request.serviceCode.isBlank() ? "HTTP " + request.status : "code " + shorten(request.serviceCode);
                    return Component.translatable("bedrock_friends.viafabricplus.error.service", shorten(request.serviceMessage), code);
                }
                return switch (request.status) {
                    case 403 -> Component.translatable("bedrock_friends.viafabricplus.error.denied");
                    case 404 -> Component.translatable("bedrock_friends.viafabricplus.error.not_found");
                    case 409, 412 -> Component.translatable("bedrock_friends.viafabricplus.error.changed");
                    default -> Component.translatable("bedrock_friends.viafabricplus.error.http", request.status);
                };
            }
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                return Component.translatable("bedrock_friends.viafabricplus.error.timeout");
            }
        }
        Throwable root = error;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        final String message = shorten(root.getMessage());
        return message.isBlank() ? Component.translatable("bedrock_friends.viafabricplus.error.unknown")
            : Component.translatable("bedrock_friends.viafabricplus.error.other", message);
    }

    private static String first(final JsonObject object, final String... keys) {
        for (final String key : keys) {
            if (object.has(key) && object.get(key).isJsonPrimitive()) {
                return object.get(key).getAsString();
            }
        }
        return "";
    }

    private static String shorten(final @Nullable String message) {
        if (message == null) {
            return "";
        }
        final String clean = message.replaceAll("\\s+", " ").strip();
        return clean.length() <= 96 ? clean : clean.substring(0, 93) + "…";
    }

    public static final class XboxRequestException extends IOException {

        private final int status;
        private final String serviceCode;
        private final String serviceMessage;

        private XboxRequestException(final String operation, final int status, final String serviceCode, final String serviceMessage) {
            super(operation + " failed: HTTP " + status + (serviceCode.isBlank() ? "" : ", code " + serviceCode)
                + (serviceMessage.isBlank() ? "" : ", message " + serviceMessage));
            this.status = status;
            this.serviceCode = serviceCode;
            this.serviceMessage = serviceMessage;
        }

    }

}

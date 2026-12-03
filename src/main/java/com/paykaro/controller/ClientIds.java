package com.paykaro.controller;

import com.paykaro.exception.ApiException;

import java.util.regex.Pattern;

final class ClientIds {
    private static final Pattern PATTERN = Pattern.compile("^[A-Za-z0-9_-]{8,64}$");

    static String require(String header) {
        if (header == null || !PATTERN.matcher(header).matches())
            throw new ApiException(400, "MISSING_CLIENT_ID",
                    "Send an X-Client-Id header of 8 to 64 letters, digits, dashes or underscores.");
        return header;
    }
}

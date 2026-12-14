package com.wastelink.common;

import java.util.List;

/** 统一错误返回体。 */
public record ApiError(String code, String message, List<String> details) {

    public ApiError(String code, String message) {
        this(code, message, List.of());
    }
}

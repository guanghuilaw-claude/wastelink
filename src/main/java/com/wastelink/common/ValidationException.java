package com.wastelink.common;

import java.util.List;

/** 带多条明细的校验失败（如合同价格档位不合法）。 */
public class ValidationException extends RuntimeException {

    private final List<String> details;

    public ValidationException(String message, List<String> details) {
        super(message);
        this.details = List.copyOf(details);
    }

    public List<String> getDetails() {
        return details;
    }
}

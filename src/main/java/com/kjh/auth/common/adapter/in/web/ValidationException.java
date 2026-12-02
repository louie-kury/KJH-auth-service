package com.kjh.auth.common.adapter.in.web;
import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import java.util.List;
public final class ValidationException extends RuntimeException {
    final List<FieldError> details;
    public ValidationException(List<FieldError> details) { this.details = details; }
}

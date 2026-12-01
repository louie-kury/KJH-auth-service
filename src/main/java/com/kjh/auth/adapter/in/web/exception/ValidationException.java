package com.kjh.auth.adapter.in.web.exception;
import com.kjh.auth.adapter.in.web.vo.FieldErrorResponseVo;
import java.util.List;
public final class ValidationException extends RuntimeException {
    final List<FieldErrorResponseVo> details;
    public ValidationException(List<FieldErrorResponseVo> details) { this.details = details; }
}

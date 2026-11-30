package com.tiaoxiu.v4.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BizException.class)
    public ResponseEntity<R> biz(BizException e) {
        HttpStatus st = e.getCode() == 401 ? HttpStatus.UNAUTHORIZED
                : e.getCode() == 403 ? HttpStatus.FORBIDDEN : HttpStatus.OK;
        return ResponseEntity.status(st).body(R.fail(e.getCode(), e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public R valid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .findFirst().map(f -> f.getDefaultMessage()).orElse("参数不合法");
        return R.fail(msg);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public R tooLarge(MaxUploadSizeExceededException e) {
        return R.fail("单张附件不能超过 15MB");
    }

    @ExceptionHandler(Exception.class)
    public R other(Exception e) {
        log.error("未处理异常", e);
        return R.fail(500, "服务异常：" + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " - " + e.getMessage()));
    }
}

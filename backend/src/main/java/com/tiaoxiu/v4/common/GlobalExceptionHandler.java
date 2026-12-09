package com.tiaoxiu.v4.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 未知接口：返回 404，不要伪装成 200/500 */
    @ExceptionHandler({org.springframework.web.servlet.resource.NoResourceFoundException.class,
            org.springframework.web.servlet.NoHandlerFoundException.class})
    public ResponseEntity<R> notFound(Exception e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(R.fail(404, "接口不存在：" + e.getMessage()));
    }

    @ExceptionHandler(BizException.class)
    public ResponseEntity<R> biz(BizException e) {
        // 业务码映射为语义一致的 HTTP 状态，避免"失败仍返回 200"
        HttpStatus st = switch (e.getCode()) {
            case 401 -> HttpStatus.UNAUTHORIZED;
            case 403 -> HttpStatus.FORBIDDEN;
            case 404 -> HttpStatus.NOT_FOUND;
            case 409 -> HttpStatus.CONFLICT;
            case 429 -> HttpStatus.TOO_MANY_REQUESTS;
            default -> HttpStatus.BAD_REQUEST;
        };
        return ResponseEntity.status(st).body(R.fail(e.getCode(), e.getMessage()));
    }

    /** 页码、条数等参数类型错误：400，不要 500。 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<R> mismatch(MethodArgumentTypeMismatchException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(R.fail(400, "参数格式不正确：" + e.getName()));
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
    public ResponseEntity<R> other(Exception e) {
        log.error("未处理异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(R.fail(500, "服务异常：" + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " - " + e.getMessage())));
    }
}

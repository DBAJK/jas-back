package jas.jasback.config;

import jas.jasback.com.BaseMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * API 오류 응답 { code: 1, message }
 *   - 업무 오류(IllegalArgumentException · IllegalStateException) : 서비스가 사용자에게 보여 주려고 쓴 문장을 그대로
 *   - 그 밖의 오류(DB · 내부 오류 등) : 사용자에게는 일반 문장만, 원인(SQL · 테이블 이름 등)은 서버 로그에만 남긴다
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final String DEFAULT_MESSAGE = "처리 중 오류가 발생했습니다. 잠시 후 다시 시도하거나 관리자에게 문의해 주세요.";

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public BaseMap handleBusiness(RuntimeException e) {
        log.info("[api] {}", e.getMessage());
        return error(e.getMessage() != null ? e.getMessage() : DEFAULT_MESSAGE);
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public BaseMap handleBadRequest(Exception e) {
        log.info("[api] 요청 값 오류 : {}", e.getMessage());
        return error("요청 값이 올바르지 않습니다.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public BaseMap handleMethod(Exception e) {
        log.info("[api] {}", e.getMessage());
        return error("지원하지 않는 요청입니다.");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public BaseMap handleUploadSize(Exception e) {
        log.info("[api] 업로드 크기 초과 : {}", e.getMessage());
        return error("파일이 너무 큽니다. 올릴 수 있는 크기를 넘었습니다.");
    }

    @ExceptionHandler(Exception.class)
    public BaseMap handleException(Exception e) {
        log.error("[api] 처리 중 오류", e);
        return error(DEFAULT_MESSAGE);
    }

    private static BaseMap error(String message) {
        return new BaseMap().set("code", 1).set("message", message);
    }
}

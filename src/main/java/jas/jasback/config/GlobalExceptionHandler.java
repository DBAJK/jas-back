package jas.jasback.config;

import jas.jasback.com.BaseMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(Exception.class)
    public BaseMap handleException(Exception e) {
        e.printStackTrace();

        return new BaseMap()
                .set("code", 1)
                .set("message", e.getMessage() != null ? e.getMessage() : "서버 내부 오류가 발생했습니다.");
    }
}
package jas.jasback.config;

import jas.jasback.com.BaseMap;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

@RestControllerAdvice(basePackages = "jas.jasback.domain")
public class GlobalResponseAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(MethodParameter returnType, Class converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType,
                                  MediaType selectedContentType, Class selectedConverterType,
                                  ServerHttpRequest request, ServerHttpResponse response) {

        // 파일 다운로드(엑셀 양식 등)는 감싸지 않는다
        if (body instanceof byte[]) {
            return body;
        }

        if (body instanceof BaseMap) {
            BaseMap dataMap = (BaseMap) body;

            if (dataMap.get("code") != null) {
                return dataMap;
            }

            return new BaseMap()
                    .set("code", 0)
                    .set("message", "success")
                    .set("data", dataMap);
        }

        return new BaseMap()
                .set("code", 0)
                .set("message", "success")
                .set("data", body);
    }
}
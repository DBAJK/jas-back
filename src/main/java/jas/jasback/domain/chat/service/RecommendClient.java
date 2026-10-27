package jas.jasback.domain.chat.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import jas.jasback.com.BaseMap;
import jas.jasback.domain.chat.dao.StdDao;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.SocketTimeoutException;
import java.util.Map;

/**
 * jas-mcp AI 추천 API (POST /recommend) 호출
 * - 캐시 : 같은 프로젝트 · 한글명은 24시간 동안 t_rcmd_cache 결과를 쓴다. (성공 결과만 저장)
 *   추천 약어는 프로젝트 표준사전에 따라 달라지므로 jas-mcp 에도 projectId 를 넘긴다.
 * - 로그 : 호출마다 t_rcmd_log 에 남긴다. (jas-mcp 의 meta 포함)
 * - 타임아웃 : jas.mcp.timeout-ms (기본 10초). jas-mcp 는 9초 안에 실패 응답을 준다.
 *
 * 응답 : {status: OK | FAILED, recommendation: {koName, enName, abbr, reason, basedOn[]}, failReason, message, meta}
 */
@Slf4j
@Component
public class RecommendClient {
    private final StdDao stdDao;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final String token;

    public RecommendClient(StdDao stdDao,
                           ObjectMapper objectMapper,
                           @Value("${jas.mcp.url:http://localhost:8000}") String url,
                           @Value("${jas.mcp.token:}") String token,
                           @Value("${jas.mcp.timeout-ms:10000}") int timeoutMs) {
        this.stdDao = stdDao;
        this.objectMapper = objectMapper;
        this.token = token;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(3000);
        requestFactory.setReadTimeout(timeoutMs);
        // 본문을 버퍼링해 Content-Length 를 보낸다 (chunked 전송을 받지 못하는 서버 · 프록시 대비)
        this.restClient = RestClient.builder()
                .baseUrl(url)
                .requestFactory(new BufferingClientHttpRequestFactory(requestFactory))
                .build();
    }

    public BaseMap recommend(String koName, String userId, Integer projectId) {
        long start = System.currentTimeMillis();

        String cached = stdDao.getRcmdCache(new BaseMap().set("koNm", koName).set("projectId", projectId));
        if (cached != null) {
            BaseMap result = fromJson(cached);
            if (result != null) {
                writeLog(koName, userId, projectId, "Y", result, System.currentTimeMillis() - start);
                return result;
            }
        }

        BaseMap result;
        try {
            Map<?, ?> body = restClient.post()
                    .uri("/recommend")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(headers -> {
                        if (token != null && !token.isBlank()) {
                            headers.set("X-Internal-Token", token);
                        }
                    })
                    .body(Map.of("koName", koName, "projectId", projectId))
                    .retrieve()
                    .body(Map.class);
            result = body == null ? failed("INVALID_RESPONSE", "AI 추천 응답이 비어 있습니다.") : toBaseMap(body);

        } catch (ResourceAccessException e) {
            boolean timeout = e.getCause() instanceof SocketTimeoutException;
            log.warn("[recommend] {} : {}", koName, e.getMessage());
            result = timeout
                    ? failed("TIMEOUT", "AI 추천 응답 시간(10초)을 초과했습니다.")
                    : failed("API_ERROR", "AI 추천 서버에 연결할 수 없습니다.");

        } catch (RestClientException e) {
            log.warn("[recommend] {} : {}", koName, e.getMessage());
            result = failed("API_ERROR", "AI 추천 서버 응답 오류입니다.");
        }

        if (isOk(result)) {
            saveCache(koName, projectId, result);
        }
        writeLog(koName, userId, projectId, "N", result, System.currentTimeMillis() - start);
        return result;
    }

    public static boolean isOk(BaseMap result) {
        return result != null && "OK".equals(result.get("status")) && result.get("recommendation") instanceof Map;
    }

    private void saveCache(String koName, Integer projectId, BaseMap result) {
        try {
            BaseMap param = new BaseMap().set("koNm", koName).set("projectId", projectId).set("rcmdJson", toJson(result));
            stdDao.deleteRcmdCache(param);
            stdDao.insertRcmdCache(param);
        } catch (Exception e) {
            // 캐시 저장 실패가 추천 흐름을 막지 않도록 한다. (다른 프로젝트가 같은 한글명을 24시간 안에 캐시한 경우 등)
            log.warn("[recommend] 캐시 저장 실패 : {}", e.getMessage());
        }
    }

    private void writeLog(String koName, String userId, Integer projectId, String cacheYn, BaseMap result, long elapsedMs) {
        try {
            stdDao.insertRcmdLog(new BaseMap()
                    .set("projectId", projectId)
                    .set("koNm", koName)
                    .set("reqUserId", userId)
                    .set("cacheYn", cacheYn)
                    .set("stts", result.get("status"))
                    .set("failRsn", result.get("failReason"))
                    .set("elapsedMs", elapsedMs)
                    .set("metaJson", result.get("meta") == null ? null : toJson(result.get("meta"))));
        } catch (Exception e) {
            // 로그 저장 실패가 추천 흐름을 막지 않도록 한다.
            log.warn("[recommend] 호출 로그 저장 실패 : {}", e.getMessage());
        }
    }

    private BaseMap failed(String failReason, String message) {
        return new BaseMap()
                .set("status", "FAILED")
                .set("recommendation", null)
                .set("failReason", failReason)
                .set("message", message);
    }

    private BaseMap toBaseMap(Map<?, ?> map) {
        BaseMap result = new BaseMap();
        map.forEach((key, value) -> result.set(String.valueOf(key), value));
        return result;
    }

    private BaseMap fromJson(String json) {
        try {
            return toBaseMap(objectMapper.readValue(json, Map.class));
        } catch (Exception e) {
            return null;
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }
}

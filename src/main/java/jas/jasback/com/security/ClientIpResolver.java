package jas.jasback.com.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * 접속한 사용자의 IP (로그인 실패 제한에 쓴다, 보안 점검 N3).
 * 기본은 바로 붙은 주소(getRemoteAddr). 리버스 프록시(Nginx 등) 뒤에 둘 때는 jas.security.trusted-proxies 에 프록시 주소를 넣는다.
 * 그러면 그 프록시가 보낸 요청에 한해 X-Forwarded-For 를 오른쪽부터 보고, 믿는 프록시가 아닌 첫 주소를 사용자 IP 로 쓴다.
 * 믿는 프록시가 아닌 곳에서 온 X-Forwarded-For 는 위조할 수 있으므로 보지 않는다.
 */
@Component
public class ClientIpResolver {
    private final List<String> trustedProxies;

    public ClientIpResolver(@Value("${jas.security.trusted-proxies:}") String[] trustedProxies) {
        this.trustedProxies = Arrays.stream(trustedProxies).map(String::trim).filter((s) -> !s.isEmpty()).toList();
    }

    public String resolve(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (!trustedProxies.contains(remote)) {
            return remote;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) {
            return remote;
        }
        String[] hops = forwarded.split(",");
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = hops[i].trim();
            if (!hop.isEmpty() && !trustedProxies.contains(hop)) {
                return hop;
            }
        }
        return remote;
    }
}

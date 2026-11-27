package jas.jasback.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jas.jasback.com.security.ActiveUserChecker;
import jas.jasback.com.security.jwt.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
@RequiredArgsConstructor
public class LoginCheckInterceptor implements HandlerInterceptor {
    private final JwtUtil jwtUtil;
    private final ActiveUserChecker activeUserChecker;

    @Override
    public boolean preHandle(HttpServletRequest request,
                             HttpServletResponse response,
                             Object handler) throws Exception {

        if (request.getMethod().equals("OPTIONS")) {
            return true;
        }

        String bearerToken = request.getHeader("Authorization");

        if (bearerToken == null || !bearerToken.startsWith("Bearer ")) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }

        String token = bearerToken.substring(7);

        // 서명 · 만료에 더해, 권한이 회수된(또는 지워진) 사용자의 토큰은 받지 않는다 (ActiveUserChecker, 1분 캐시)
        if (jwtUtil.validateToken(token) && activeUserChecker.isActive(jwtUtil.getUserIdFromToken(token))) {
            String userId = jwtUtil.getUserIdFromToken(token);
            request.setAttribute("loginUserId", userId);
            return true;
        } else {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
    }
}
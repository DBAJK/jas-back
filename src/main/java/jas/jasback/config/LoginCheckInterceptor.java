package jas.jasback.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jas.jasback.com.security.jwt.JwtUtil;
import org.springframework.web.servlet.HandlerInterceptor;

public class LoginCheckInterceptor implements HandlerInterceptor {
    private final JwtUtil jwtUtil;

    @Override
    public boolean preHandle(HttpServletRequest request,
                             HttpServletResponse response,
                             Object handler) throws Exception {

        if (request.getMethod().equals("OPTIONS")) {
            return true;
        }

        String token = request.getHeader("Authorization");

        try {
            String userId = jwtUtil.validateAndGetUserId(token);
            request.setAttribute("loginUserId", userId);
            return true;
        } catch (Exception e) {
            // 서명 위조 / 만료 등 → 차단
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
    }
}
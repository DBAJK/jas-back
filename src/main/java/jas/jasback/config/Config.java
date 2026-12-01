package jas.jasback.config;

import jas.jasback.com.annotation.QueryParamResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
@RequiredArgsConstructor
public class Config implements WebMvcConfigurer {
    private final LoginCheckInterceptor loginCheckInterceptor;
    private final ProjectInterceptor projectInterceptor;
    private final SystemAdminInterceptor systemAdminInterceptor;
    private final QueryParamResolver queryParamResolver;

    /** 화면(jas-front) 주소. STOMP 와 같은 설정을 쓴다 (배포 서버는 환경변수 JAS_CHAT_ALLOWED_ORIGINS) */
    @Value("${jas.chat.allowed-origins:http://localhost:8073}")
    private String[] allowedOrigins;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "DELETE")
                .allowedHeaders("*")
                .allowCredentials(true);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(loginCheckInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns("/api/user/login", "/user/login",
                    "/user/join",
                    // 채팅 STOMP 는 CONNECT 헤더의 JWT 로 StompAuthInterceptor 에서 인증
                    "/ws/**"
                );
        // 로그인 확인 뒤 상단에서 선택한 프로젝트(X-Project-Id)를 검사해 request 속성 projectId 로 넘긴다
        registry.addInterceptor(projectInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns("/api/user/login", "/user/login", "/user/join", "/ws/**");
        // 시스템관리 변경 API 는 시스템 관리자만 (로그인 확인 뒤)
        registry.addInterceptor(systemAdminInterceptor)
                .addPathPatterns("/system/**");
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(queryParamResolver);
    }
}

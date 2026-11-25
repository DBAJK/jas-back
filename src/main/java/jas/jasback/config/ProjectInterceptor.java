package jas.jasback.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jas.jasback.com.BaseMap;
import jas.jasback.domain.project.dao.ProjectDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 상단 프로젝트 선택값 : 요청 헤더 X-Project-Id 를 읽어 request 속성 projectId(Integer) 로 넘긴다.
 * 헤더가 없으면 그대로 통과하고, 프로젝트가 필요한 API 는 utilProject.require 로 막는다.
 * 헤더가 있는데 내가 속하지 않은 프로젝트면 거부한다. (DB관리자는 모든 프로젝트 : 표준사전 조회 · 수정)
 */
@Component
@RequiredArgsConstructor
public class ProjectInterceptor implements HandlerInterceptor {
    public static final String HEADER = "X-Project-Id";
    public static final String ATTRIBUTE = "projectId";

    private final ProjectDao projectDao;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String value = request.getHeader(HEADER);
        Object userId = request.getAttribute("loginUserId");
        if (value == null || value.isBlank() || userId == null) {
            return true;
        }

        Integer projectId;
        try {
            projectId = Integer.valueOf(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("프로젝트 정보가 올바르지 않습니다.");
        }
        if (projectDao.countProjectAccess(new BaseMap().set("userId", userId).set("projectId", projectId)) == 0) {
            throw new IllegalStateException("선택한 프로젝트에 접근할 수 없습니다. 프로젝트를 다시 선택해 주세요.");
        }
        request.setAttribute(ATTRIBUTE, projectId);
        return true;
    }
}

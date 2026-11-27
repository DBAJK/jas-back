package jas.jasback.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jas.jasback.com.utilMenuAuth;
import jas.jasback.domain.chat.service.ChatAccessChecker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;
import java.util.Set;

/**
 * 시스템관리 API(/system/**)
 *  - 등록 · 수정 · 삭제 : 시스템 관리자(T_USER.AUTH_ID = 'admin')만. 사용자 권한 · 권한 · 메뉴 권한 · 메뉴 · 공통코드를 바꾸면 권한을 스스로 올릴 수 있어서 화면 메뉴와 별도로 서버에서 막는다
 *  - 조회 : 그 화면의 조회 권한(R)이 있어야 한다 (보안 점검 N7). 메뉴권한관리에서 준 권한 기준이라 화면의 storeMenu 와 같다
 *    · 모든 사용자가 쓰는 세션 갱신(/system/menu/session, /system/code/session)은 막지 않는다
 *    · /system/user 는 프로젝트 상세(참여자 추가)도 쓰므로 UserManageController 가 직접 검사한다
 *    · 아래 표에 없는 조회 경로는 시스템 관리자만 (새 API 를 만들면 표에 넣는다)
 */
@Component
@RequiredArgsConstructor
public class SystemAdminInterceptor implements HandlerInterceptor {
    private static final Set<String> OPEN = Set.of("/system/menu/session", "/system/code/session", "/system/user");

    // 조회 경로 → 조회 권한(R)을 볼 화면(MENU_URL). 하나라도 있으면 통과
    private static final Map<String, String[]> READ_MENUS = Map.of(
            "/system/menu", new String[]{"/system/MenuManage"},
            "/system/auth", new String[]{"/system/AuthManage", "/system/UserManage", "/system/MenuAuthManage"},
            "/system/auth/menu", new String[]{"/system/MenuAuthManage"},
            "/system/code", new String[]{"/system/CodeManage", "/system/CodeDetail"},
            "/system/code/detail", new String[]{"/system/CodeManage", "/system/CodeDetail"},
            "/system/code/dtl", new String[]{"/system/CodeManage", "/system/CodeDetail"}
    );

    private final ChatAccessChecker accessChecker;
    private final utilMenuAuth menuAuth;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String method = request.getMethod();
        if ("OPTIONS".equals(method)) {
            return true;
        }
        Object userId = request.getAttribute("loginUserId");
        String loginUserId = userId == null ? null : userId.toString();

        if ("GET".equals(method) || "HEAD".equals(method)) {
            String path = request.getServletPath();
            if (OPEN.contains(path)) {
                return true;
            }
            String[] menus = READ_MENUS.get(path);
            if (menus != null) {
                menuAuth.require(loginUserId, "R", menus);
                return true;
            }
        }
        if (loginUserId == null || !accessChecker.isSysAdmin(loginUserId)) {
            throw new IllegalStateException("시스템 관리자만 변경할 수 있습니다.");
        }
        return true;
    }
}

package jas.jasback.com;

import jas.jasback.domain.menu.dao.MenuDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 메뉴 권한 검사 : 로그인 사용자의 권한(T_USER.AUTH_ID)이 주어진 화면(MENU_URL) 중 하나에서 C/R/U/D 권한을 가졌는지 본다.
 * 메뉴권한관리(T_MENU_AUTH)에서 준 권한을 API 에서도 지키게 한다. 화면의 storeMenu.hasAuth 와 같은 기준.
 */
@Component
@RequiredArgsConstructor
public class utilMenuAuth {
    private final MenuDao menuDao;

    /** code : C(등록) · R(조회) · U(수정) · D(삭제). menuUrls 중 하나라도 권한이 있으면 통과 */
    public void require(String userId, String code, String... menuUrls) {
        BaseMap query = new BaseMap()
                .set("userId", userId)
                .set("authCd", code)
                .set("menuUrls", List.of(menuUrls));
        if (userId == null || menuDao.countMenuAuth(query) == 0) {
            throw new IllegalStateException(switch (code) {
                case "C" -> "등록 권한이 없습니다.";
                case "U" -> "수정 권한이 없습니다.";
                case "D" -> "삭제 권한이 없습니다.";
                default -> "조회 권한이 없습니다.";
            });
        }
    }
}

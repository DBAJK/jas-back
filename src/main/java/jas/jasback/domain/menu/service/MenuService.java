package jas.jasback.domain.menu.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.menu.dao.MenuDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import static jas.jasback.com.utilQuery.updateQuery;


@Service
@RequiredArgsConstructor
public class MenuService {
    // 메뉴 경로 = 라우트 경로 = 프론트 src/views 아래 화면 파일 경로 (ex: /system/MenuManage)
    private static final Pattern MENU_URL_PATTERN = Pattern.compile("^(/[A-Za-z0-9_-]+)+$");

    private final MenuDao menuDao;

    // 로그인 사용자 메뉴 (사용 메뉴만, 트리 순서) : 라우트용 평탄 목록 + 사이드바용 트리
    public BaseMap getSessionMenu(BaseMap body) {
        List<BaseMap> menuList = menuDao.getMenuList(body);
        return new BaseMap()
                .set("menuList", menuList)
                .set("menuTreeList", toTree(menuList));
    }

    public List<BaseMap> getMenuManageList(BaseMap body) {
        return menuDao.getMenuManageList(body);
    }

    @Transactional
    public BaseMap insertMenu(BaseMap body) {
        BaseMap menu = normalize(body);
        menu.remove("menuId");
        validateMenu(menu);

        if (menu.get("menuOrd") == null) {
            menu.set("menuOrd", menuDao.getNextMenuOrd(menu));
        }
        int res = menuDao.insertMenu(updateQuery(menu));
        menuDao.resequenceMenuOrd(menu);
        return new BaseMap().set("res", res);
    }

    @Transactional
    public BaseMap updateMenu(BaseMap body) {
        BaseMap menu = normalize(body);
        BaseMap before = getMenuOrThrow(menu);
        validateMenu(menu);

        // 상위 메뉴가 바뀌면 새 위치의 마지막에 붙이고, 원래 형제들은 순서를 다시 매긴다
        Object beforeUpperMenuId = before.get("upperMenuId");
        boolean moved = !Objects.equals(beforeUpperMenuId, menu.get("upperMenuId"));
        if (moved || menu.get("menuOrd") == null) {
            menu.set("menuOrd", menuDao.getNextMenuOrd(menu));
        }

        int res = menuDao.updateMenu(updateQuery(menu));
        menuDao.resequenceMenuOrd(menu);
        if (moved) {
            menuDao.resequenceMenuOrd(new BaseMap().set("upperMenuId", beforeUpperMenuId));
        }
        return new BaseMap().set("res", res);
    }

    // 소프트 삭제 : DEL_YN = 'Y' 로 표시만 하고 행과 메뉴 권한은 보관한다 (sql/menu_del_ddl.sql)
    @Transactional
    public BaseMap deleteMenu(BaseMap body) {
        BaseMap menu = getMenuOrThrow(normalize(body));
        if (menuDao.countChildMenu(menu) > 0) {
            throw new IllegalStateException("하위 메뉴가 존재하여 삭제할 수 없습니다.");
        }

        int res = menuDao.deleteMenu(updateQuery(menu));
        // 남은 형제 메뉴 정렬순서를 1..n 으로 다시 매긴다
        menuDao.resequenceMenuOrd(menu);
        return new BaseMap().set("res", res);
    }

    @Transactional
    public BaseMap moveMenu(BaseMap body) {
        BaseMap menu = getMenuOrThrow(normalize(body));
        String direction = String.valueOf(body.get("direction"));
        if (!"UP".equals(direction) && !"DOWN".equals(direction)) {
            throw new IllegalArgumentException("이동 방향이 올바르지 않습니다.");
        }

        // 정렬순서에 빈 번호·중복이 있어도 인접 형제와 맞바꿀 수 있도록 먼저 1..n 으로 맞춘다
        menuDao.resequenceMenuOrd(menu);
        menu = menuDao.getMenu(menu);

        int menuOrd = ((Number) menu.get("menuOrd")).intValue();
        int targetOrd = "UP".equals(direction) ? menuOrd - 1 : menuOrd + 1;
        BaseMap sibling = menuDao.getSiblingMenuByOrd(new BaseMap()
                .set("upperMenuId", menu.get("upperMenuId"))
                .set("menuOrd", targetOrd));
        if (sibling == null || sibling.isEmpty()) {
            throw new IllegalStateException("더 이상 이동할 수 없습니다.");
        }

        int res = menuDao.swapMenuOrd(updateQuery(new BaseMap()
                .set("menuId", menu.get("menuId"))
                .set("menuOrd", menuOrd)
                .set("siblingMenuId", sibling.get("menuId"))
                .set("siblingMenuOrd", targetOrd)));
        return new BaseMap().set("res", res);
    }

    private List<BaseMap> toTree(List<BaseMap> list) {
        // 원본(menuList)이 childrows 로 오염되지 않도록 복사본으로 트리를 만든다
        Map<String, BaseMap> menuMap = new LinkedHashMap<>();
        for (BaseMap menu : list) {
            menuMap.put(String.valueOf(menu.get("menuId")), new BaseMap(menu));
        }

        List<BaseMap> treeList = new ArrayList<>();
        for (BaseMap menu : menuMap.values()) {
            Object upperMenuId = menu.get("upperMenuId");
            BaseMap parent = upperMenuId == null ? null : menuMap.get(upperMenuId.toString());

            if (parent == null) {
                treeList.add(menu);
            } else {
                List<BaseMap> children = (List<BaseMap>) parent.get("childrows");
                if (children == null) {
                    children = new ArrayList<>();
                    parent.set("childrows", children);
                }
                children.add(menu);
            }
        }

        return treeList;
    }

    private void validateMenu(BaseMap menu) {
        if (menu.get("menuNm") == null) {
            throw new IllegalArgumentException("메뉴명을 입력해 주세요.");
        }

        Object upperMenuId = menu.get("upperMenuId");
        if (upperMenuId != null) {
            BaseMap parent = menuDao.getMenu(new BaseMap().set("menuId", upperMenuId));
            if (parent == null || parent.isEmpty()) {
                throw new IllegalArgumentException("상위 메뉴가 존재하지 않습니다.");
            }
            // 메뉴는 2depth 까지 : 상위는 1depth 만, 하위 메뉴를 가진 메뉴는 다른 메뉴 아래로 갈 수 없다
            if (upperMenuId.equals(menu.get("menuId"))) {
                throw new IllegalArgumentException("자기 자신을 상위 메뉴로 지정할 수 없습니다.");
            }
            if (((Number) parent.get("menuLvl")).intValue() != 1) {
                throw new IllegalArgumentException("상위 메뉴는 1depth 메뉴만 선택할 수 있습니다.");
            }
            if (menu.get("menuId") != null && menuDao.countChildMenu(menu) > 0) {
                throw new IllegalArgumentException("하위 메뉴가 있는 메뉴는 다른 메뉴 아래로 옮길 수 없습니다.");
            }
        }

        Object menuUrl = menu.get("menuUrl");
        if (menuUrl != null) {
            if (!MENU_URL_PATTERN.matcher(menuUrl.toString()).matches()) {
                throw new IllegalArgumentException("메뉴 경로는 /폴더/화면명 형식(영문, 숫자, _, -)으로 입력해 주세요.");
            }
            if (menuDao.countMenuUrl(menu) > 0) {
                throw new IllegalArgumentException("이미 다른 메뉴에서 사용 중인 경로입니다.");
            }
        }
    }

    private BaseMap getMenuOrThrow(BaseMap menu) {
        BaseMap before = menu.get("menuId") == null ? null : menuDao.getMenu(menu);
        if (before == null || before.isEmpty()) {
            throw new IllegalArgumentException("메뉴가 존재하지 않습니다.");
        }
        return before;
    }

    // 화면에서 넘어온 값 정리 : 빈 문자열은 NULL(상위 메뉴 NULL = 1depth), 깊이는 상위 메뉴 유무로 결정, 여부값 기본 'Y'
    private BaseMap normalize(BaseMap body) {
        String upperMenuId = text(body, "upperMenuId");
        String menuOrd = text(body, "menuOrd");

        return new BaseMap()
                .set("menuId", text(body, "menuId"))
                .set("upperMenuId", upperMenuId)
                .set("menuLvl", upperMenuId == null ? 1 : 2)
                .set("menuNm", text(body, "menuNm"))
                .set("menuUrl", text(body, "menuUrl"))
                .set("menuOrd", menuOrd == null ? null : Integer.valueOf(menuOrd))
                // 아이콘은 1 depth 메뉴에서만 사용
                .set("icon", upperMenuId == null ? text(body, "icon") : null)
                .set("leftMenuYn", "N".equals(text(body, "leftMenuYn")) ? "N" : "Y")
                .set("useYn", "N".equals(text(body, "useYn")) ? "N" : "Y");
    }

    private String text(BaseMap body, String key) {
        Object value = body.get(key);
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        return value.toString().trim();
    }
}

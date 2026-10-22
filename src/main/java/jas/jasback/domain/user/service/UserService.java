package jas.jasback.domain.user.service;

import jas.jasback.com.BaseMap;
import jas.jasback.com.security.jwt.JwtUtil;
import jas.jasback.domain.code.service.CodeService;
import jas.jasback.domain.menu.service.MenuService;
import jas.jasback.domain.project.service.ProjectService;
import jas.jasback.domain.user.dao.UserDao;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static jas.jasback.com.utilQuery.updateQuery;


@Service
@RequiredArgsConstructor
public class UserService {
    private final UserDao userDao;
    private final MenuService menuService;
    private final CodeService codeService;
    private final ProjectService projectService;
    private final JwtUtil jwtProvider;

    public BaseMap userLogin(BaseMap body) {
        BaseMap res = new BaseMap();
        BaseMap userInfo = userDao.userLogin(body);
        if (!userInfo.isEmpty()) {
            String token = jwtProvider.createToken(userInfo.getString("userId"));
            res.set("token", token);
            // 사용자의 권한이 조회 가능한 메뉴만 내려준다
            res.putAll(menuService.getSessionMenu(new BaseMap().set("userId", userInfo.getString("userId"))));
            res.putAll(codeService.getSessionCode());
            res.putAll(projectService.getSessionProject(userInfo.getString("userId")));
        }
        res.set("flag", !userInfo.isEmpty());
        res.set("userInfo", userInfo);
        return res;
    }

    public List<BaseMap> toTree(List<BaseMap> list) {
        Map<String, BaseMap> menuMap = list.stream()
                .collect(Collectors.toMap(m -> m.get("menuId").toString(), m -> m));

        for (BaseMap menu : list) {
            menu.remove("childrows");
        }

        List<BaseMap> treeList = new ArrayList<>();

        for (BaseMap menu : list) {
            String upperMenuId = menu.getString("upperMenuId");

            if (upperMenuId == null || "0".equals(upperMenuId) || !menuMap.containsKey(upperMenuId)) {
                treeList.add(menu);
            } else {
                BaseMap parent = menuMap.get(upperMenuId);
                List<BaseMap> children = (List<BaseMap>) parent.get("childrows");
                if (children == null) {
                    children = new ArrayList<>();
                    parent.put("childrows", children);
                }
                children.add(menu);
            }
        }

        return treeList;
    }

    public BaseMap getMyInfo(BaseMap body) {
        BaseMap res = userDao.selectMyInfo(updateQuery(body));
        return res == null ? new BaseMap() : res;
    }

    @Transactional
    public BaseMap updateMyInfo(BaseMap body) {
        Object userNm = body.get("userNm");
        if (userNm == null || userNm.toString().isBlank()) {
            throw new IllegalArgumentException("이름을 입력해 주세요.");
        }
        if (userNm.toString().trim().length() > 50) {
            throw new IllegalArgumentException("이름은 50자 이내로 입력해 주세요.");
        }

        BaseMap query = updateQuery(new BaseMap().set("userNm", userNm.toString().trim()));
        return new BaseMap().set("res", userDao.updateMyInfo(query));
    }

    // 로그인 쿼리와 같은 방식(값 그대로 비교/저장)으로 처리한다
    @Transactional
    public BaseMap updateMyPassword(BaseMap body) {
        Object currentPassword = body.get("currentPassword");
        Object newPassword = body.get("newPassword");
        if (currentPassword == null || currentPassword.toString().isEmpty()) {
            throw new IllegalArgumentException("현재 비밀번호를 입력해 주세요.");
        }
        if (newPassword == null || newPassword.toString().isBlank()) {
            throw new IllegalArgumentException("새 비밀번호를 입력해 주세요.");
        }
        if (newPassword.toString().length() > 200) {
            throw new IllegalArgumentException("비밀번호가 너무 깁니다.");
        }
        if (currentPassword.equals(newPassword)) {
            throw new IllegalArgumentException("현재 비밀번호와 다른 비밀번호를 입력해 주세요.");
        }

        int res = userDao.updateMyPassword(updateQuery(new BaseMap()
                .set("currentPassword", currentPassword)
                .set("newPassword", newPassword)));
        if (res == 0) {
            throw new IllegalArgumentException("현재 비밀번호가 올바르지 않습니다.");
        }
        return new BaseMap().set("res", res);
    }

    public List<BaseMap> selectUserList(BaseMap body) {
        return userDao.selectUserList(body);
    }

    // 사용자 관리 : 변경된 사용자(updRows)의 권한만 저장
    @Transactional
    public BaseMap saveUserAuth(BaseMap body) {
        BaseMap query = updateQuery(body);
        int updateResult = 0;

        if (body.get("updRows") instanceof List<?> rows && !rows.isEmpty()) {
            updateResult = userDao.updateUserAuth(query);
        }

        return new BaseMap().set("updateResult", updateResult);
    }

    public BaseMap insertUser(BaseMap body) {
        BaseMap result = new BaseMap();

        int checkIdYn = userDao.getUserCheckIdYn(body);
        result.set("checkIdYn", checkIdYn);

        if(checkIdYn == 0) {
            int joinYn = userDao.insertUser(body);
            result.set("joinYn", joinYn);
        }

        return result;
    }
}

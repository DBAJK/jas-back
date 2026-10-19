package jas.jasback.domain.user.service;

import jas.jasback.com.BaseMap;
import jas.jasback.com.security.jwt.JwtUtil;
import jas.jasback.domain.code.service.CodeService;
import jas.jasback.domain.menu.service.MenuService;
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
    private final JwtUtil jwtProvider;

    public BaseMap userLogin(BaseMap body) {
        BaseMap res = new BaseMap();
        BaseMap userInfo = userDao.userLogin(body);
        if (!userInfo.isEmpty()) {
            String token = jwtProvider.createToken(userInfo.getString("userId"));
            res.set("token", token);
            res.putAll(menuService.getSessionMenu(body));
            res.putAll(codeService.getSessionCode());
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

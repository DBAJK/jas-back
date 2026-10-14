package jas.jasback.domain.user.service;

import jas.jasback.com.BaseMap;
import jas.jasback.com.security.jwt.JwtUtil;
import jas.jasback.domain.menu.service.MenuService;
import jas.jasback.domain.user.dao.UserDao;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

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
    private final JwtUtil jwtProvider;

    public BaseMap userLogin(BaseMap body) {
        BaseMap res = new BaseMap();
        BaseMap userInfo = userDao.userLogin(body);
        if (!userInfo.isEmpty()) {
            String token = jwtProvider.createToken(userInfo.getString("userId"));
            List<BaseMap> menuList = menuService.getMenuList(body);
            res.set("token", token);
            res.set("menuList", menuList);
            System.out.println(toTree(menuList));
            res.set("menuTreeList", toTree(menuList));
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

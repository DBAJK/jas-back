package jas.jasback.domain.user.service;

import jas.jasback.com.BaseMap;
import jas.jasback.com.security.jwt.JwtUtil;
import jas.jasback.domain.menu.service.MenuService;
import jas.jasback.domain.user.dao.UserDao;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;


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
            res.set("token", token);
            // menuList, menuTreeList
            res.putAll(menuService.getSessionMenu(body));
        }
        res.set("flag", !userInfo.isEmpty());
        res.set("userInfo", userInfo);
        return res;
    }
}

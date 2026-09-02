package jas.jasback.domain.user.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.menu.service.MenuService;
import jas.jasback.domain.user.dao.UserDao;
import static jas.jasback.com.utilMap.*;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;


@Service
@RequiredArgsConstructor
public class UserService {
    private final UserDao userDao;
    private final MenuService menuService;

    public BaseMap userLogin(BaseMap body) {
        BaseMap res = new BaseMap();
        BaseMap userInfo = userDao.userLogin(body);
        if (!userInfo.isEmpty()) {
            res.set("menuList", menuService.getMenuList(body));
        }
        res.set("flag", !userInfo.isEmpty());
        res.set("userInfo", userInfo);
        return res;
    }
}

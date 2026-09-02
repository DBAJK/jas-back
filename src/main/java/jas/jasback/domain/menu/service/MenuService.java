package jas.jasback.domain.menu.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.menu.dao.MenuDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;


@Service
@RequiredArgsConstructor
public class MenuService {
    private final MenuDao menuDao;

    public BaseMap getMenuList(BaseMap body) {
        BaseMap res = menuDao.getMenuList(body);
        return res;
    }
}
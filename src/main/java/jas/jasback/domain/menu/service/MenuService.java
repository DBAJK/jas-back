package jas.jasback.domain.menu.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.menu.dao.MenuDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;


@Service
@RequiredArgsConstructor
public class MenuService {
    private final MenuDao menuDao;

    public List<BaseMap> getMenuList(BaseMap body) {
        List<BaseMap> res = menuDao.getMenuList(body);
        return res;
    }
}
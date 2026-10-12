package jas.jasback.domain.menu.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.menu.dao.MenuDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
public class MenuService {
    private final MenuDao menuDao;

    public List<BaseMap> getMenuList(BaseMap body) {
        List<BaseMap> res = menuDao.getMenuList(body);
        return res;
    }
}
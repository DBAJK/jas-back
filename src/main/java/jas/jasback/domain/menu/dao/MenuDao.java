package jas.jasback.domain.menu.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MenuDao {
    BaseMap getMenuList(BaseMap body);
}

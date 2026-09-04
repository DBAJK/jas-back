package jas.jasback.domain.menu.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface MenuDao {
    List<BaseMap> getMenuList(BaseMap body);
}

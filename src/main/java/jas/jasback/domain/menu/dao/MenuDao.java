package jas.jasback.domain.menu.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface MenuDao {
    List<BaseMap> getMenuList(BaseMap body);

    List<BaseMap> getMenuManageList(BaseMap body);

    BaseMap getMenu(BaseMap body);

    BaseMap getSiblingMenuByOrd(BaseMap body);

    int getNextMenuOrd(BaseMap body);

    int countChildMenu(BaseMap body);

    int countSelfOrDescendantMenu(BaseMap body);

    int getSubtreeHeight(BaseMap body);

    int countMenuUrl(BaseMap body);

    int insertMenu(BaseMap body);

    int updateMenu(BaseMap body);

    int updateSubtreeMenuLvl(BaseMap body);

    int swapMenuOrd(BaseMap body);

    int resequenceMenuOrd(BaseMap body);

    int deleteMenu(BaseMap body);

    int countMenuAuth(BaseMap body);
}

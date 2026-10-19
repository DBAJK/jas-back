package jas.jasback.domain.auth.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface AuthDao {
    List<BaseMap> selectAuthList(BaseMap body);

    int insertAuth(BaseMap body);

    int deleteAuth(BaseMap body);

    int updateAuth(BaseMap body);

    List<BaseMap> selectMenuAuthList(BaseMap body);

    int upsertMenuAuth(BaseMap body);

    int deleteEmptyMenuAuth(BaseMap body);
}

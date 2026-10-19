package jas.jasback.domain.user.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface UserDao {
    BaseMap userLogin(BaseMap body);

    int getUserCheckIdYn(BaseMap body);

    int insertUser(BaseMap body);

    List<BaseMap> selectUserList(BaseMap body);

    int updateUserAuth(BaseMap body);
}

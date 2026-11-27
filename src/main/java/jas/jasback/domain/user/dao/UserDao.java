package jas.jasback.domain.user.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface UserDao {
    BaseMap selectLoginUser(BaseMap body);

    int getUserCheckIdYn(BaseMap body);

    int insertUser(BaseMap body);

    BaseMap selectMyInfo(BaseMap body);

    int updateMyInfo(BaseMap body);

    int updateMyPassword(BaseMap body);

    List<BaseMap> selectUserList(BaseMap body);

    int updateUserAuth(BaseMap body);

    List<String> selectAuthIdList();

    int countSysAdmin();

    int countActiveUser(BaseMap body);
}

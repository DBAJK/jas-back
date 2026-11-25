package jas.jasback.domain.project.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface ProjectDao {
    List<BaseMap> selectProjectList(BaseMap body);

    BaseMap selectProject(BaseMap body);

    int insertProject(BaseMap body);

    int updateProject(BaseMap body);

    int deleteProject(BaseMap body);

    List<BaseMap> selectMyProjectList(BaseMap body);

    int countProjectUser(BaseMap body);

    int countProjectAccess(BaseMap body);

    int countDbAdmin(BaseMap body);

    List<BaseMap> selectProjectUserList(BaseMap body);

    int insertProjectUser(BaseMap body);

    int updateProjectUserAuth(BaseMap body);

    int deleteProjectUser(BaseMap body);
}

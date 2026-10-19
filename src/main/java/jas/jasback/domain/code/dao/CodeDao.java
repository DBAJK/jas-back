package jas.jasback.domain.code.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface CodeDao {
    List<BaseMap> selectCodeList(BaseMap body);

    int insertCode(BaseMap body);

    int deleteResult(BaseMap body);

    int updateResult(BaseMap body);

    BaseMap selectCode(BaseMap body);

    List<BaseMap> selectCodeDtlList(BaseMap body);

    List<BaseMap> selectSessionCodeList();

    int insertCodeDtl(BaseMap body);

    int deleteCodeDtl(BaseMap body);

    int updateCodeDtl(BaseMap body);
}

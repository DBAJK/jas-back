package jas.jasback.domain.code.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface CodeDao {
    List<BaseMap> getCodeList(BaseMap body);
}

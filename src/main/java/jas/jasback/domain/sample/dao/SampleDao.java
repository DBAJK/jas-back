package jas.jasback.domain.sample.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SampleDao {
    BaseMap getSampleBoardList(BaseMap body);

}

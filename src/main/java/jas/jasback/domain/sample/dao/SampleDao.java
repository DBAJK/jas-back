package jas.jasback.domain.sample.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface SampleDao {
    List<BaseMap> getSampleBoardList(BaseMap body);

    BaseMap getSampleBoardDetail(BaseMap body);

    int updateSampleBoard(BaseMap body);

    int insertSampleBoard(BaseMap body);

    int deleteSampleBoard(BaseMap body);
}

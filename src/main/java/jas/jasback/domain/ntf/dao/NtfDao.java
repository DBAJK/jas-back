package jas.jasback.domain.ntf.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface NtfDao {
    List<BaseMap> insertNtf(BaseMap body);

    List<BaseMap> getNtfList(BaseMap body);

    int getUnreadCnt(BaseMap body);

    int updateRead(BaseMap body);

    int updateReadAll(BaseMap body);

    List<BaseMap> getSetList(BaseMap body);

    int mergeSet(BaseMap body);

    List<String> getProjectUserIds(BaseMap body);
}

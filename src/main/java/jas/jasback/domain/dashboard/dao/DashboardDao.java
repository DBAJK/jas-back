package jas.jasback.domain.dashboard.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface DashboardDao {
    BaseMap getStdCnt(BaseMap body);

    BaseMap getReqSummary(BaseMap body);

    List<BaseMap> getReqList(BaseMap body);

    List<BaseMap> getDailyChgList(BaseMap body);

    BaseMap getLatestScan(BaseMap body);
}

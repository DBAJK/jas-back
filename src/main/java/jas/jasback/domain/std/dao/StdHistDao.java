package jas.jasback.domain.std.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface StdHistDao {
    List<BaseMap> getHistList(BaseMap body);

    BaseMap getHist(BaseMap body);

    List<BaseMap> getStdVersionList(BaseMap body);

    List<BaseMap> getImpactTermList(BaseMap body);

    BaseMap getReq(BaseMap body);

    BaseMap getImport(BaseMap body);

    List<BaseMap> getPrcsList(BaseMap body);

    List<BaseMap> getReqItemList(BaseMap body);
}

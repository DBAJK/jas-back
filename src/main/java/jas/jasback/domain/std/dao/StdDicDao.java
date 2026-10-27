package jas.jasback.domain.std.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface StdDicDao {
    List<BaseMap> getWordList(BaseMap body);

    List<BaseMap> getSynonymList(BaseMap body);

    List<BaseMap> getTermList(BaseMap body);

    List<BaseMap> getDomainList(BaseMap body);
}

package jas.jasback.domain.std.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface StdImportDao {
    List<BaseMap> getWordList(BaseMap body);

    List<BaseMap> getTermList(BaseMap body);

    List<BaseMap> getDomainList(BaseMap body);

    BaseMap getSrcCount(BaseMap body);

    BaseMap checkJas(BaseMap body);

    int insertImport(BaseMap body);

    int updateImportCount(BaseMap body);

    BaseMap getImport(BaseMap body);

    int insertImportItem(BaseMap body);

    BaseMap getSrcRow(BaseMap body);

    int copyDomain(BaseMap body);

    int copyWord(BaseMap body);

    int copyTerm(BaseMap body);
}

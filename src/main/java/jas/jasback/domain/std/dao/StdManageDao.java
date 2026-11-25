package jas.jasback.domain.std.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface StdManageDao {
    BaseMap getWord(BaseMap body);

    BaseMap getWordDuplicate(BaseMap body);

    int insertWord(BaseMap body);

    int updateWord(BaseMap body);

    int deleteWord(BaseMap body);

    BaseMap getTerm(BaseMap body);

    BaseMap getTermDuplicate(BaseMap body);

    List<BaseMap> getWordListByAbbrs(BaseMap body);

    BaseMap getDomain(BaseMap body);

    BaseMap getDomainDuplicate(BaseMap body);

    int insertDomain(BaseMap body);

    int updateDomain(BaseMap body);

    int deleteDomain(BaseMap body);

    int countDomainTerm(BaseMap body);

    List<BaseMap> getWordTermList(BaseMap body);

    int insertTerm(BaseMap body);

    int updateTerm(BaseMap body);

    int deleteTerm(BaseMap body);

    List<BaseMap> getSimilarPairList(BaseMap body);

    int insertSimilarReject(BaseMap body);

    int deleteSimilarRejectByStd(BaseMap body);

    int insertSynonym(BaseMap body);

    int deprecateWord(BaseMap body);

    int deprecateTerm(BaseMap body);

    List<BaseMap> getCodeTermList(BaseMap body);

    BaseMap getCodeTerm(BaseMap body);

    List<BaseMap> getCodeValList(BaseMap body);

    int deleteCodeVal(BaseMap body);

    int insertCodeVal(BaseMap body);
}

package jas.jasback.domain.std.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

/**
 * 확정 영역(T_JS_STD_*) : 자체 표준이 바뀔 때마다 차수 행을 쌓는다 (StdJsHistWriter)
 */
@Mapper
public interface StdJsDao {
    int closeLatest(BaseMap body);

    int countSameWord(BaseMap body);

    int countSameTerm(BaseMap body);

    int countSameDomain(BaseMap body);

    int insertWord(BaseMap body);

    int insertTerm(BaseMap body);

    int insertDomain(BaseMap body);

    int countJasAbbr(BaseMap body);

    int countJasDomainNm(BaseMap body);
}

package jas.jasback.domain.chat.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * 채팅 표준봇이 사용하는 표준사전 · 신청 · AI 추천 캐시 쿼리
 */
@Mapper
public interface StdDao {
    /* ───── 조회 ───── */
    List<BaseMap> searchStdList(BaseMap body);

    List<BaseMap> getSimilarStdList(BaseMap body);

    BaseMap getWordById(BaseMap body);

    BaseMap getWordByAbbr(BaseMap body);

    BaseMap getWordByNm(BaseMap body);

    BaseMap getTermByAbbr(BaseMap body);

    BaseMap getTermByNm(BaseMap body);

    List<BaseMap> getTermListByAbbrs(BaseMap body);

    List<BaseMap> getTermListBySortKeys(BaseMap body);

    BaseMap getSimilarTerm(BaseMap body);

    BaseMap getSimilarWord(BaseMap body);

    List<BaseMap> getWordListInName(BaseMap body);

    List<BaseMap> getCommonWordListInName(BaseMap body);

    List<BaseMap> getActiveWordList(BaseMap body);

    BaseMap getDomainByAbbr(BaseMap body);

    BaseMap getDomainBySuffix(BaseMap body);

    BaseMap getDomainByNm(BaseMap body);

    List<BaseMap> getDomainList(BaseMap body);

    /* ───── 표준 등록 (승인) ───── */
    String getNextWordId(BaseMap body);

    String getNextTermId(BaseMap body);

    String getNextDomainId(BaseMap body);

    int insertWord(BaseMap body);

    int insertTerm(BaseMap body);

    int insertDomain(BaseMap body);

    int insertSynonym(BaseMap body);

    int countCodeVal(BaseMap body);

    int insertCodeVal(BaseMap body);

    /* ───── 신청 ───── */
    String getNextReqNo(BaseMap body);

    int insertReq(BaseMap body);

    int insertReqItem(BaseMap body);

    BaseMap getReq(BaseMap body);

    Long lockReq(BaseMap body);

    BaseMap getReqByNo(BaseMap body);

    List<BaseMap> getReqItemList(BaseMap body);

    int updateReq(BaseMap body);

    int updateReqItem(BaseMap body);

    int updateReqItemResult(BaseMap body);

    int deleteReqItem(BaseMap body);

    List<BaseMap> getRemindTargetList(BaseMap body);


    int claimRemind(BaseMap body);

    /* ───── AI 추천 캐시 · 로그 ───── */
    String getRcmdCache(BaseMap body);

    int deleteRcmdCache(BaseMap body);

    int insertRcmdCache(BaseMap body);

    int insertRcmdLog(BaseMap body);
}

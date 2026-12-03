package jas.jasback.domain.secure.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface SecureDao {
    List<BaseMap> getRuleList(BaseMap body);

    int updateRuleUse(BaseMap body);

    int insertScan(BaseMap body);

    int countActiveScan(BaseMap body);

    int updateScanStatus(BaseMap body);

    int updateScanCount(BaseMap body);

    int failUnfinishedScans(BaseMap body);

    List<BaseMap> getScanList(BaseMap body);

    BaseMap getScan(BaseMap body);

    int deleteScan(BaseMap body);

    int insertFindingList(List<BaseMap> list);

    List<BaseMap> getRuleSummary(BaseMap body);

    List<BaseMap> getFindingList(BaseMap body);

    BaseMap getFinding(BaseMap body);

    int updateFindingFp(BaseMap body);

    List<Long> getScanSnListByFp(BaseMap body);

    List<String> getFpKeyList(BaseMap body);

    int insertFp(BaseMap body);

    int deleteFp(BaseMap body);

    List<BaseMap> getFpList(BaseMap body);

    BaseMap getFpReq(BaseMap body);

    int upsertFpReq(BaseMap body);

    int deleteFpReq(BaseMap body);

    int processFpReq(BaseMap body);

    List<BaseMap> getFpReqList(BaseMap body);

    List<String> getFpManagerIdList(BaseMap body);
}

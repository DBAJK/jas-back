package jas.jasback.domain.code.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.code.dao.CodeDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static jas.jasback.com.utilQuery.updateQuery;


@Service
@RequiredArgsConstructor
public class CodeService {
    private final CodeDao codeDao;

    public List<BaseMap> selectCodeList(BaseMap body) {
        System.out.println(body);
        List<BaseMap> res = codeDao.selectCodeList(body);
        return res;
    }

    public BaseMap saveCode(BaseMap body) {
        BaseMap result = new BaseMap();
        System.out.println(body);
        int insertResult = 0;
        int deleteResult = 0;
        int updateResult = 0;

        if(!((List<BaseMap>) body.get("addRows")).isEmpty()) insertResult = codeDao.insertCode(updateQuery(body));
        if(!((List<BaseMap>) body.get("delRows")).isEmpty()) deleteResult = codeDao.deleteResult(updateQuery(body));
        if(!((List<BaseMap>) body.get("updRows")).isEmpty()) updateResult = codeDao.updateResult(updateQuery(body));

        return result
            .set("insertResult", insertResult)
            .set("deleteResult", deleteResult)
            .set("updateResult", updateResult);
    }

    public BaseMap selectCode(BaseMap body) {
        BaseMap res = codeDao.selectCode(body);
        return res == null ? new BaseMap() : res;
    }

    public List<BaseMap> selectCodeDtlList(BaseMap body) {
        return codeDao.selectCodeDtlList(body);
    }

    // 로그인 응답 / 세션 갱신용 : { codeList : [{ codeId, dtlCodeId, dtlCodeNm, dtlCodeDc, sortOrd }] }
    public BaseMap getSessionCode() {
        return new BaseMap().set("codeList", codeDao.selectSessionCodeList());
    }

    // 삭제 → 수정 → 등록 순서 (삭제 후 같은 하위코드ID 를 다시 등록해도 PK 충돌이 나지 않도록)
    @Transactional
    public BaseMap saveCodeDtl(BaseMap body) {
        BaseMap query = updateQuery(body);
        int deleteResult = 0;
        int updateResult = 0;
        int insertResult = 0;

        if (hasRows(body, "delRows")) deleteResult = codeDao.deleteCodeDtl(query);
        if (hasRows(body, "updRows")) updateResult = codeDao.updateCodeDtl(query);
        if (hasRows(body, "addRows")) insertResult = codeDao.insertCodeDtl(query);

        return new BaseMap()
            .set("insertResult", insertResult)
            .set("deleteResult", deleteResult)
            .set("updateResult", updateResult);
    }

    private boolean hasRows(BaseMap body, String key) {
        return body.get(key) instanceof List<?> rows && !rows.isEmpty();
    }
}
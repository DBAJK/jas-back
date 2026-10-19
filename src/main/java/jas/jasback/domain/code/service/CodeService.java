package jas.jasback.domain.code.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.code.dao.CodeDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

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
}
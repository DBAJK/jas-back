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

        int insertResult = codeDao.insertCode(updateQuery(body));
        int deleteResult = codeDao.deleteResult(updateQuery(body));
        int updateResult = codeDao.updateResult(updateQuery(body));

        return result
            .set("insertResult", insertResult)
            .set("deleteResult", deleteResult)
            .set("updateResult", updateResult);
    }
}
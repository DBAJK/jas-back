package jas.jasback.domain.sample.service;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.sample.dao.SampleDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

import static jas.jasback.com.utilQuery.updateQuery;

@Service
@RequiredArgsConstructor
public class SampleService {
    private final SampleDao sampleDao;

    public List<BaseMap> getSampleBoardList(BaseMap body) {
        List<BaseMap> list = sampleDao.getSampleBoardList(body);
        return list;
    }

    public BaseMap getSampleBoardDetail(@QueryParam BaseMap body) {
        return sampleDao.getSampleBoardDetail(body);
    }

    public BaseMap updateSampleBoard(@QueryParam BaseMap body) {
        BaseMap result = new BaseMap();
        body = updateQuery(body);
        int res = sampleDao.updateSampleBoard(body);
        return result.set("res", res);
    }

    public BaseMap insertSampleBoard(@QueryParam BaseMap body) {
        BaseMap result = new BaseMap();
        int res = sampleDao.insertSampleBoard(updateQuery(body));
        return result.set("res", res);
    }

    public BaseMap deleteSampleBoard(@QueryParam BaseMap body) {
        BaseMap result = new BaseMap();
        int res = sampleDao.deleteSampleBoard(updateQuery(body));
        return result.set("res", res);
    }

}

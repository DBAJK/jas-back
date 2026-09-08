package jas.jasback.domain.sample.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.sample.dao.SampleDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SampleService {
    private final SampleDao sampleDao;

    public BaseMap getSampleBoardList(BaseMap body) {
        BaseMap list = sampleDao.getSampleBoardList(body);
        return list;
    }
}

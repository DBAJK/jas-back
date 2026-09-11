package jas.jasback.domain.sample.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.sample.dao.SampleDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SampleService {
    private final SampleDao sampleDao;

    @GetMapping()
    public List<BaseMap> getSampleBoardList(BaseMap body) {
        List<BaseMap> list = sampleDao.getSampleBoardList(body);
        return list;
    }
}

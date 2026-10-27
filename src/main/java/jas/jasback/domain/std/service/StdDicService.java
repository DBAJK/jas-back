package jas.jasback.domain.std.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.std.dao.StdDicDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class StdDicService {
    private final StdDicDao stdDicDao;

    public List<BaseMap> getWordList(BaseMap body) {
        return stdDicDao.getWordList(body);
    }

    public List<BaseMap> getSynonymList(BaseMap body) {
        return stdDicDao.getSynonymList(body);
    }

    public List<BaseMap> getTermList(BaseMap body) {
        return stdDicDao.getTermList(body);
    }

    public List<BaseMap> getDomainList(BaseMap body) {
        return stdDicDao.getDomainList(body);
    }
}

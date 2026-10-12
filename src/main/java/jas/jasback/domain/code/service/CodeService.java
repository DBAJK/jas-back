package jas.jasback.domain.code.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.code.dao.CodeDao;
import jas.jasback.domain.menu.dao.MenuDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
public class CodeService {
    private final CodeDao codeDao;

    public List<BaseMap> getCodeList(BaseMap body) {
        List<BaseMap> res = codeDao.getCodeList(body);
        return res;
    }
}
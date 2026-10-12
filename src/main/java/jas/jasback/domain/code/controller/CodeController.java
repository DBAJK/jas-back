package jas.jasback.domain.code.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.code.service.CodeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/system/code")
public class CodeController {
    private final CodeService codeService;

    @GetMapping()
    public List<BaseMap> getCodeList(@QueryParam BaseMap body) {
        List<BaseMap> result = codeService.getCodeList(body);
        return result;
    }
}

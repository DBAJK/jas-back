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
        List<BaseMap> result = codeService.selectCodeList(body);
        return result;
    }

    @PostMapping()
    public BaseMap saveCode(@RequestBody BaseMap body) {
        BaseMap result = codeService.saveCode(body);
        return result;
    }

    @GetMapping("/detail")
    public BaseMap getCode(@QueryParam BaseMap body) {
        return codeService.selectCode(body);
    }

    @GetMapping("/session")
    public BaseMap getSessionCode() {
        return codeService.getSessionCode();
    }

    @GetMapping("/dtl")
    public List<BaseMap> getCodeDtlList(@QueryParam BaseMap body) {
        return codeService.selectCodeDtlList(body);
    }

    @PostMapping("/dtl")
    public BaseMap saveCodeDtl(@RequestBody BaseMap body) {
        return codeService.saveCodeDtl(body);
    }
}

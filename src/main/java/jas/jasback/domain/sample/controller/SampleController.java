package jas.jasback.domain.sample.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.sample.service.SampleService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/sample/board")
public class SampleController {
    private final SampleService sampleService;

    @GetMapping()
    public BaseMap getSampleBoardList() {
        BaseMap result = new BaseMap();
        return result;
    }
}

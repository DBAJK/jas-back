package jas.jasback.domain.sample.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.sample.service.SampleService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/sample/board")
public class SampleController {
    private final SampleService sampleService;

    @GetMapping()
    public List<BaseMap> getSampleBoardList(@QueryParam BaseMap body) {
        List<BaseMap> result = sampleService.getSampleBoardList(body);
        return result;
    }

    @GetMapping("/detail")
    public BaseMap getSampleBoardDetail(@QueryParam BaseMap body) {
        BaseMap result = sampleService.getSampleBoardDetail(body);
        return result;
    }

    @PutMapping()
    public BaseMap updateSampleBoard(@RequestBody BaseMap body) {
        BaseMap result = sampleService.updateSampleBoard(body);
        return result;
    }

    @PostMapping()
    public BaseMap insertSampleBoard(@RequestBody BaseMap body) {
        BaseMap result = sampleService.insertSampleBoard(body);
        return result;
    }

    @DeleteMapping()
    public BaseMap deleteSampleBoard(@RequestBody BaseMap body) {
        BaseMap result = sampleService.deleteSampleBoard(body);
        return result;
    }
}

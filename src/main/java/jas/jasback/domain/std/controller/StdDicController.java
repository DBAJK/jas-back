package jas.jasback.domain.std.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.com.utilProject;
import jas.jasback.domain.std.service.StdDicService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 표준사전 관리 화면 (표준단어 · 표준용어 · 도메인) 조회
 * 선택한 프로젝트의 사전 + 모든 프로젝트가 같이 보는 원천 사전 (X-Project-Id 필수)
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/std")
public class StdDicController {
    private final StdDicService stdDicService;

    @GetMapping("/word")
    public List<BaseMap> getWordList(@QueryParam BaseMap body, @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdDicService.getWordList(body.set("projectId", utilProject.require(projectId)));
    }

    @GetMapping("/synonym")
    public List<BaseMap> getSynonymList(@QueryParam BaseMap body, @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdDicService.getSynonymList(body.set("projectId", utilProject.require(projectId)));
    }

    @GetMapping("/term")
    public List<BaseMap> getTermList(@QueryParam BaseMap body, @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdDicService.getTermList(body.set("projectId", utilProject.require(projectId)));
    }

    @GetMapping("/domain")
    public List<BaseMap> getDomainList(@QueryParam BaseMap body, @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdDicService.getDomainList(body.set("projectId", utilProject.require(projectId)));
    }
}

package jas.jasback.domain.std.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.com.utilProject;
import jas.jasback.domain.std.service.StdImportService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 표준사전 가져오기 화면 (UID_DST_DIC_004) : 원천 사전 → 선택한 프로젝트의 자체 표준 (X-Project-Id 필수)
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/std/import")
public class StdImportController {
    private final StdImportService stdImportService;

    // 원본 출처의 단어 · 용어 · 도메인 목록 (자체 표준과 겹침 포함)
    @GetMapping()
    public BaseMap getImportList(@QueryParam BaseMap body, @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdImportService.getImportList(body, utilProject.require(projectId));
    }

    // To-Be 명칭 · 약어가 자체 표준과 겹치는지
    @GetMapping("/check")
    public BaseMap checkJas(@QueryParam BaseMap body, @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdImportService.checkJas(body, utilProject.require(projectId));
    }

    // 가져오기 실행 : 그 프로젝트의 표준관리자만 (자체 표준을 바로 고친다)
    @PostMapping()
    public BaseMap importStd(@RequestBody BaseMap body,
                             @RequestAttribute("loginUserId") String loginUserId,
                             @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdImportService.importStd(body, loginUserId, utilProject.require(projectId));
    }
}

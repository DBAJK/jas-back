package jas.jasback.domain.erd.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.erd.service.ErdService;
import jas.jasback.domain.erd.service.ErdStandardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/erd")
public class ErdController {
    private final ErdService erdService;
    private final ErdStandardService erdStandardService;

    // 프로젝트(projectId)의 ERD. 아직 저장한 적이 없으면 빈 객체
    @GetMapping()
    public BaseMap getErd(@QueryParam BaseMap body) {
        return erdService.getErd(body);
    }

    @PostMapping()
    public BaseMap saveErd(@RequestBody BaseMap body) {
        return erdService.saveErd(body);
    }

    // 커밋 그래프 : { branches: [...], commits: [...] } (최신 커밋이 앞)
    @GetMapping("/history")
    public BaseMap getErdGraph(@QueryParam BaseMap body) {
        return erdService.getErdGraph(body);
    }

    // 커밋 한 건의 스냅샷 (historyId)
    @GetMapping("/history/detail")
    public BaseMap getErdHistory(@QueryParam BaseMap body) {
        return erdService.getErdHistory(body);
    }

    // 두 커밋(fromId 이전 → toId 이후)의 차이 : 달라진 테이블 / 관계 / 주제 영역 목록
    @GetMapping("/history/compare")
    public BaseMap compareErd(@QueryParam BaseMap body) {
        return erdService.compareErd(body);
    }

    // 커밋(commitId) 위치에서 새 브랜치 만들기
    @PostMapping("/branch")
    public BaseMap createBranch(@RequestBody BaseMap body) {
        return erdService.createBranch(body);
    }

    // 커밋(sourceCommitId)을 현재 브랜치에 합친 결과 계산 (DB 는 바꾸지 않는다)
    @PostMapping("/merge")
    public BaseMap mergeErd(@RequestBody BaseMap body) {
        return erdService.mergeErd(body);
    }

    // fast-forward : 현재 브랜치 끝이 합칠 커밋의 조상일 때 새 커밋 없이 브랜치 끝만 그 커밋으로 옮긴다
    @PostMapping("/merge/forward")
    public BaseMap forwardBranch(@RequestBody BaseMap body) {
        return erdService.forwardBranch(body);
    }

    // 프로젝트 표준(표준용어 + 도메인) : 컬럼을 표준에서 고르고, 표준 외 컬럼을 표시하는 기준. enforced 가 false 면 표준이 없는 프로젝트
    @GetMapping("/standard")
    public BaseMap getStandard(@QueryParam BaseMap body) {
        return erdStandardService.getStandard(body);
    }

    @PostMapping("/branch/delete")
    public BaseMap deleteBranch(@RequestBody BaseMap body) {
        return erdService.deleteBranch(body);
    }
}

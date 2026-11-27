package jas.jasback.domain.erd.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.erd.service.ErdService;
import jas.jasback.domain.erd.service.ErdStandardService;
import jas.jasback.domain.project.dao.ProjectDao;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * ERD 는 요청의 projectId 로 고른다. 마이그레이션 화면이 ASIS · TOBE 프로젝트를 따로 골라 읽으므로 상단 선택(X-Project-Id)으로 고정하지 않고,
 * 요청마다 그 프로젝트에 속해 있는지(DB관리자는 모든 프로젝트) ProjectInterceptor 와 같은 기준으로 확인한다.
 * 이력 · 브랜치 · 커밋은 서비스에서 그 프로젝트의 ERD_ID 로 다시 거르므로 다른 프로젝트의 ID 를 넣어도 찾지 못한다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/erd")
public class ErdController {
    private final ErdService erdService;
    private final ErdStandardService erdStandardService;
    private final ProjectDao projectDao;

    // 프로젝트(projectId)의 ERD. 아직 저장한 적이 없으면 빈 객체
    @GetMapping()
    public BaseMap getErd(@QueryParam BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        requireProject(body, loginUserId);
        return erdService.getErd(body);
    }

    @PostMapping()
    public BaseMap saveErd(@RequestBody BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        requireProject(body, loginUserId);
        return erdService.saveErd(body);
    }

    // 커밋 그래프 : { branches: [...], commits: [...] } (최신 커밋이 앞)
    @GetMapping("/history")
    public BaseMap getErdGraph(@QueryParam BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        requireProject(body, loginUserId);
        return erdService.getErdGraph(body);
    }

    // 커밋 한 건의 스냅샷 (historyId)
    @GetMapping("/history/detail")
    public BaseMap getErdHistory(@QueryParam BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        requireProject(body, loginUserId);
        return erdService.getErdHistory(body);
    }

    // 두 커밋(fromId 이전 → toId 이후)의 차이 : 달라진 테이블 / 관계 / 주제 영역 목록
    @GetMapping("/history/compare")
    public BaseMap compareErd(@QueryParam BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        requireProject(body, loginUserId);
        return erdService.compareErd(body);
    }

    // 커밋(commitId) 위치에서 새 브랜치 만들기
    @PostMapping("/branch")
    public BaseMap createBranch(@RequestBody BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        requireProject(body, loginUserId);
        return erdService.createBranch(body);
    }

    // 커밋(sourceCommitId)을 현재 브랜치에 합친 결과 계산 (DB 는 바꾸지 않는다)
    @PostMapping("/merge")
    public BaseMap mergeErd(@RequestBody BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        requireProject(body, loginUserId);
        return erdService.mergeErd(body);
    }

    // fast-forward : 현재 브랜치 끝이 합칠 커밋의 조상일 때 새 커밋 없이 브랜치 끝만 그 커밋으로 옮긴다
    @PostMapping("/merge/forward")
    public BaseMap forwardBranch(@RequestBody BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        requireProject(body, loginUserId);
        return erdService.forwardBranch(body);
    }

    // 프로젝트 표준(표준용어 + 도메인) : 컬럼을 표준에서 고르고, 표준 외 컬럼을 표시하는 기준. enforced 가 false 면 표준이 없는 프로젝트
    @GetMapping("/standard")
    public BaseMap getStandard(@QueryParam BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        requireProject(body, loginUserId);
        return erdStandardService.getStandard(body);
    }

    @PostMapping("/branch/delete")
    public BaseMap deleteBranch(@RequestBody BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        requireProject(body, loginUserId);
        return erdService.deleteBranch(body);
    }

    /** projectId 를 정수로 맞추고, 로그인 사용자가 그 프로젝트에 접근할 수 있는지 본다 */
    private void requireProject(BaseMap body, String loginUserId) {
        Object value = body.get("projectId");
        if (value == null || value.toString().isBlank()) {
            throw new IllegalArgumentException("프로젝트를 선택해 주세요.");
        }
        Integer projectId;
        try {
            projectId = Integer.valueOf(value.toString().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("프로젝트 정보가 올바르지 않습니다.");
        }
        if (projectDao.countProjectAccess(new BaseMap().set("userId", loginUserId).set("projectId", projectId)) == 0) {
            throw new IllegalStateException("이 프로젝트의 ERD 에 접근할 수 없습니다.");
        }
    }
}

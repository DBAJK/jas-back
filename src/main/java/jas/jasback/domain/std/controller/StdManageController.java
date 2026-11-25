package jas.jasback.domain.std.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.com.utilProject;
import jas.jasback.domain.std.service.StdManageService;
import jas.jasback.domain.std.service.StdSimilarService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 표준사전 관리 화면의 등록 · 수정 · 삭제 · 엑셀 업로드 (UID_DST_DIC_001 · 002) 와 유사어 검증 (UID_DST_DIC_003)
 * 선택한 프로젝트(X-Project-Id) 기준. 고치는 API 는 그 프로젝트의 표준관리자만
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/std")
public class StdManageController {
    private final StdManageService stdManageService;
    private final StdSimilarService stdSimilarService;

    // 화면 버튼 표시용 : 이 프로젝트의 표준관리자인지
    @GetMapping("/me")
    public BaseMap getMyAuth(@RequestAttribute("loginUserId") String loginUserId,
                             @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.getMyAuth(loginUserId, utilProject.require(projectId));
    }

    /* ───── 단어 ───── */

    @PostMapping("/word")
    public BaseMap saveWord(@RequestBody Map<String, Object> body,
                            @RequestAttribute("loginUserId") String loginUserId,
                            @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.saveWord(body, loginUserId, utilProject.require(projectId));
    }

    @DeleteMapping("/word")
    public BaseMap deleteWord(@RequestParam String wordId,
                              @RequestAttribute("loginUserId") String loginUserId,
                              @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.deleteWord(wordId, loginUserId, utilProject.require(projectId));
    }

    /* ───── 용어 ───── */

    // 구성 단어 · 도메인 확인
    @GetMapping("/term/check")
    public BaseMap checkTerm(@RequestParam(defaultValue = "") String engAbbrNm,
                             @RequestParam(required = false) String dmnId,
                             @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.checkTerm(engAbbrNm, dmnId, utilProject.require(projectId));
    }

    @PostMapping("/term")
    public BaseMap saveTerm(@RequestBody Map<String, Object> body,
                            @RequestAttribute("loginUserId") String loginUserId,
                            @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.saveTerm(body, loginUserId, utilProject.require(projectId));
    }

    @DeleteMapping("/term")
    public BaseMap deleteTerm(@RequestParam String termId,
                              @RequestAttribute("loginUserId") String loginUserId,
                              @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.deleteTerm(termId, loginUserId, utilProject.require(projectId));
    }

    /* ───── 도메인 ───── */

    @PostMapping("/domain")
    public BaseMap saveDomain(@RequestBody Map<String, Object> body,
                              @RequestAttribute("loginUserId") String loginUserId,
                              @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.saveDomain(body, loginUserId, utilProject.require(projectId));
    }

    @DeleteMapping("/domain")
    public BaseMap deleteDomain(@RequestParam String dmnId,
                                @RequestAttribute("loginUserId") String loginUserId,
                                @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.deleteDomain(dmnId, loginUserId, utilProject.require(projectId));
    }

    /* ───── 코드 관리 탭 : 코드성 용어의 코드값 ───── */

    @GetMapping("/code-term")
    public List<BaseMap> getCodeTermList(@QueryParam BaseMap body,
                                         @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.getCodeTermList(body, utilProject.require(projectId));
    }

    @GetMapping("/code-val")
    public List<BaseMap> getCodeValList(@RequestParam String termId,
                                        @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.getCodeValList(termId, utilProject.require(projectId));
    }

    @PostMapping("/code-val")
    public BaseMap saveCodeVals(@RequestBody Map<String, Object> body,
                                @RequestAttribute("loginUserId") String loginUserId,
                                @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.saveCodeVals(body, loginUserId, utilProject.require(projectId));
    }

    /* ───── 엑셀 업로드 ───── */

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseMap upload(@RequestParam String stdSe,
                          @RequestParam("file") MultipartFile file,
                          @RequestAttribute("loginUserId") String loginUserId,
                          @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdManageService.upload(stdSe, file, loginUserId, utilProject.require(projectId));
    }

    @GetMapping("/upload/template")
    public ResponseEntity<byte[]> template(@RequestParam String stdSe) {
        String fileNm = ("WORD".equals(stdSe) ? "표준단어" : "표준용어") + "_업로드_양식.xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileNm, StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(stdManageService.template(stdSe));
    }

    /* ───── 유사어 검증 ───── */

    @GetMapping("/similar-pair")
    public List<BaseMap> getSimilarPairList(@QueryParam BaseMap body,
                                            @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdSimilarService.getPairList(body, utilProject.require(projectId));
    }

    @PostMapping("/similar-pair/synonym")
    public BaseMap registerSynonym(@RequestBody Map<String, Object> body,
                                   @RequestAttribute("loginUserId") String loginUserId,
                                   @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdSimilarService.registerSynonym(body, loginUserId, utilProject.require(projectId));
    }

    @PostMapping("/similar-pair/reject")
    public BaseMap rejectSimilarPair(@RequestBody Map<String, Object> body,
                                     @RequestAttribute("loginUserId") String loginUserId,
                                     @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdSimilarService.reject(body, loginUserId, utilProject.require(projectId));
    }
}

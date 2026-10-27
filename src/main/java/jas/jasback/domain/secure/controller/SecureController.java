package jas.jasback.domain.secure.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.com.utilProject;
import jas.jasback.domain.secure.service.SecureService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 시큐어코딩 점검 : 소스 ZIP 업로드 → 비동기 1차 line rule 점검, 오탐 관리
 * 점검 · 결과 · 오탐은 선택한 프로젝트(X-Project-Id) 기준
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/secure")
public class SecureController {
    private final SecureService secureService;

    /* ───── 점검 ───── */

    @PostMapping(value = "/scan", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseMap startScan(@RequestParam String scanNm,
                             @RequestParam String fileExts,
                             @RequestParam("file") MultipartFile file,
                             @RequestAttribute("loginUserId") String loginUserId,
                             @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return secureService.startScan(scanNm, fileExts, file, loginUserId, utilProject.require(projectId));
    }

    @GetMapping("/scan")
    public List<BaseMap> getScanList(@RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return secureService.getScanList(utilProject.require(projectId));
    }

    @GetMapping("/scan/detail")
    public BaseMap getScanDetail(@QueryParam BaseMap body,
                                 @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return secureService.getScanDetail(body, utilProject.require(projectId));
    }

    @DeleteMapping("/scan")
    public BaseMap deleteScan(@RequestParam Long scanSn,
                              @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return secureService.deleteScan(scanSn, utilProject.require(projectId));
    }

    /* ───── 오탐 ───── */

    @PutMapping("/finding/fp")
    public BaseMap updateFp(@RequestBody Map<String, Object> body,
                            @RequestAttribute("loginUserId") String loginUserId,
                            @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return secureService.updateFp(body, loginUserId, utilProject.require(projectId));
    }

    @GetMapping("/fp")
    public List<BaseMap> getFpList(@RequestParam(defaultValue = "") String keyword,
                                   @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return secureService.getFpList(keyword, utilProject.require(projectId));
    }

    @PostMapping("/fp/release")
    public BaseMap releaseFp(@RequestBody Map<String, Object> body,
                             @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return secureService.releaseFp(body, utilProject.require(projectId));
    }

    /* ───── 룰 ───── */

    @GetMapping("/rule")
    public List<BaseMap> getRuleList() {
        return secureService.getRuleList();
    }

    @PutMapping("/rule/use")
    public BaseMap updateRuleUse(@RequestBody Map<String, Object> body,
                                 @RequestAttribute("loginUserId") String loginUserId) {
        return secureService.updateRuleUse(body, loginUserId);
    }
}

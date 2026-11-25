package jas.jasback.domain.secure.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.com.utilMenuAuth;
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
 * 권한은 메뉴권한관리 기준 (utilMenuAuth) : 점검 결과는 점검 · 결과 조회 화면 중 하나, 오탐 해제는 오탐 관리, 룰 사용은 룰 화면
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/secure")
public class SecureController {
    private final SecureService secureService;
    private final utilMenuAuth menuAuth;

    private static final String SCAN = "/secure/SecureCoding";
    private static final String RESULT = "/secure/ScanResult";
    private static final String FP = "/secure/FpManage";
    private static final String RULE = "/secure/RuleManage";

    /* ───── 점검 ───── */

    @PostMapping(value = "/scan", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseMap startScan(@RequestParam String scanNm,
                             @RequestParam String fileExts,
                             @RequestParam("file") MultipartFile file,
                             @RequestAttribute("loginUserId") String loginUserId,
                             @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "C", SCAN);
        return secureService.startScan(scanNm, fileExts, file, loginUserId, utilProject.require(projectId));
    }

    @GetMapping("/scan")
    public List<BaseMap> getScanList(@RequestAttribute("loginUserId") String loginUserId,
                                     @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "R", SCAN, RESULT);
        return secureService.getScanList(utilProject.require(projectId));
    }

    @GetMapping("/scan/detail")
    public BaseMap getScanDetail(@QueryParam BaseMap body,
                                 @RequestAttribute("loginUserId") String loginUserId,
                                 @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "R", SCAN, RESULT);
        return secureService.getScanDetail(body, utilProject.require(projectId));
    }

    @DeleteMapping("/scan")
    public BaseMap deleteScan(@RequestParam Long scanSn,
                              @RequestAttribute("loginUserId") String loginUserId,
                              @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "D", SCAN, RESULT);
        return secureService.deleteScan(scanSn, utilProject.require(projectId));
    }

    /* ───── 오탐 ───── */

    @PutMapping("/finding/fp")
    public BaseMap updateFp(@RequestBody Map<String, Object> body,
                            @RequestAttribute("loginUserId") String loginUserId,
                            @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "U", FP);     // 오탐 처리 · 해제는 오탐 관리 권한 (관리자)
        return secureService.updateFp(body, loginUserId, utilProject.require(projectId));
    }

    /* ───── 오탐 신청 : 결과를 볼 수 있으면 신청 · 취소, 처리는 오탐 관리 수정 권한 (관리자) ───── */

    @PostMapping("/fp/req")
    public BaseMap requestFp(@RequestBody Map<String, Object> body,
                             @RequestAttribute("loginUserId") String loginUserId,
                             @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "R", SCAN, RESULT);
        return secureService.requestFp(body, loginUserId, utilProject.require(projectId));
    }

    @PostMapping("/fp/req/cancel")
    public BaseMap cancelFpReq(@RequestBody Map<String, Object> body,
                               @RequestAttribute("loginUserId") String loginUserId,
                               @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "R", SCAN, RESULT);
        return secureService.cancelFpReq(body, loginUserId, utilProject.require(projectId));
    }

    @GetMapping("/fp/req")
    public List<BaseMap> getFpReqList(@RequestParam(defaultValue = "") String sttsCd,
                                      @RequestParam(defaultValue = "") String keyword,
                                      @RequestAttribute("loginUserId") String loginUserId,
                                      @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "R", FP);
        return secureService.getFpReqList(sttsCd, keyword, utilProject.require(projectId));
    }

    @PostMapping("/fp/req/process")
    public BaseMap processFpReq(@RequestBody Map<String, Object> body,
                                @RequestAttribute("loginUserId") String loginUserId,
                                @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "U", FP);
        return secureService.processFpReq(body, loginUserId, utilProject.require(projectId));
    }

    @GetMapping("/fp")
    public List<BaseMap> getFpList(@RequestParam(defaultValue = "") String keyword,
                                   @RequestAttribute("loginUserId") String loginUserId,
                                   @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "R", FP);
        return secureService.getFpList(keyword, utilProject.require(projectId));
    }

    @PostMapping("/fp/release")
    public BaseMap releaseFp(@RequestBody Map<String, Object> body,
                             @RequestAttribute("loginUserId") String loginUserId,
                             @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        menuAuth.require(loginUserId, "U", FP);
        return secureService.releaseFp(body, utilProject.require(projectId));
    }

    /* ───── 룰 ───── */

    @GetMapping("/rule")
    public List<BaseMap> getRuleList(@RequestAttribute("loginUserId") String loginUserId) {
        menuAuth.require(loginUserId, "R", RULE);
        return secureService.getRuleList();
    }

    @PutMapping("/rule/use")
    public BaseMap updateRuleUse(@RequestBody Map<String, Object> body,
                                 @RequestAttribute("loginUserId") String loginUserId) {
        menuAuth.require(loginUserId, "U", RULE);
        return secureService.updateRuleUse(body, loginUserId);
    }
}

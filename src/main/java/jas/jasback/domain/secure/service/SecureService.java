package jas.jasback.domain.secure.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.ntf.service.NtfService;
import jas.jasback.domain.secure.dao.SecureDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * 시큐어코딩 점검 화면 : 점검 요청 · 최근 점검 결과 · 결과 보기 · 오탐 관리 · 룰 관리
 *   점검은 선택한 프로젝트(X-Project-Id) 기준. ZIP 을 임시 파일로 옮긴 뒤 SecureScanWorker 가 비동기로 점검한다
 */
@Service
@RequiredArgsConstructor
public class SecureService {
    public static final List<String> FILE_EXTS = List.of("java", "jsp", "xml", "properties", "yml", "yaml");
    /** 서버 전체에서 대기 · 점검 중일 수 있는 점검 수 (실행기 2개 + 대기). AsyncConfig 대기열(100)보다 작게 */
    static final int MAX_ACTIVE_SCAN = 10;

    /** 점검 요청을 처리하는 중인 사용자 (같은 사용자의 동시 요청 막기) */
    private final Set<String> starting = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private final SecureDao secureDao;
    private final SecureScanWorker secureScanWorker;
    private final NtfService ntfService;

    /* ═══════════════ 점검 ═══════════════ */

    public BaseMap startScan(String scanNm, String fileExts, MultipartFile file, String userId, Integer projectId) {
        String name = str(scanNm);
        if (name.isEmpty()) throw new IllegalArgumentException("점검명을 입력해 주세요.");
        if (name.length() > 200) throw new IllegalArgumentException("점검명은 200자까지 입력할 수 있습니다.");
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("소스 ZIP 파일을 선택해 주세요.");
        String fileNm = str(file.getOriginalFilename());
        if (!fileNm.toLowerCase().endsWith(".zip")) throw new IllegalArgumentException("ZIP 파일만 올릴 수 있습니다.");

        Set<String> exts = new LinkedHashSet<>();
        for (String ext : str(fileExts).toLowerCase().split(",")) {
            String e = ext.trim().replace(".", "");
            if (FILE_EXTS.contains(e)) exts.add(e);
        }
        if (exts.isEmpty()) throw new IllegalArgumentException("점검할 파일 유형을 하나 이상 골라 주세요.");

        // 동시 점검 제한 (보안 점검 L7) : ZIP 은 최대 300MB 라 대기열이 쌓이면 디스크와 CPU 를 다 쓸 수 있다
        //   사용자당 진행 중 1건, 서버 전체 MAX_ACTIVE_SCAN 건. 같은 사용자가 동시에 보낸 요청은 starting 으로 막는다
        if (userId == null || !starting.add(userId)) {
            throw new IllegalStateException("진행 중인 점검이 있습니다. 끝난 뒤에 다시 요청해 주세요.");
        }
        try {
            if (secureDao.countActiveScan(new BaseMap().set("loginUserId", userId)) > 0) {
                throw new IllegalStateException("진행 중인 점검이 있습니다. 끝난 뒤에 다시 요청해 주세요.");
            }
            if (secureDao.countActiveScan(new BaseMap()) >= MAX_ACTIVE_SCAN) {
                throw new IllegalStateException("지금 점검 요청이 많습니다. 잠시 뒤에 다시 요청해 주세요.");
            }

            // 요청이 끝나면 업로드 임시 파일이 지워지므로 따로 옮겨 둔다 (점검이 끝나면 워커가 지운다)
            Path zipPath;
            try {
                zipPath = Files.createTempFile("jas-secure-", ".zip");
                file.transferTo(zipPath);
            } catch (IOException e) {
                throw new IllegalStateException("업로드한 파일을 저장하지 못했습니다.");
            }

            BaseMap scan = new BaseMap()
                    .set("projectId", projectId)
                    .set("scanNm", name)
                    .set("fileNm", fileNm.length() > 300 ? fileNm.substring(0, 300) : fileNm)
                    .set("fileExts", String.join(",", exts))
                    .set("loginUserId", userId);
            secureDao.insertScan(scan);
            long scanSn = ((Number) scan.get("scanSn")).longValue();

            secureScanWorker.run(scanSn, projectId, zipPath, exts);
            return new BaseMap().set("scanSn", scanSn);
        } finally {
            starting.remove(userId);
        }
    }

    public List<BaseMap> getScanList(Integer projectId) {
        return secureDao.getScanList(new BaseMap().set("projectId", projectId));
    }

    /** 결과 보기 : 점검 요약 + 룰별 건수 + 탐지 목록 (필터) */
    public BaseMap getScanDetail(Map<String, ?> body, Integer projectId) {
        BaseMap scan = getScanOrThrow(body.get("scanSn"), projectId);
        BaseMap param = new BaseMap()
                .set("scanSn", scan.get("scanSn"))
                .set("actionSe", str(body.get("actionSe")))
                .set("fpYn", str(body.get("fpYn")))
                .set("ruleId", str(body.get("ruleId")))
                .set("keyword", str(body.get("keyword")));
        return new BaseMap()
                .set("scan", scan)
                .set("ruleSummary", secureDao.getRuleSummary(param))
                .set("findings", secureDao.getFindingList(param));
    }

    @Transactional
    public BaseMap deleteScan(Object scanSn, Integer projectId) {
        BaseMap scan = getScanOrThrow(scanSn, projectId);
        if ("RUNNING".equals(scan.get("sttsCd")) || "WAIT".equals(scan.get("sttsCd"))) {
            throw new IllegalStateException("진행 중인 점검은 삭제할 수 없습니다. 끝난 뒤 삭제해 주세요.");
        }
        return new BaseMap().set("res", secureDao.deleteScan(new BaseMap().set("scanSn", scan.get("scanSn"))));
    }

    /* ═══════════════ 오탐 ═══════════════ */

    /**
     * 오탐 처리 / 해제 : 같은 프로젝트의 (룰 · 파일 · 줄 내용) 탐지를 모든 점검에서 함께 바꾸고,
     * 오탐 등록(T_SEC_FP)에 남겨 다음 점검부터 자동으로 오탐 처리한다
     */
    @Transactional
    public BaseMap updateFp(Map<String, ?> body, String userId, Integer projectId) {
        BaseMap finding = secureDao.getFinding(new BaseMap().set("scanSn", body.get("scanSn")).set("findingSn", body.get("findingSn")));
        if (finding == null || !Objects.equals(str(finding.get("projectId")), String.valueOf(projectId))) {
            throw new IllegalArgumentException("탐지를 찾을 수 없습니다. 다시 조회해 주세요.");
        }
        String fpYn = "Y".equals(str(body.get("fpYn"))) ? "Y" : "N";
        BaseMap key = new BaseMap()
                .set("projectId", projectId)
                .set("ruleId", finding.get("ruleId"))
                .set("filePath", finding.get("filePath"))
                .set("lineHash", finding.get("lineHash"));
        return applyFp(key, fpYn, finding.get("lineCn"), str(body.get("fpRsn")), userId);
    }

    /** 오탐 관리 탭에서 해제 */
    @Transactional
    public BaseMap releaseFp(Map<String, ?> body, Integer projectId) {
        BaseMap key = new BaseMap()
                .set("projectId", projectId)
                .set("ruleId", str(body.get("ruleId")))
                .set("filePath", str(body.get("filePath")))
                .set("lineHash", str(body.get("lineHash")));
        return applyFp(key, "N", null, null, null);
    }

    private BaseMap applyFp(BaseMap key, String fpYn, Object lineCn, String fpRsn, String userId) {
        if ("Y".equals(fpYn)) {
            secureDao.insertFp(new BaseMap().set("lineCn", lineCn).set("fpRsn", fpRsn.isEmpty() ? null : fpRsn).set("loginUserId", userId)
                    .set("projectId", key.get("projectId")).set("ruleId", key.get("ruleId"))
                    .set("filePath", key.get("filePath")).set("lineHash", key.get("lineHash")));
            // 대기 중인 오탐 신청이 있으면 승인으로 닫는다 (관리자가 결과 팝업에서 바로 처리한 경우)
            secureDao.processFpReq(new BaseMap().set("sttsCd", "APPROVED").set("loginUserId", userId)
                    .set("projectId", key.get("projectId")).set("ruleId", key.get("ruleId"))
                    .set("filePath", key.get("filePath")).set("lineHash", key.get("lineHash")));
        } else {
            secureDao.deleteFp(key);
        }
        secureDao.updateFindingFp(new BaseMap().set("fpYn", fpYn)
                .set("projectId", key.get("projectId")).set("ruleId", key.get("ruleId"))
                .set("filePath", key.get("filePath")).set("lineHash", key.get("lineHash")));
        List<Long> scanSnList = secureDao.getScanSnListByFp(key);
        for (Long scanSn : scanSnList) {
            secureDao.updateScanCount(new BaseMap().set("scanSn", scanSn));
        }
        return new BaseMap().set("fpYn", fpYn).set("scanCnt", scanSnList.size());
    }

    /* ═══════════════ 오탐 신청 ═══════════════
       사용자는 탐지를 오탐으로 신청하고(사유 필수), 오탐 관리 수정 권한이 있는 관리자가 승인 · 반려한다.
       승인하면 오탐 처리와 같다 (다음 점검부터 같은 줄 자동 오탐) */

    @Transactional
    public BaseMap requestFp(Map<String, ?> body, String userId, Integer projectId) {
        BaseMap finding = secureDao.getFinding(new BaseMap().set("scanSn", body.get("scanSn")).set("findingSn", body.get("findingSn")));
        if (finding == null || !Objects.equals(str(finding.get("projectId")), String.valueOf(projectId))) {
            throw new IllegalArgumentException("탐지를 찾을 수 없습니다. 다시 조회해 주세요.");
        }
        if ("Y".equals(str(finding.get("fpYn")))) {
            throw new IllegalArgumentException("이미 오탐으로 처리된 탐지입니다.");
        }
        String reqRsn = str(body.get("reqRsn")).trim();
        if (reqRsn.isEmpty()) throw new IllegalArgumentException("오탐이라고 보는 이유를 입력해 주세요.");
        if (reqRsn.length() > 500) throw new IllegalArgumentException("신청 사유는 500자까지 입력할 수 있습니다.");

        BaseMap key = fpKey(projectId, finding.get("ruleId"), finding.get("filePath"), finding.get("lineHash"));
        BaseMap req = secureDao.getFpReq(key);
        if (req != null && "WAIT".equals(str(req.get("sttsCd")))) {
            throw new IllegalArgumentException("이미 오탐 신청이 접수된 줄입니다. 관리자 처리를 기다려 주세요.");
        }
        secureDao.upsertFpReq(fpKey(projectId, finding.get("ruleId"), finding.get("filePath"), finding.get("lineHash"))
                .set("scanSn", finding.get("scanSn")).set("lineNo", finding.get("lineNo"))
                .set("lineCn", finding.get("lineCn")).set("reqRsn", reqRsn).set("loginUserId", userId));

        List<String> managers = secureDao.getFpManagerIdList(new BaseMap().set("projectId", projectId));
        ntfService.notify(managers, List.of(userId), projectId, "APRV_REQ", "오탐 신청 " + finding.get("ruleId"),
                fileName(str(finding.get("filePath"))) + " : " + reqRsn, "/secure/FpManage", null);
        return new BaseMap().set("sttsCd", "WAIT");
    }

    /** 신청 취소 : 신청한 본인, 대기 중일 때만 */
    @Transactional
    public BaseMap cancelFpReq(Map<String, ?> body, String userId, Integer projectId) {
        BaseMap key = fpKey(projectId, body.get("ruleId"), body.get("filePath"), body.get("lineHash"));
        BaseMap req = secureDao.getFpReq(key);
        if (req == null || !"WAIT".equals(str(req.get("sttsCd")))) {
            throw new IllegalArgumentException("취소할 수 있는 신청이 없습니다. 이미 처리됐을 수 있습니다.");
        }
        if (!userId.equals(str(req.get("reqId")))) {
            throw new IllegalStateException("본인이 신청한 건만 취소할 수 있습니다.");
        }
        return new BaseMap().set("res", secureDao.deleteFpReq(key));
    }

    /** 승인 · 반려 (관리자) */
    @Transactional
    public BaseMap processFpReq(Map<String, ?> body, String userId, Integer projectId) {
        BaseMap key = fpKey(projectId, body.get("ruleId"), body.get("filePath"), body.get("lineHash"));
        BaseMap req = secureDao.getFpReq(key);
        if (req == null || !"WAIT".equals(str(req.get("sttsCd")))) {
            throw new IllegalArgumentException("대기 중인 신청이 아닙니다. 다시 조회해 주세요.");
        }
        boolean approve = "Y".equals(str(body.get("aprvYn")));
        String rjctRsn = str(body.get("rjctRsn")).trim();
        if (!approve && rjctRsn.isEmpty()) throw new IllegalArgumentException("반려 사유를 입력해 주세요.");
        if (rjctRsn.length() > 500) throw new IllegalArgumentException("반려 사유는 500자까지 입력할 수 있습니다.");

        if (approve) {
            applyFp(key, "Y", req.get("lineCn"), str(req.get("reqRsn")), userId);   // 오탐 등록 + 신청 승인
        } else {
            secureDao.processFpReq(fpKey(projectId, key.get("ruleId"), key.get("filePath"), key.get("lineHash"))
                    .set("sttsCd", "REJECTED").set("rjctRsn", rjctRsn).set("loginUserId", userId));
        }

        String file = fileName(str(req.get("filePath")));
        ntfService.notify(List.of(str(req.get("reqId"))), List.of(userId), projectId, approve ? "APPROVED" : "REJECTED",
                (approve ? "오탐 승인 " : "오탐 신청 반려 ") + req.get("ruleId"),
                approve ? file + " : 다음 점검부터 이 줄은 오탐으로 처리됩니다." : file + " : " + rjctRsn,
                "/secure/SecureCoding", null);
        return new BaseMap().set("sttsCd", approve ? "APPROVED" : "REJECTED");
    }

    public List<BaseMap> getFpReqList(String sttsCd, String keyword, Integer projectId) {
        return secureDao.getFpReqList(new BaseMap().set("projectId", projectId).set("sttsCd", str(sttsCd)).set("keyword", str(keyword)));
    }

    private static BaseMap fpKey(Integer projectId, Object ruleId, Object filePath, Object lineHash) {
        if (str(ruleId).isEmpty() || str(filePath).isEmpty() || str(lineHash).isEmpty()) {
            throw new IllegalArgumentException("오탐 신청 대상을 찾을 수 없습니다. 다시 조회해 주세요.");
        }
        return new BaseMap().set("projectId", projectId).set("ruleId", str(ruleId)).set("filePath", str(filePath)).set("lineHash", str(lineHash));
    }

    private static String fileName(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    public List<BaseMap> getFpList(String keyword, Integer projectId) {
        return secureDao.getFpList(new BaseMap().set("projectId", projectId).set("keyword", str(keyword)));
    }

    /* ═══════════════ 룰 ═══════════════ */

    public List<BaseMap> getRuleList() {
        return secureDao.getRuleList(new BaseMap());
    }

    public BaseMap updateRuleUse(Map<String, ?> body, String userId) {
        String useYn = "Y".equals(str(body.get("useYn"))) ? "Y" : "N";
        int res = secureDao.updateRuleUse(new BaseMap().set("ruleId", str(body.get("ruleId"))).set("useYn", useYn).set("loginUserId", userId));
        if (res == 0) throw new IllegalArgumentException("룰을 찾을 수 없습니다.");
        return new BaseMap().set("useYn", useYn);
    }

    /* ═══════════════ 공통 ═══════════════ */

    private BaseMap getScanOrThrow(Object scanSn, Integer projectId) {
        if (str(scanSn).isEmpty()) throw new IllegalArgumentException("점검을 골라 주세요.");
        BaseMap scan = secureDao.getScan(new BaseMap().set("scanSn", scanSn));
        if (scan == null || !Objects.equals(str(scan.get("projectId")), String.valueOf(projectId))) {
            throw new IllegalArgumentException("점검을 찾을 수 없습니다. 선택한 프로젝트를 확인해 주세요.");
        }
        return scan;
    }

    private static String str(Object value) {
        return value == null ? "" : value.toString().trim();
    }
}

package jas.jasback.domain.secure.service;

import jas.jasback.com.BaseMap;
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

    private final SecureDao secureDao;
    private final SecureScanWorker secureScanWorker;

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

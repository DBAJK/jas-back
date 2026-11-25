package jas.jasback.domain.std.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.std.dao.StdJsDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 표준 변경 이력 적재 : 자체 표준(T_STD_*, SRC_SE = 'JAS')이 바뀔 때마다 확정 영역(T_JS_STD_*)에 다음 차수를 쌓는다.
 * 변경 이력 조회 · 변경 상세 · 대시보드 변경 추이는 이 영역을 읽는다 (StdHistDao.xml).
 *
 *   NEW    : 등록 직후 (채팅 승인 · 직접 등록 · 엑셀 업로드 · 가져오기)
 *   MODIFY : 수정 직후 (직접 수정 · 동의어 등록 시 폐기예정 지정). 바뀐 것이 없으면 차수를 올리지 않는다
 *   DELETE : 삭제 직전 (행이 지워지기 전에 떠야 한다). 상태 DISUSE
 *
 * 호출하는 쪽 트랜잭션 안에서 실행된다. 이력을 못 쌓으면 표준 변경도 함께 되돌린다.
 */
@Component
@RequiredArgsConstructor
public class StdJsHistWriter {
    private static final Map<String, String[]> TABLE = Map.of(
            "WORD", new String[]{"T_JS_STD_WORD", "WORD_ID"},
            "TERM", new String[]{"T_JS_STD_TERM", "TERM_ID"},
            "DOMAIN", new String[]{"T_JS_STD_DOMAIN", "DMN_ID"});

    private final StdJsDao stdJsDao;

    /** 이력 근거 : 변경 사유 · 근거 신청 / 가져오기 · 처리자 */
    public static BaseMap reason(String chgRsn, String userId) {
        return new BaseMap().set("chgRsn", chgRsn).set("aprvrId", userId).set("loginUserId", userId);
    }

    public void record(String stdSe, Object stdId, String chgSe, BaseMap ctx) {
        String[] table = TABLE.get(stdSe);
        if (table == null || stdId == null || String.valueOf(stdId).isBlank()) {
            throw new IllegalArgumentException("이력을 남길 표준을 알 수 없습니다. (" + stdSe + " " + stdId + ")");
        }
        BaseMap param = new BaseMap()
                .set("table", table[0])
                .set("idCol", table[1])
                .set("stdId", String.valueOf(stdId))
                .set("chgSe", chgSe)
                .set("chgRsn", ctx.get("chgRsn"))
                .set("reqSn", ctx.get("reqSn"))
                .set("reqItemSn", ctx.get("reqItemSn"))
                .set("importSn", ctx.get("importSn"))
                .set("aprvrId", ctx.get("aprvrId"))
                .set("loginUserId", ctx.get("loginUserId"));

        if ("MODIFY".equals(chgSe) && countSame(stdSe, param) > 0) {
            return;
        }
        stdJsDao.closeLatest(param);
        switch (stdSe) {
            case "WORD" -> stdJsDao.insertWord(param);
            case "TERM" -> stdJsDao.insertTerm(param);
            default -> stdJsDao.insertDomain(param);
        }
    }

    /** 새로 만든 표준 여러 건의 첫 차수를 한 번에 (표준사전 가져오기 : 직전 차수 · 같은 내용 확인이 필요 없다) */
    public void recordNew(String stdSe, List<String> stdIds, BaseMap ctx) {
        if (stdIds.isEmpty()) {
            return;
        }
        BaseMap param = new BaseMap()
                .set("stdIds", stdIds)
                .set("chgSe", "NEW")
                .set("chgRsn", ctx.get("chgRsn"))
                .set("importSn", ctx.get("importSn"))
                .set("aprvrId", ctx.get("aprvrId"))
                .set("loginUserId", ctx.get("loginUserId"));
        int cnt = switch (stdSe) {
            case "WORD" -> stdJsDao.insertWord(param);
            case "TERM" -> stdJsDao.insertTerm(param);
            default -> stdJsDao.insertDomain(param);
        };
        if (cnt != stdIds.size()) {
            throw new IllegalStateException("이력을 남기지 못한 표준이 있습니다. (" + stdSe + " " + cnt + "/" + stdIds.size() + ")");
        }
    }

    private int countSame(String stdSe, BaseMap param) {
        return switch (stdSe) {
            case "WORD" -> stdJsDao.countSameWord(param);
            case "TERM" -> stdJsDao.countSameTerm(param);
            default -> stdJsDao.countSameDomain(param);
        };
    }

    /** 프로젝트 자체 표준에 같은 약어가 이미 있는지 (승인 직전 재확인) */
    public boolean existsAbbr(String stdSe, String abbr, Object projectId) {
        String[] col = switch (stdSe) {
            case "WORD" -> new String[]{"T_STD_WORD", "ENG_ABBR_NM"};
            case "TERM" -> new String[]{"T_STD_TERM", "ENG_ABBR_NM"};
            default -> new String[]{"T_STD_DOMAIN", "DMN_ABBR"};
        };
        return stdJsDao.countJasAbbr(new BaseMap().set("table", col[0]).set("abbrCol", col[1])
                .set("abbr", abbr).set("projectId", projectId)) > 0;
    }

    /** 프로젝트에 같은 이름의 도메인이 이미 있는지 (확정 영역 도메인명은 프로젝트 안에서 유니크) */
    public boolean existsDomainNm(String nm, Object projectId) {
        return stdJsDao.countJasDomainNm(new BaseMap().set("nm", nm).set("projectId", projectId)) > 0;
    }
}

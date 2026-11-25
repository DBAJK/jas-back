package jas.jasback.domain.std.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.chat.service.ChatAccessChecker;
import jas.jasback.domain.std.dao.StdManageDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static jas.jasback.domain.std.service.StdManageService.requireStdSe;
import static jas.jasback.domain.std.service.StdManageService.str;

/**
 * 유사어 검증 (UID_DST_DIC_003) : 프로젝트 사전 안에서 이름 · 약어가 비슷한 단어 · 용어 쌍을 찾고 판정한다
 *   유형 : 약어 중복 · 명칭 중복 · 동의어 의심 · 포함 관계 · 유사
 *   처리 : 동의어 등록 (한쪽을 기준으로 두고 다른 쪽을 동의어로, 필요하면 폐기예정) / 반려 (별개로 확정, 다시 후보로 나오지 않음)
 *   조회는 누구나, 처리는 그 프로젝트의 표준관리자만
 */
@Service
@RequiredArgsConstructor
public class StdSimilarService {
    private static final BigDecimal DEFAULT_MIN_SCORE = new BigDecimal("0.4");
    private static final BigDecimal SYNONYM_SCORE = new BigDecimal("0.5");

    private final StdManageDao stdManageDao;
    private final ChatAccessChecker accessChecker;
    private final StdJsHistWriter histWriter;

    public List<BaseMap> getPairList(Map<String, ?> body, Integer projectId) {
        String stdSe = requireStdSe(str(body.get("stdSe")).isEmpty() ? "WORD" : str(body.get("stdSe")));
        BigDecimal minScore = DEFAULT_MIN_SCORE;
        if (!str(body.get("minScore")).isEmpty()) {
            try {
                minScore = new BigDecimal(str(body.get("minScore")));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("유사도 기준이 올바르지 않습니다.");
            }
        }

        List<BaseMap> pairs = stdManageDao.getSimilarPairList(new BaseMap()
                .set("projectId", projectId)
                .set("stdSe", stdSe)
                .set("minScore", minScore)
                .set("keyword", str(body.get("keyword"))));
        pairs.forEach(StdSimilarService::judge);
        return pairs;
    }

    /** 유형 판정 + 화면 표시용 유사도(%) */
    static void judge(BaseMap pair) {
        String nmA = str(pair.get("nmA"));
        String nmB = str(pair.get("nmB"));
        BigDecimal nmScore = decimal(pair.get("nmScore"));
        BigDecimal abbrScore = decimal(pair.get("abbrScore"));

        String type;
        String typeNm;
        String tone;
        if (str(pair.get("abbrA")).equalsIgnoreCase(str(pair.get("abbrB")))) {
            type = "ABBR_DUP"; typeNm = "약어 중복"; tone = "danger";
        } else if (nmA.equals(nmB)) {
            type = "NAME_DUP"; typeNm = "명칭 중복"; tone = "danger";
        } else if (nmA.contains(nmB) || nmB.contains(nmA)) {
            type = "CONTAIN"; typeNm = "포함 관계"; tone = "muted";
        } else if (nmScore.compareTo(SYNONYM_SCORE) >= 0) {
            type = "SYNONYM"; typeNm = "동의어 의심"; tone = "warn";
        } else {
            type = "SIMILAR"; typeNm = "유사"; tone = "muted";
        }
        pair.set("type", type)
                .set("typeNm", typeNm)
                .set("tone", tone)
                .set("scorePct", nmScore.max(abbrScore).multiply(BigDecimal.valueOf(100)).intValue());
    }

    /**
     * 동의어 등록 : stdId(기준) 에 synId 의 이름 · 약어를 동의어로 단다.
     * deprecateYn = Y 면 synId 쪽을 폐기예정으로 (단어는 대체 단어 = 기준 단어)
     */
    @Transactional
    public BaseMap registerSynonym(Map<String, ?> body, String userId, Integer projectId) {
        requireManager(userId, projectId);
        String stdSe = requireStdSe(str(body.get("stdSe")));
        String stdId = str(body.get("stdId"));
        String synId = str(body.get("synId"));
        if (stdId.isEmpty() || synId.isEmpty() || stdId.equals(synId)) {
            throw new IllegalArgumentException("기준과 동의어로 등록할 대상을 각각 골라 주세요.");
        }

        BaseMap std = find(stdSe, stdId, projectId);
        BaseMap syn = find(stdSe, synId, projectId);
        boolean isWord = "WORD".equals(stdSe);
        String synNm = str(syn.get(isWord ? "wordNm" : "termNm"));

        BaseMap param = new BaseMap().set("projectId", projectId).set("loginUserId", userId);
        stdManageDao.insertSynonym(param.set("stdSe", stdSe).set("stdId", stdId)
                .set("synNm", synNm).set("synAbbr", syn.get("engAbbrNm")));

        boolean deprecate = "Y".equals(str(body.get("deprecateYn")));
        if (deprecate) {
            BaseMap target = new BaseMap().set("projectId", projectId).set("loginUserId", userId)
                    .set("stdId", synId).set("rplcId", stdId);
            if (isWord) stdManageDao.deprecateWord(target);
            else stdManageDao.deprecateTerm(target);
            histWriter.record(stdSe, synId, "MODIFY",
                    StdJsHistWriter.reason("유사어 검증 : " + std.get(isWord ? "wordNm" : "termNm") + " 의 동의어로 통합", userId));
        }
        return new BaseMap()
                .set("stdNm", std.get(isWord ? "wordNm" : "termNm"))
                .set("synNm", synNm)
                .set("deprecateYn", deprecate ? "Y" : "N");
    }

    /** 반려 : 별개 단어 · 용어로 확정 (다시 후보로 나오지 않는다) */
    @Transactional
    public BaseMap reject(Map<String, ?> body, String userId, Integer projectId) {
        requireManager(userId, projectId);
        String stdSe = requireStdSe(str(body.get("stdSe")));
        String idA = str(body.get("stdIdA"));
        String idB = str(body.get("stdIdB"));
        if (idA.isEmpty() || idB.isEmpty() || idA.equals(idB)) {
            throw new IllegalArgumentException("반려할 쌍이 올바르지 않습니다.");
        }
        find(stdSe, idA, projectId);
        find(stdSe, idB, projectId);

        boolean ordered = idA.compareTo(idB) < 0;
        stdManageDao.insertSimilarReject(new BaseMap()
                .set("projectId", projectId)
                .set("stdSe", stdSe)
                .set("stdIdA", ordered ? idA : idB)
                .set("stdIdB", ordered ? idB : idA)
                .set("rjctRsn", str(body.get("rjctRsn")).isEmpty() ? null : str(body.get("rjctRsn")))
                .set("loginUserId", userId));
        return new BaseMap().set("res", 1);
    }

    private BaseMap find(String stdSe, String id, Integer projectId) {
        BaseMap row = "WORD".equals(stdSe)
                ? stdManageDao.getWord(new BaseMap().set("wordId", id).set("projectId", projectId))
                : stdManageDao.getTerm(new BaseMap().set("termId", id).set("projectId", projectId));
        if (row == null) {
            throw new IllegalArgumentException("대상을 찾을 수 없습니다. 다시 조회해 주세요. (" + id + ")");
        }
        return row;
    }

    private void requireManager(String userId, Integer projectId) {
        if (!accessChecker.canEditStd(userId, projectId)) {
            throw new IllegalStateException("이 프로젝트의 표준관리자와 DB관리자만 처리할 수 있습니다.");
        }
    }

    private static BigDecimal decimal(Object value) {
        return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString());
    }
}

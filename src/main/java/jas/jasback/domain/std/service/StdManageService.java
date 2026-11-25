package jas.jasback.domain.std.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.chat.dao.StdDao;
import jas.jasback.domain.chat.service.ChatAccessChecker;
import jas.jasback.domain.std.dao.StdManageDao;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 표준사전 관리 화면의 등록 · 수정 · 삭제 · 엑셀 업로드 (UID_DST_DIC_001 단어 · UID_DST_DIC_002 용어)
 *   - 선택한 프로젝트의 자체 표준(JAS)만 고친다. 원천 사전은 조회만 한다
 *   - 그 프로젝트의 표준관리자(프로젝트 권한 MNGR)만 바로 반영한다. 일반 사용자는 채팅 표준봇으로 신청한다
 *   - 용어는 영문약어를 _ 로 나눈 구성 단어가 모두 등록돼 있어야 하고, 도메인은 프로젝트의 자체 도메인이어야 한다
 *   - 엑셀 업로드는 모든 행이 통과해야 저장한다 (하나라도 틀리면 아무것도 저장하지 않고 행별 오류를 돌려준다)
 */
@Service
@RequiredArgsConstructor
public class StdManageService {
    public static final List<String> STTS = List.of("USE", "PENDING", "VERIFY", "DEPRECATED");
    private static final Pattern WORD_ABBR = Pattern.compile("^[A-Z][A-Z0-9_]*$");   // 채팅 신청 규칙과 같다 (고객등급 CUST_GRD 같은 합성 단어 허용)
    private static final Pattern TERM_ABBR = Pattern.compile("^[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*$");
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    /** 도메인 데이터 타입 : 타입명(길이,소수) → group(2) 길이, group(3) 소수 */
    private static final Pattern DATA_TYPE = Pattern.compile("^([A-Z][A-Z0-9 ]*)(?:\\((\\d{1,5})(?:,(\\d{1,3}))?\\))?$");
    private static final int MAX_UPLOAD_ROWS = 2000;
    private static final int MAX_UPLOAD_ERRORS = 50;
    private static final int MAX_CODE_VALS = 500;

    // 엑셀 양식 열 순서 (* 필수)
    private static final List<String> WORD_COLUMNS = List.of("단어명*", "영문명*", "영문약어*", "형태", "형식단어(Y/N)", "설명");
    private static final List<String> TERM_COLUMNS = List.of("용어명*", "영문약어*", "도메인 약어*", "설명", "개인정보(Y/N)", "암호화(Y/N)");

    private final StdManageDao stdManageDao;
    private final StdDao stdDao;
    private final ChatAccessChecker accessChecker;
    private final StdJsHistWriter histWriter;

    /* ═══════════════ 권한 ═══════════════ */

    public BaseMap getMyAuth(String userId, Integer projectId) {
        // isManager : 표준사전을 바로 고칠 수 있는지 (표준관리자 · DB관리자). 승인 권한과는 다르다
        return new BaseMap().set("isManager", accessChecker.canEditStd(userId, projectId));
    }

    private void requireManager(String userId, Integer projectId) {
        if (!accessChecker.canEditStd(userId, projectId)) {
            throw new IllegalStateException("이 프로젝트의 표준관리자와 DB관리자만 표준사전을 바로 고칠 수 있습니다. 채팅 표준봇에서 신청해 주세요.");
        }
    }

    /* ═══════════════ 단어 ═══════════════ */

    @Transactional
    public BaseMap saveWord(Map<?, ?> body, String userId, Integer projectId) {
        requireManager(userId, projectId);
        BaseMap word = normalizeWord(body).set("projectId", projectId).set("loginUserId", userId);
        boolean isNew = word.get("wordId") == null;
        BaseMap before = isNew ? null : stdManageDao.getWord(word);
        if (!isNew && before == null) {
            throw new IllegalArgumentException("수정할 단어를 찾을 수 없습니다. 자체 표준 단어만 고칠 수 있습니다.");
        }
        throwIfInvalid(validateWord(word));
        // 용어가 쓰는 단어의 약어를 바꾸면 그 용어의 구성 단어가 끊긴다
        if (!isNew && !str(before.get("engAbbrNm")).equalsIgnoreCase(str(word.get("engAbbrNm")))) {
            requireNotUsedByTerm(str(before.get("engAbbrNm")), projectId, "영문약어를 바꿀");
        }

        if (isNew) {
            word.set("wordId", stdDao.getNextWordId(new BaseMap()));
            stdManageDao.insertWord(word);
        } else {
            stdManageDao.updateWord(word);
        }
        histWriter.record("WORD", word.get("wordId"), isNew ? "NEW" : "MODIFY",
                StdJsHistWriter.reason(isNew ? "표준단어 관리 화면 등록" : "표준단어 관리 화면 수정", userId));
        return new BaseMap().set("wordId", word.get("wordId"));
    }

    @Transactional
    public BaseMap deleteWord(String wordId, String userId, Integer projectId) {
        requireManager(userId, projectId);
        BaseMap param = new BaseMap().set("wordId", wordId).set("projectId", projectId);
        BaseMap word = stdManageDao.getWord(param);
        if (word == null) {
            throw new IllegalArgumentException("삭제할 단어를 찾을 수 없습니다. 자체 표준 단어만 지울 수 있습니다.");
        }
        requireNotUsedByTerm(str(word.get("engAbbrNm")), projectId, "삭제할");
        stdManageDao.deleteSimilarRejectByStd(new BaseMap().set("projectId", projectId).set("stdSe", "WORD").set("stdId", wordId));
        histWriter.record("WORD", wordId, "DELETE", StdJsHistWriter.reason("표준단어 관리 화면 삭제", userId));   // 지우기 전에 뜬다
        return new BaseMap().set("res", stdManageDao.deleteWord(param));
    }

    /** 단어를 구성 단어로 쓰는 용어가 있으면 막는다 (도메인 삭제와 같은 규칙) */
    private void requireNotUsedByTerm(String wordAbbr, Integer projectId, String action) {
        List<BaseMap> terms = stdManageDao.getWordTermList(new BaseMap().set("abbr", wordAbbr).set("projectId", projectId));
        if (!terms.isEmpty()) {
            String sample = terms.stream().limit(3).map((t) -> str(t.get("termNm")) + "(" + str(t.get("engAbbrNm")) + ")")
                    .collect(java.util.stream.Collectors.joining(", "));
            throw new IllegalStateException(String.format("단어 '%s' 를 쓰는 용어가 %d건 있어 %s 수 없습니다. (%s%s) 용어를 먼저 고치거나 지워 주세요.",
                    wordAbbr, terms.size(), action, sample, terms.size() > 3 ? " 외" : ""));
        }
    }

    private BaseMap normalizeWord(Map<?, ?> body) {
        return new BaseMap()
                .set("wordId", nullIfBlank(body.get("wordId")))
                .set("wordNm", str(body.get("wordNm")))
                .set("engNm", str(body.get("engNm")))
                .set("engAbbrNm", str(body.get("engAbbrNm")).toUpperCase())
                .set("wordSe", str(body.get("wordSe")).isEmpty() ? "명사" : str(body.get("wordSe")))
                .set("frmWordYn", yn(body.get("frmWordYn")))
                .set("wordDc", nullIfBlank(body.get("wordDc")))
                .set("sttsCd", str(body.get("sttsCd")).isEmpty() ? "USE" : str(body.get("sttsCd")).toUpperCase())
                .set("rplcWordId", nullIfBlank(body.get("rplcWordId")))
                .set("rplcDt", nullIfBlank(body.get("rplcDt")));
    }

    private List<String> validateWord(BaseMap word) {
        List<String> errors = new ArrayList<>();
        String nm = str(word.get("wordNm"));
        String abbr = str(word.get("engAbbrNm"));

        if (nm.isEmpty()) errors.add("단어명을 입력해 주세요.");
        if (str(word.get("engNm")).isEmpty()) errors.add("영문명을 입력해 주세요.");
        if (abbr.isEmpty()) errors.add("영문약어를 입력해 주세요.");
        if (nm.length() > 100) errors.add("단어명은 100자까지 입력할 수 있습니다.");
        if (str(word.get("engNm")).length() > 200) errors.add("영문명은 200자까지 입력할 수 있습니다.");
        if (abbr.length() > 50) errors.add("영문약어는 50자까지 입력할 수 있습니다.");
        if (!abbr.isEmpty() && !WORD_ABBR.matcher(abbr).matches()) {
            errors.add("단어 영문약어 '" + abbr + "' 는 영문 대문자로 시작하고 영문 대문자 · 숫자 · _ 만 쓸 수 있습니다.");
        }
        if (!STTS.contains(str(word.get("sttsCd")))) errors.add("상태 값이 올바르지 않습니다.");
        if (word.get("rplcDt") != null && !DATE.matcher(str(word.get("rplcDt"))).matches()) {
            errors.add("폐기 예정일은 YYYY-MM-DD 형식으로 입력해 주세요.");
        }

        Object rplcWordId = word.get("rplcWordId");
        if (rplcWordId != null) {
            if (rplcWordId.equals(word.get("wordId"))) {
                errors.add("대체 단어로 자기 자신을 지정할 수 없습니다.");
            } else if (stdManageDao.getWord(new BaseMap().set("wordId", rplcWordId).set("projectId", word.get("projectId"))) == null) {
                errors.add("대체 단어를 찾을 수 없습니다.");
            }
        }

        if (!nm.isEmpty() && !abbr.isEmpty()) {
            BaseMap dup = stdManageDao.getWordDuplicate(word);
            if (dup != null) {
                errors.add(Boolean.TRUE.equals(dup.get("abbrDupYn"))
                        ? "영문약어 '" + abbr + "' 를 단어 '" + dup.get("wordNm") + "' 가 쓰고 있습니다."
                        : "같은 단어명이 이미 있습니다. (" + dup.get("engAbbrNm") + ")");
            }
        }
        return errors;
    }

    /* ═══════════════ 용어 ═══════════════ */

    /** 용어 약어의 구성 단어 · 도메인 확인 (등록 화면에서 입력할 때마다 호출) */
    public BaseMap checkTerm(String engAbbrNm, String dmnId, Integer projectId) {
        String abbr = str(engAbbrNm).toUpperCase();
        List<String> parts = abbr.isEmpty() ? List.of() : Arrays.stream(abbr.split("_")).filter(p -> !p.isEmpty()).toList();

        Map<String, BaseMap> words = new HashMap<>();
        if (!parts.isEmpty()) {
            for (BaseMap word : stdManageDao.getWordListByAbbrs(new BaseMap().set("abbrs", parts).set("projectId", projectId))) {
                words.put(str(word.get("engAbbrNm")), word);
            }
        }

        List<BaseMap> partList = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        List<String> deprecated = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (String part : parts) {
            BaseMap word = words.get(part);
            partList.add(new BaseMap()
                    .set("abbr", part)
                    .set("wordId", word == null ? null : word.get("wordId"))
                    .set("wordNm", word == null ? null : word.get("wordNm"))
                    .set("sttsCd", word == null ? null : word.get("sttsCd")));
            if (word == null) {
                missing.add(part);
            } else {
                names.add(str(word.get("wordNm")));
                if ("DEPRECATED".equals(word.get("sttsCd"))) deprecated.add(part);
            }
        }

        // 도메인 : 고른 도메인, 없으면 마지막 단어(분류어)와 약어가 같은 도메인을 추천
        BaseMap domain = null;
        if (dmnId != null && !dmnId.isBlank()) {
            domain = stdManageDao.getDomain(new BaseMap().set("dmnId", dmnId).set("projectId", projectId));
        }
        BaseMap suggested = parts.isEmpty() ? null
                : stdManageDao.getDomain(new BaseMap().set("dmnAbbr", parts.get(parts.size() - 1)).set("projectId", projectId));

        return new BaseMap()
                .set("parts", partList)
                .set("missing", missing)
                .set("deprecated", deprecated)
                .set("cmpsWordNm", missing.isEmpty() && !names.isEmpty() ? String.join("+", names) : null)
                .set("domain", domain)
                .set("suggestedDomain", suggested);
    }

    @Transactional
    public BaseMap saveTerm(Map<?, ?> body, String userId, Integer projectId) {
        requireManager(userId, projectId);
        BaseMap term = normalizeTerm(body).set("projectId", projectId).set("loginUserId", userId);
        boolean isNew = term.get("termId") == null;
        if (!isNew && stdManageDao.getTerm(term) == null) {
            throw new IllegalArgumentException("수정할 용어를 찾을 수 없습니다. 자체 표준 용어만 고칠 수 있습니다.");
        }
        throwIfInvalid(validateTerm(term));

        if (isNew) {
            term.set("termId", stdDao.getNextTermId(new BaseMap()));
            stdManageDao.insertTerm(term);
        } else {
            stdManageDao.updateTerm(term);
        }
        histWriter.record("TERM", term.get("termId"), isNew ? "NEW" : "MODIFY",
                StdJsHistWriter.reason(isNew ? "표준용어 관리 화면 등록" : "표준용어 관리 화면 수정", userId));
        return new BaseMap().set("termId", term.get("termId"));
    }

    @Transactional
    public BaseMap deleteTerm(String termId, String userId, Integer projectId) {
        requireManager(userId, projectId);
        BaseMap param = new BaseMap().set("termId", termId).set("projectId", projectId);
        if (stdManageDao.getTerm(param) == null) {
            throw new IllegalArgumentException("삭제할 용어를 찾을 수 없습니다. 자체 표준 용어만 지울 수 있습니다.");
        }
        stdManageDao.deleteSimilarRejectByStd(new BaseMap().set("projectId", projectId).set("stdSe", "TERM").set("stdId", termId));
        histWriter.record("TERM", termId, "DELETE", StdJsHistWriter.reason("표준용어 관리 화면 삭제", userId));   // 지우기 전에 뜬다
        return new BaseMap().set("res", stdManageDao.deleteTerm(param));
    }

    private BaseMap normalizeTerm(Map<?, ?> body) {
        return new BaseMap()
                .set("termId", nullIfBlank(body.get("termId")))
                .set("termNm", str(body.get("termNm")))
                .set("engAbbrNm", str(body.get("engAbbrNm")).toUpperCase())
                .set("dmnId", nullIfBlank(body.get("dmnId")))
                .set("dmnAbbr", str(body.get("dmnAbbr")).toUpperCase())
                .set("termDc", nullIfBlank(body.get("termDc")))
                .set("prvcYn", yn(body.get("prvcYn")))
                .set("encptYn", yn(body.get("encptYn")))
                .set("sttsCd", str(body.get("sttsCd")).isEmpty() ? "USE" : str(body.get("sttsCd")).toUpperCase());
    }

    /** 검사하면서 dmnId(도메인 약어로 들어온 경우) · cmpsWordNm 을 채운다 */
    private List<String> validateTerm(BaseMap term) {
        List<String> errors = new ArrayList<>();
        Integer projectId = (Integer) term.get("projectId");
        String nm = str(term.get("termNm"));
        String abbr = str(term.get("engAbbrNm"));

        if (nm.isEmpty()) errors.add("용어명을 입력해 주세요.");
        if (abbr.isEmpty()) errors.add("영문약어를 입력해 주세요.");
        if (nm.length() > 200) errors.add("용어명은 200자까지 입력할 수 있습니다.");
        if (abbr.length() > 100) errors.add("영문약어는 100자까지 입력할 수 있습니다.");
        if (!abbr.isEmpty() && !TERM_ABBR.matcher(abbr).matches()) {
            errors.add("용어 영문약어 '" + abbr + "' 는 단어 약어를 _ 로 이어 주세요. (예: CUST_NM)");
        }
        if (!STTS.contains(str(term.get("sttsCd")))) errors.add("상태 값이 올바르지 않습니다.");

        // 도메인 : 화면은 dmnId, 엑셀은 도메인 약어
        BaseMap domain = null;
        if (term.get("dmnId") != null) {
            domain = stdManageDao.getDomain(new BaseMap().set("dmnId", term.get("dmnId")).set("projectId", projectId));
        } else if (!str(term.get("dmnAbbr")).isEmpty()) {
            domain = stdManageDao.getDomain(new BaseMap().set("dmnAbbr", term.get("dmnAbbr")).set("projectId", projectId));
        }
        if (domain == null) {
            errors.add(term.get("dmnId") == null && str(term.get("dmnAbbr")).isEmpty()
                    ? "도메인을 선택해 주세요."
                    : "도메인 '" + (term.get("dmnId") != null ? term.get("dmnId") : term.get("dmnAbbr")) + "' 를 이 프로젝트의 자체 도메인에서 찾을 수 없습니다.");
        } else {
            term.set("dmnId", domain.get("dmnId"));
        }

        if (!abbr.isEmpty() && TERM_ABBR.matcher(abbr).matches()) {
            BaseMap check = checkTerm(abbr, null, projectId);
            List<?> missing = (List<?>) check.get("missing");
            if (!missing.isEmpty()) {
                errors.add("구성 단어가 등록돼 있지 않습니다: " + String.join(", ", missing.stream().map(String::valueOf).toList()));
            }
            term.set("cmpsWordNm", check.get("cmpsWordNm"));
        }

        if (!nm.isEmpty() && !abbr.isEmpty()) {
            BaseMap dup = stdManageDao.getTermDuplicate(term);
            if (dup != null) {
                errors.add(Boolean.TRUE.equals(dup.get("abbrDupYn"))
                        ? "영문약어 '" + abbr + "' 를 용어 '" + dup.get("termNm") + "' 가 쓰고 있습니다."
                        : "같은 용어명이 이미 있습니다. (" + dup.get("engAbbrNm") + ")");
            }
        }
        return errors;
    }

    /* ═══════════════ 도메인 ═══════════════ */

    @Transactional
    public BaseMap saveDomain(Map<?, ?> body, String userId, Integer projectId) {
        requireManager(userId, projectId);
        BaseMap domain = normalizeDomain(body).set("projectId", projectId).set("loginUserId", userId);
        boolean isNew = domain.get("dmnId") == null;
        if (!isNew && stdManageDao.getDomain(new BaseMap().set("dmnId", domain.get("dmnId")).set("projectId", projectId)) == null) {
            throw new IllegalArgumentException("수정할 도메인을 찾을 수 없습니다. 자체 표준 도메인만 고칠 수 있습니다.");
        }
        throwIfInvalid(validateDomain(domain));

        if (isNew) {
            domain.set("dmnId", stdDao.getNextDomainId(new BaseMap()));
            stdManageDao.insertDomain(domain);
        } else {
            stdManageDao.updateDomain(domain);
        }
        histWriter.record("DOMAIN", domain.get("dmnId"), isNew ? "NEW" : "MODIFY",
                StdJsHistWriter.reason(isNew ? "도메인 관리 화면 등록" : "도메인 관리 화면 수정", userId));
        return new BaseMap().set("dmnId", domain.get("dmnId"));
    }

    /** 쓰는 용어가 있으면 지우지 않는다 (용어가 도메인을 참조) */
    @Transactional
    public BaseMap deleteDomain(String dmnId, String userId, Integer projectId) {
        requireManager(userId, projectId);
        BaseMap param = new BaseMap().set("dmnId", dmnId).set("projectId", projectId);
        BaseMap domain = stdManageDao.getDomain(param);
        if (domain == null) {
            throw new IllegalArgumentException("삭제할 도메인을 찾을 수 없습니다. 자체 표준 도메인만 지울 수 있습니다.");
        }
        int termCnt = stdManageDao.countDomainTerm(param);
        if (termCnt > 0) {
            throw new IllegalStateException(String.format("도메인 '%s' 를 쓰는 용어가 %d건 있어 삭제할 수 없습니다. 용어의 도메인을 먼저 바꿔 주세요.",
                    domain.get("dmnNm"), termCnt));
        }
        histWriter.record("DOMAIN", dmnId, "DELETE", StdJsHistWriter.reason("도메인 관리 화면 삭제", userId));   // 지우기 전에 뜬다
        return new BaseMap().set("res", stdManageDao.deleteDomain(param));
    }

    /** 데이터 타입 정리 : 대문자, 괄호 · 쉼표 주변 공백 제거 (DOUBLE PRECISION 처럼 이름 안의 공백은 한 칸으로 둔다) */
    public static String normalizeDataType(Object value) {
        return str(value).toUpperCase().trim()
                .replaceAll("\\s+", " ")
                .replaceAll("\\s*\\(\\s*", "(")
                .replaceAll("\\s*,\\s*", ",")
                .replaceAll("\\s*\\)", ")");
    }

    public static boolean isValidDataType(String dataType) {
        return DATA_TYPE.matcher(dataType).matches();
    }

    /** 데이터 타입의 길이 · 소수 : VARCHAR(8) → [8, null], NUMERIC(15,2) → [15, 2], TIMESTAMP → [null, null] */
    public static Integer[] dataLenScale(String dataType) {
        java.util.regex.Matcher m = DATA_TYPE.matcher(dataType);
        if (!m.matches() || m.group(2) == null) {
            return new Integer[]{null, null};
        }
        return new Integer[]{Integer.valueOf(m.group(2)), m.group(3) != null ? Integer.valueOf(m.group(3)) : null};
    }

    private BaseMap normalizeDomain(Map<?, ?> body) {
        String dataType = normalizeDataType(body.get("dataType"));
        Integer[] len = dataLenScale(dataType);
        return new BaseMap()
                .set("dmnId", nullIfBlank(body.get("dmnId")))
                .set("dmnNm", str(body.get("dmnNm")))
                .set("dmnAbbr", str(body.get("dmnAbbr")).toUpperCase())
                .set("dataType", dataType)
                .set("dataLen", len[0])
                .set("dataScale", len[1])
                .set("dmnDc", nullIfBlank(body.get("dmnDc")))
                .set("dmnGroupNm", nullIfBlank(body.get("dmnGroupNm")));
    }

    private List<String> validateDomain(BaseMap domain) {
        List<String> errors = new ArrayList<>();
        String nm = str(domain.get("dmnNm"));
        String abbr = str(domain.get("dmnAbbr"));
        String dataType = str(domain.get("dataType"));

        if (nm.isEmpty()) errors.add("도메인명을 입력해 주세요.");
        if (abbr.isEmpty()) errors.add("분류어(약어)를 입력해 주세요.");
        if (dataType.isEmpty()) errors.add("데이터 타입을 입력해 주세요.");
        if (nm.length() > 100) errors.add("도메인명은 100자까지 입력할 수 있습니다.");
        if (abbr.length() > 50) errors.add("분류어는 50자까지 입력할 수 있습니다.");
        if (str(domain.get("dmnGroupNm")).length() > 50) errors.add("그룹은 50자까지 입력할 수 있습니다.");
        if (!abbr.isEmpty() && !WORD_ABBR.matcher(abbr).matches()) {
            errors.add("분류어 '" + abbr + "' 는 영문 대문자로 시작하고 영문 대문자 · 숫자 · _ 만 쓸 수 있습니다.");
        }
        if (!dataType.isEmpty() && !DATA_TYPE.matcher(dataType).matches()) {
            errors.add("데이터 타입 '" + dataType + "' 형식이 올바르지 않습니다. (예: VARCHAR(20), NUMERIC(15,2), TIMESTAMP)");
        }

        if (!nm.isEmpty() && !abbr.isEmpty()) {
            BaseMap dup = stdManageDao.getDomainDuplicate(domain);
            if (dup != null) {
                errors.add(Boolean.TRUE.equals(dup.get("abbrDupYn"))
                        ? "분류어 '" + abbr + "' 를 도메인 '" + dup.get("dmnNm") + "' 가 쓰고 있습니다."
                        : "같은 도메인명이 이미 있습니다. (" + dup.get("dmnAbbr") + ")");
            }
        }
        return errors;
    }

    /* ═══════════════ 엑셀 업로드 ═══════════════ */

    /** 엑셀(.xlsx) · CSV 일괄 등록. 하나라도 틀리면 저장하지 않고 행별 오류를 돌려준다 */
    @Transactional
    public BaseMap upload(String stdSe, MultipartFile file, String userId, Integer projectId) {
        requireManager(userId, projectId);
        boolean isWord = requireStdSe(stdSe).equals("WORD");
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("업로드할 파일을 선택해 주세요.");
        }

        List<List<String>> rows = readRows(file);
        if (rows.size() <= 1) {
            throw new IllegalArgumentException("양식의 2번째 행부터 데이터를 입력해 주세요.");
        }
        if (rows.size() - 1 > MAX_UPLOAD_ROWS) {
            throw new IllegalArgumentException("한 번에 " + MAX_UPLOAD_ROWS + "행까지 올릴 수 있습니다.");
        }

        List<String> errors = new ArrayList<>();
        List<BaseMap> items = new ArrayList<>();
        List<String> skipped = new ArrayList<>();      // 이미 같은 명칭 · 약어로 등록된 행 : 오류로 보지 않고 건너뛴다
        Set<String> abbrSeen = new HashSet<>();
        Set<String> nmSeen = new HashSet<>();

        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (row.stream().allMatch(String::isBlank)) continue;
            int rowNo = i + 1;

            BaseMap item = isWord ? wordFromRow(row) : termFromRow(row);
            item.set("projectId", projectId).set("loginUserId", userId);
            String abbr = str(item.get("engAbbrNm"));
            String nm = str(item.get(isWord ? "wordNm" : "termNm"));

            // 같은 명칭 · 같은 약어가 이미 있으면 건너뛴다 (다시 올린 파일 · 일부만 새로운 파일). 명칭이나 약어만 겹치면 오류
            if (!nm.isEmpty() && !abbr.isEmpty()) {
                BaseMap dup = isWord ? stdManageDao.getWordDuplicate(item) : stdManageDao.getTermDuplicate(item);
                if (dup != null && nm.equals(str(dup.get(isWord ? "wordNm" : "termNm"))) && abbr.equalsIgnoreCase(str(dup.get("engAbbrNm")))) {
                    skipped.add(nm + "(" + abbr + ")");
                    abbrSeen.add(abbr);
                    nmSeen.add(nm);
                    continue;
                }
            }
            List<String> rowErrors = isWord ? validateWord(item) : validateTerm(item);

            if (!abbr.isEmpty() && !abbrSeen.add(abbr)) rowErrors.add("영문약어 '" + abbr + "' 가 파일 안에서 중복됩니다.");
            if (!nm.isEmpty() && !nmSeen.add(nm)) rowErrors.add("'" + nm + "' 가 파일 안에서 중복됩니다.");

            rowErrors.forEach(e -> errors.add(rowNo + "행 : " + e));
            items.add(item);
        }

        if (items.isEmpty() && skipped.isEmpty()) {
            throw new IllegalArgumentException("등록할 행이 없습니다.");
        }
        if (!errors.isEmpty()) {
            return new BaseMap()
                    .set("ok", false)
                    .set("total", items.size() + skipped.size())
                    .set("skipCnt", skipped.size())
                    .set("errorCnt", errors.size())
                    .set("errors", errors.subList(0, Math.min(MAX_UPLOAD_ERRORS, errors.size())));
        }

        BaseMap reason = StdJsHistWriter.reason(isWord ? "표준단어 엑셀 업로드" : "표준용어 엑셀 업로드", userId);
        for (BaseMap item : items) {
            if (isWord) {
                stdManageDao.insertWord(item.set("wordId", stdDao.getNextWordId(new BaseMap())));
                histWriter.record("WORD", item.get("wordId"), "NEW", reason);
            } else {
                stdManageDao.insertTerm(item.set("termId", stdDao.getNextTermId(new BaseMap())));
                histWriter.record("TERM", item.get("termId"), "NEW", reason);
            }
        }
        return new BaseMap().set("ok", true).set("count", items.size()).set("skipCnt", skipped.size());
    }

    private BaseMap wordFromRow(List<String> row) {
        return normalizeWord(Map.of(
                "wordNm", cell(row, 0), "engNm", cell(row, 1), "engAbbrNm", cell(row, 2),
                "wordSe", cell(row, 3), "frmWordYn", cell(row, 4), "wordDc", cell(row, 5)));
    }

    private BaseMap termFromRow(List<String> row) {
        return normalizeTerm(Map.of(
                "termNm", cell(row, 0), "engAbbrNm", cell(row, 1), "dmnAbbr", cell(row, 2),
                "termDc", cell(row, 3), "prvcYn", cell(row, 4), "encptYn", cell(row, 5)));
    }

    /** 업로드 양식 (.xlsx) : 머리글 + 예시 1행 */
    public byte[] template(String stdSe) {
        boolean isWord = requireStdSe(stdSe).equals("WORD");
        List<String> columns = isWord ? WORD_COLUMNS : TERM_COLUMNS;
        List<String> example = isWord
                ? List.of("고객", "Customer", "CUST", "명사", "N", "상품 · 서비스를 이용하는 사람")
                : List.of("고객명", "CUST_NM", "NM", "고객의 이름", "Y", "N");

        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(isWord ? "표준단어" : "표준용어");
            CellStyle headStyle = workbook.createCellStyle();
            Font bold = workbook.createFont();
            bold.setBold(true);
            headStyle.setFont(bold);

            Row head = sheet.createRow(0);
            Row sample = sheet.createRow(1);
            for (int i = 0; i < columns.size(); i++) {
                Cell cell = head.createCell(i);
                cell.setCellValue(columns.get(i));
                cell.setCellStyle(headStyle);
                sample.createCell(i).setCellValue(example.get(i));
                sheet.setColumnWidth(i, 18 * 256);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("양식 파일을 만들지 못했습니다.");
        }
    }

    private List<List<String>> readRows(MultipartFile file) {
        String name = str(file.getOriginalFilename()).toLowerCase();
        try (InputStream in = file.getInputStream()) {
            if (name.endsWith(".csv")) {
                return readCsv(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
            if (!name.endsWith(".xlsx") && !name.endsWith(".xls")) {
                throw new IllegalArgumentException("엑셀(.xlsx) 또는 CSV 파일만 올릴 수 있습니다.");
            }
            try (Workbook workbook = WorkbookFactory.create(in)) {
                DataFormatter formatter = new DataFormatter();
                Sheet sheet = workbook.getSheetAt(0);
                List<List<String>> rows = new ArrayList<>();
                for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                    Row row = sheet.getRow(r);
                    List<String> values = new ArrayList<>();
                    if (row != null) {
                        for (int c = 0; c < Math.max(row.getLastCellNum(), 0); c++) {
                            values.add(formatter.formatCellValue(row.getCell(c)).trim());
                        }
                    }
                    rows.add(values);
                }
                return rows;
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("파일을 읽지 못했습니다. 양식 파일인지 확인해 주세요.");
        }
    }

    /** 따옴표로 감싼 칸("a,b", "" 이스케이프)을 처리하는 간단한 CSV 파서 */
    static List<List<String>> readCsv(String text) {
        if (text.startsWith("﻿")) text = text.substring(1);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else if (ch == '"') {
                    quoted = false;
                } else {
                    cell.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                row.add(cell.toString().trim());
                cell.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString().trim());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else {
                cell.append(ch);
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString().trim());
            rows.add(row);
        }
        return rows;
    }

    /* ═══════════════ 공통 ═══════════════ */

    /* ═══════════════ 코드 관리 탭 : 코드성 용어의 코드값 (sql/05_code_val.sql) ═══════════════ */

    public List<BaseMap> getCodeTermList(Map<?, ?> body, Integer projectId) {
        return stdManageDao.getCodeTermList(new BaseMap().set("projectId", projectId).set("keyword", str(body.get("keyword"))));
    }

    public List<BaseMap> getCodeValList(String termId, Integer projectId) {
        return stdManageDao.getCodeValList(new BaseMap().set("projectId", projectId).set("termId", termId));
    }

    /** 용어 하나의 코드값 목록을 통째로 바꾼다. 표준관리자만, 하나라도 틀리면 저장하지 않는다 */
    @Transactional
    public BaseMap saveCodeVals(Map<?, ?> body, String userId, Integer projectId) {
        requireManager(userId, projectId);
        String termId = str(body.get("termId"));
        BaseMap term = stdManageDao.getCodeTerm(new BaseMap().set("projectId", projectId).set("termId", termId));
        if (term == null) {
            throw new IllegalArgumentException("코드값을 관리할 수 있는 용어가 아닙니다. 자체 표준의 코드성 용어(도메인 CD)만 고칠 수 있습니다.");
        }

        List<?> list = body.get("items") instanceof List<?> l ? l : List.of();
        if (list.size() > MAX_CODE_VALS) {
            throw new IllegalArgumentException("코드값은 한 용어에 " + MAX_CODE_VALS + "개까지 등록할 수 있습니다.");
        }
        int maxLen = codeMaxLen(term);
        List<BaseMap> items = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            Map<?, ?> row = list.get(i) instanceof Map<?, ?> m ? m : Map.of();
            String label = (i + 1) + "행 : ";
            String codeVl = str(row.get("codeVl"));
            String codeNm = str(row.get("codeNm"));
            if (codeVl.isEmpty()) errors.add(label + "코드값을 입력해 주세요.");
            else if (codeVl.length() > maxLen) errors.add(label + "코드값 '" + codeVl + "' 는 " + maxLen + "자까지 입력할 수 있습니다." + (maxLen < 50 ? " (도메인 길이)" : ""));
            else if (!seen.add(codeVl.toUpperCase())) errors.add(label + "코드값 '" + codeVl + "' 가 중복됩니다.");
            if (codeNm.isEmpty()) errors.add(label + "코드명을 입력해 주세요.");
            else if (codeNm.length() > 200) errors.add(label + "코드명은 200자까지 입력할 수 있습니다.");
            if (str(row.get("codeDc")).length() > 1000) errors.add(label + "설명은 1000자까지 입력할 수 있습니다.");
            items.add(new BaseMap()
                    .set("codeVl", codeVl)
                    .set("codeNm", codeNm)
                    .set("codeDc", nullIfBlank(row.get("codeDc")))
                    .set("sortOrd", i + 1)
                    .set("useYn", "N".equalsIgnoreCase(str(row.get("useYn"))) ? "N" : "Y"));
        }
        throwIfInvalid(errors);

        BaseMap param = new BaseMap().set("projectId", projectId).set("termId", termId).set("loginUserId", userId);
        stdManageDao.deleteCodeVal(param);
        if (!items.isEmpty()) {
            stdManageDao.insertCodeVal(param.set("items", items));
        }
        return new BaseMap().set("termId", termId).set("codeCnt", items.size());
    }

    /** 코드값 최대 길이 : 도메인 길이가 있으면 그 길이 (50 이하), 없으면 50 */
    private static int codeMaxLen(BaseMap term) {
        try {
            int len = Integer.parseInt(str(term.get("dataLen")));
            return len > 0 ? Math.min(len, 50) : 50;
        } catch (NumberFormatException e) {
            return 50;
        }
    }

    static String requireStdSe(String stdSe) {
        if (!"WORD".equals(stdSe) && !"TERM".equals(stdSe)) {
            throw new IllegalArgumentException("대상(단어 · 용어)이 올바르지 않습니다.");
        }
        return stdSe;
    }

    private static void throwIfInvalid(List<String> errors) {
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", errors));
        }
    }

    private static String cell(List<String> row, int index) {
        return index < row.size() ? row.get(index) : "";
    }

    private static String yn(Object value) {
        return "Y".equalsIgnoreCase(str(value)) ? "Y" : "N";
    }

    private static Object nullIfBlank(Object value) {
        return str(value).isEmpty() ? null : str(value);
    }

    static String str(Object value) {
        return value == null ? "" : value.toString().trim();
    }
}

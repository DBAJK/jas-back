package jas.jasback.domain.chat.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.ntf.service.NtfService;
import jas.jasback.domain.chat.dao.StdDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static jas.jasback.domain.chat.service.StdRequestService.str;

/**
 * 표준용어 검증 (UID_DST_CHT_004)
 * - 입력 : 용어(컬럼) 목록 텍스트 또는 SQL(DDL) 파일 내용
 * - 규칙 : 등록 표준용어 → 적합 / 미등록 단어 포함 → 위반 / 분류어(도메인) 누락 · 데이터 타입 불일치 → 경고
 */
@Service
@RequiredArgsConstructor
public class StdVerifyService {
    private static final int MAX_COLUMNS = 500;
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z][A-Za-z0-9_]*$");
    private static final Pattern DDL_COLUMN = Pattern.compile("^\"?([A-Za-z][A-Za-z0-9_]*)\"?\\s+([A-Za-z][A-Za-z0-9 ]*(?:\\([^)]*\\))?)");
    private static final Set<String> DDL_KEYWORDS = Set.of(
            "CREATE", "TABLE", "PRIMARY", "CONSTRAINT", "UNIQUE", "FOREIGN", "KEY", "CHECK", "INDEX",
            "COMMENT", "ALTER", "DROP", "INSERT", "SELECT", "REFERENCES", "WITH", "TABLESPACE");
    private static final double RECOMMEND_TERM_SCORE = 0.45;

    private final StdDao stdDao;
    private final ChatService chatService;
    private final NtfService ntfService;

    public void verify(String channelId, Integer projectId, String text, String fileNm, String userId) {
        Map<String, String> columns = extractColumns(text);
        if (columns.isEmpty()) {
            chatService.postBotCard(channelId, "검증할 용어(컬럼명)를 찾지 못했습니다.", "HELP", new CardBuilder("검증 방법")
                    .row("/검증 [용어 목록]", "예) /검증 CUST_NM, CUST_REGDT, ORD_AMT_TOT")
                    .row("파일 첨부", "SQL(DDL) · 텍스트 파일을 [+]로 첨부")
                    .build());
            return;
        }

        // 선택한 프로젝트의 표준사전 한 번에 조회
        BaseMap project = new BaseMap().set("projectId", projectId);
        Map<String, BaseMap> words = new HashMap<>();
        for (BaseMap word : stdDao.getActiveWordList(project)) {
            words.put(str(word.get("engAbbrNm")), word);
        }
        Map<String, BaseMap> domains = new HashMap<>();
        for (BaseMap domain : stdDao.getDomainList(project)) {
            domains.put(str(domain.get("dmnAbbr")), domain);
        }
        Map<String, BaseMap> terms = new HashMap<>();
        for (BaseMap term : stdDao.getTermListByAbbrs(new BaseMap().set("abbrs", new ArrayList<>(columns.keySet())).set("projectId", projectId))) {
            terms.put(str(term.get("engAbbrNm")).toUpperCase(), term);
        }
        // 같은 단어 조합인데 순서만 다른 표준용어 (정렬 키 → 용어)
        Map<String, BaseMap> sameWordTerms = new HashMap<>();
        List<String> sortKeys = columns.keySet().stream().map(StdVerifyService::sortKey).distinct().toList();
        for (BaseMap term : stdDao.getTermListBySortKeys(new BaseMap().set("keys", sortKeys).set("projectId", projectId))) {
            sameWordTerms.put(str(term.get("sortKey")), term);
        }

        List<BaseMap> results = new ArrayList<>();
        int okCnt = 0;
        int violationCnt = 0;
        int warningCnt = 0;

        for (Map.Entry<String, String> column : columns.entrySet()) {
            BaseMap result = check(projectId, column.getKey(), column.getValue(), words, domains, terms, sameWordTerms);
            results.add(result);
            switch (str(result.get("result"))) {
                case "적합" -> okCnt++;
                case "위반" -> violationCnt++;
                default -> warningCnt++;
            }
        }

        List<String> mainViolations = results.stream()
                .filter(r -> "위반".equals(r.get("result")))
                .map(r -> str(r.get("colNm")))
                .limit(3)
                .toList();

        String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        BaseMap table = CardBuilder.table("표준용어 검증 결과" + (fileNm != null ? " · " + fileNm : ""),
                List.of(new String[]{"colNm", "입력값"}, new String[]{"dataType", "데이터 타입"},
                        new String[]{"result", "결과"}, new String[]{"reason", "사유"},
                        new String[]{"recommend", "권고값"}),
                results);

        boolean orderViolation = results.stream().anyMatch(r -> "ORDER".equals(r.get("violation")));
        boolean wordViolation = results.stream().anyMatch(r -> "WORD".equals(r.get("violation")));
        String violationText = orderViolation && wordViolation ? "미등록 단어 · 단어 순서"
                : orderViolation ? "단어 순서" : "미등록 단어";

        CardBuilder card = new CardBuilder("표준용어 검증 결과")
                .row("적합", okCnt + "건", "ok")
                .row("위반", violationCnt + "건 · " + violationText, violationCnt > 0 ? "danger" : null)
                .row("경고", warningCnt + "건 · 도메인 불일치", warningCnt > 0 ? "warn" : null);
        if (!mainViolations.isEmpty()) {
            card.row("주요 위반", String.join(", ", mainViolations), "danger");
        }
        card.button(violationCnt + warningCnt > 0 ? "위반 목록 보기" : "전체 결과 보기", "SHOW_LIST", "key", "results")
                .button("엑셀 다운로드", "DOWNLOAD_CSV", "key", "results", "fileNm", "표준용어검증_" + today + ".csv")
                .data("results", table);

        chatService.postBotCard(channelId,
                String.format("%d건 검증 완료. 위반 %d건, 경고 %d건입니다.", results.size(), violationCnt, warningCnt),
                "VERIFY", card.build());

        // 알림 : 검증 결과 (요청자)
        ntfService.notify(List.of(userId), null, projectId, "VERIFY",
                String.format("표준용어 검증 완료%s", fileNm != null ? " · " + fileNm : ""),
                String.format("%d건 중 적합 %d건, 위반 %d건, 경고 %d건", results.size(), okCnt, violationCnt, warningCnt),
                "/chat/ChatRoom", Map.of("channelId", channelId));

        // 첫 번째 위반 건 수정 권고
        results.stream()
                .filter(r -> "위반".equals(r.get("result")) && !str(r.get("recommend")).isEmpty())
                .findFirst()
                .ifPresent(r -> chatService.postBotCard(channelId, str(r.get("guide")), "VERIFY_FIX",
                        new CardBuilder("수정 권고")
                                .row("입력값", str(r.get("colNm")), "danger")
                                .row("권고값", str(r.get("recommend")), "ok")
                                .row("근거", str(r.get("basis")))
                                .build()));
    }

    private BaseMap check(Integer projectId, String colNm, String dataType, Map<String, BaseMap> words, Map<String, BaseMap> domains,
                          Map<String, BaseMap> terms, Map<String, BaseMap> sameWordTerms) {
        BaseMap result = new BaseMap()
                .set("colNm", colNm)
                .set("dataType", dataType)
                .set("recommend", "")
                .set("basis", "")
                .set("guide", "");

        BaseMap term = terms.get(colNm);
        if (term != null) {
            String termType = str(term.get("dataType"));
            if (!dataType.isEmpty() && !termType.isEmpty() && !sameTypeFamily(dataType, termType)) {
                return result.set("result", "경고")
                        .set("reason", String.format("도메인 불일치 (%s ↔ %s %s)", dataType, term.get("dmnAbbr"), termType));
            }
            return result.set("result", "적합").set("reason", "등록 표준용어 · " + term.get("termNm"));
        }

        String[] parts = colNm.split("_");
        List<String> unknown = new ArrayList<>();
        List<String> deprecated = new ArrayList<>();
        for (String part : parts) {
            BaseMap word = words.get(part);
            if (word == null) {
                unknown.add(part);
            } else if ("DEPRECATED".equals(word.get("sttsCd"))) {
                deprecated.add(part + (word.get("refAbbr") != null ? "→" + word.get("refAbbr") : ""));
            }
        }

        if (!unknown.isEmpty() || !deprecated.isEmpty()) {
            List<String> reasons = new ArrayList<>();
            if (!unknown.isEmpty()) {
                reasons.add("미등록 단어 " + String.join(", ", unknown));
            }
            if (!deprecated.isEmpty()) {
                reasons.add("폐기예정 단어 " + String.join(", ", deprecated));
            }
            result.set("result", "위반").set("violation", "WORD").set("reason", String.join(" · ", reasons));
            recommend(projectId, result, colNm, parts, words, domains);
            return result;
        }

        BaseMap sameWordTerm = sameWordTerms.get(sortKey(colNm));
        if (sameWordTerm != null) {
            String recommend = str(sameWordTerm.get("engAbbrNm"));
            return result.set("result", "위반")
                    .set("violation", "ORDER")
                    .set("reason", "단어 순서 오류 · 표준용어 " + sameWordTerm.get("termNm") + "(" + recommend + ")")
                    .set("recommend", recommend)
                    .set("basis", basis(recommend, words, domains))
                    .set("guide", String.format("%s 는 단어 순서가 표준과 다릅니다.", colNm));
        }

        String last = parts[parts.length - 1];
        BaseMap domain = domains.get(last);
        if (domain == null) {
            return result.set("result", "경고").set("reason", "분류어(도메인) 누락 · 마지막 단어 " + last);
        }
        String domainType = str(domain.get("dataType"));
        if (!dataType.isEmpty() && !domainType.isEmpty() && !sameTypeFamily(dataType, domainType)) {
            return result.set("result", "경고")
                    .set("reason", String.format("도메인 불일치 (%s ↔ %s %s)", dataType, last, domainType));
        }
        return result.set("result", "적합").set("reason", "단어 조합 적합 · 용어 미등록");
    }

    /** 권고값 : 비슷한 등록 용어가 있으면 그 용어, 없으면 미등록 약어를 기존 단어 약어로 나눠 본다. (REGDT → REG_DT) */
    private void recommend(Integer projectId, BaseMap result, String colNm, String[] parts,
                           Map<String, BaseMap> words, Map<String, BaseMap> domains) {
        BaseMap similar = stdDao.getSimilarTerm(new BaseMap()
                .set("nm", "")
                .set("abbr", colNm)
                .set("minScore", RECOMMEND_TERM_SCORE)
                .set("projectId", projectId));
        if (similar != null) {
            String recommend = str(similar.get("engAbbrNm")).toUpperCase();
            result.set("recommend", recommend)
                    .set("basis", basis(recommend, words, domains))
                    .set("guide", String.format("%s 는 단어 순서·약어가 표준과 다릅니다. 등록된 표준용어 %s(%s)를 확인하세요.",
                            colNm, similar.get("stdNm"), recommend));
            return;
        }

        List<String> fixed = new ArrayList<>();
        for (String part : parts) {
            BaseMap word = words.get(part);
            if (word != null && !"DEPRECATED".equals(word.get("sttsCd"))) {
                fixed.add(part);
            } else if (word != null && word.get("refAbbr") != null) {
                fixed.add(str(word.get("refAbbr")).toUpperCase());
            } else {
                List<String> split = splitByAbbr(part, words);
                if (split == null) {
                    return;
                }
                fixed.addAll(split);
            }
        }
        String recommend = String.join("_", fixed);
        if (!recommend.equals(colNm)) {
            result.set("recommend", recommend)
                    .set("basis", basis(recommend, words, domains))
                    .set("guide", String.format("%s 는 단어 구분 · 약어가 표준과 다릅니다.", colNm));
        }
    }

    /** "REGDT" → [REG, DT] (긴 약어 우선). 나눌 수 없으면 null */
    private List<String> splitByAbbr(String value, Map<String, BaseMap> words) {
        if (value.isEmpty()) {
            return new ArrayList<>();
        }
        for (int end = value.length(); end > 0; end--) {
            String head = value.substring(0, end);
            BaseMap word = words.get(head);
            if (word != null && !"DEPRECATED".equals(word.get("sttsCd"))) {
                List<String> rest = splitByAbbr(value.substring(end), words);
                if (rest != null) {
                    rest.add(0, head);
                    return rest;
                }
            }
        }
        return null;
    }

    /** ORD_AMT_TOT → AMT_ORD_TOT (단어를 정렬해 순서와 무관하게 비교) */
    private static String sortKey(String colNm) {
        return Arrays.stream(colNm.split("_")).sorted().collect(Collectors.joining("_"));
    }

    /** CUST_REG_DTTM → 고객+등록+일시(DTTM) */
    private String basis(String abbr, Map<String, BaseMap> words, Map<String, BaseMap> domains) {
        String[] parts = abbr.split("_");
        List<String> names = new ArrayList<>();
        for (String part : parts) {
            BaseMap word = words.get(part);
            names.add(word != null ? str(word.get("wordNm")) : part);
        }
        String last = parts[parts.length - 1];
        return String.join("+", names) + (domains.containsKey(last) ? "(" + last + ")" : "");
    }

    /** 입력에서 컬럼명(대문자) → 데이터 타입 추출. SQL 이면 DDL 컬럼 정의, 아니면 식별자 목록 */
    private Map<String, String> extractColumns(String text) {
        Map<String, String> columns = new LinkedHashMap<>();
        if (text == null || text.isBlank()) {
            return columns;
        }

        boolean isDdl = text.toUpperCase().contains("CREATE TABLE");
        if (isDdl) {
            for (String line : text.split("\\r?\\n")) {
                String trimmed = line.trim().replaceFirst("^,", "").trim();
                if (trimmed.isEmpty() || trimmed.startsWith("--") || trimmed.startsWith(")")) {
                    continue;
                }
                Matcher matcher = DDL_COLUMN.matcher(trimmed);
                if (!matcher.find()) {
                    continue;
                }
                String name = matcher.group(1).toUpperCase();
                if (DDL_KEYWORDS.contains(name)) {
                    continue;
                }
                columns.putIfAbsent(name, normalizeType(matcher.group(2)));
                if (columns.size() >= MAX_COLUMNS) {
                    break;
                }
            }
            return columns;
        }

        for (String token : text.split("[\\s,;|]+")) {
            String value = token.replaceAll("^[\"'`(]+|[\"'`)]+$", "");
            if (IDENTIFIER.matcher(value).matches() && !value.startsWith("/")) {
                columns.putIfAbsent(value.toUpperCase(), "");
            }
            if (columns.size() >= MAX_COLUMNS) {
                break;
            }
        }
        return columns;
    }

    /** "varchar (8) not null" → "VARCHAR(8)" */
    private String normalizeType(String type) {
        String value = type.toUpperCase().replaceAll("\\s+(NOT|NULL|DEFAULT|PRIMARY|REFERENCES|CONSTRAINT|UNIQUE|CHECK).*$", "");
        return value.replaceAll("\\s*\\(\\s*", "(").replaceAll("\\s*\\)", ")").trim();
    }

    private boolean sameTypeFamily(String left, String right) {
        return typeFamily(left).equals(typeFamily(right));
    }

    private String typeFamily(String type) {
        String base = type.toUpperCase().replaceAll("\\(.*$", "").trim();
        if (base.matches("TIMESTAMP.*|DATETIME")) {
            return "DATETIME";
        }
        if (base.matches("NUMERIC|DECIMAL|NUMBER|INT|INTEGER|BIGINT|SMALLINT|SERIAL|BIGSERIAL|REAL|DOUBLE PRECISION|FLOAT")) {
            return "NUMBER";
        }
        if (base.matches("DATE")) {
            return "DATE";
        }
        if (base.matches("BOOLEAN|BOOL")) {
            return "BOOLEAN";
        }
        return "CHAR";
    }
}

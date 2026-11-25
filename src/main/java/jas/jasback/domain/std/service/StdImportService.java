package jas.jasback.domain.std.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.chat.dao.StdDao;
import jas.jasback.domain.chat.service.ChatAccessChecker;
import jas.jasback.domain.ntf.service.NtfService;
import jas.jasback.domain.std.dao.StdImportDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.regex.Pattern;

import static jas.jasback.com.utilQuery.updateQuery;

/**
 * 표준사전 가져오기 : 원천 사전(MCEE · KECO · MOIS · HWIS2)의 단어 · 용어 · 도메인을 선택한 프로젝트의 자체 표준(JAS)으로 복사
 *   - 원천 사전은 모든 프로젝트가 같이 보고(PROJECT_ID NULL), 겹침 검사 · 복사 대상은 선택한 프로젝트의 자체 표준이다
 *   - 명칭 · 약어만 화면의 To-Be 값으로 바꾸고 나머지 속성은 원본 그대로 복사한다
 *   - 자체 표준 약어는 유니크라 To-Be 가 자체 표준이나 이번 목록 안에서 겹치면 아무것도 저장하지 않는다
 *   - 도메인 → 단어 → 용어 순으로 넣어 용어가 이번에 가져온 도메인에 연결되게 한다
 *   - 행마다 As-Is / To-Be 를 T_STD_IMPORT_ITEM 에 남긴다 (sql/std_import_ddl.sql)
 *   - 조회 · 겹침 확인은 프로젝트 구성원 누구나, 가져오기 실행은 그 프로젝트의 표준관리자와 DB관리자
 *   - 실행하면 그 프로젝트의 표준관리자에게 알림(표준 변경)을 보낸다 (실행한 사람 제외). DB관리자는 구성원이 아니어도 가져올 수 있어서
 */
@Service
@RequiredArgsConstructor
public class StdImportService {
    private final StdImportDao stdImportDao;
    private final StdDao stdDao;
    private final ChatAccessChecker accessChecker;
    private final StdJsHistWriter histWriter;
    private final NtfService ntfService;

    private static final Set<String> SRC_SE = Set.of("MCEE", "KECO", "MOIS", "HWIS2");
    private static final List<String> STD_SE_ORDER = List.of("DOMAIN", "WORD", "TERM");
    private static final Map<String, String> STD_SE_NM = Map.of("WORD", "단어", "TERM", "용어", "DOMAIN", "도메인");
    // 자체 표준 컬럼 길이 (명칭, 약어) : T_STD_WORD 100/50, T_STD_TERM 200/100, T_STD_DOMAIN 100/50
    private static final Map<String, int[]> MAX_LEN = Map.of("WORD", new int[]{100, 50}, "TERM", new int[]{200, 100}, "DOMAIN", new int[]{100, 50});
    private static final Pattern ABBR = Pattern.compile("^[A-Z][A-Z0-9_]*$");
    private static final int MAX_ERROR = 5;
    private static final int CHUNK = 500;
    private static final Map<String, String> ID_PREFIX = Map.of("WORD", "W", "TERM", "T", "DOMAIN", "D");
    private static final Map<String, String> SRC_NM = Map.of("MCEE", "기후부", "KECO", "환경공단", "MOIS", "행정안전부", "HWIS2", "2차");

    public BaseMap getImportList(BaseMap body, Integer projectId) {
        String srcSe = requireSrcSe(body);
        BaseMap param = new BaseMap().set("srcSe", srcSe).set("keyword", body.get("keyword")).set("projectId", projectId);
        String stdSe = Objects.toString(body.get("stdSe"), "ALL");

        BaseMap result = new BaseMap().set("srcCnt", stdImportDao.getSrcCount(param));
        result.set("word", stdSe.equals("ALL") || stdSe.equals("WORD") ? stdImportDao.getWordList(param) : List.of());
        result.set("term", stdSe.equals("ALL") || stdSe.equals("TERM") ? stdImportDao.getTermList(param) : List.of());
        result.set("domain", stdSe.equals("ALL") || stdSe.equals("DOMAIN") ? stdImportDao.getDomainList(param) : List.of());
        return result;
    }

    public BaseMap checkJas(BaseMap body, Integer projectId) {
        String stdSe = requireStdSe(body.get("stdSe"));
        BaseMap check = stdImportDao.checkJas(new BaseMap()
                .set("projectId", projectId)
                .set("stdSe", stdSe)
                .set("nm", trim(body.get("nm")))
                .set("abbr", trim(body.get("abbr")).toUpperCase()));
        return check != null ? check : new BaseMap();
    }

    @Transactional
    public BaseMap importStd(BaseMap body, String userId, Integer projectId) {
        if (!accessChecker.canEditStd(userId, projectId)) {
            throw new IllegalStateException("이 프로젝트의 표준관리자와 DB관리자만 표준사전을 가져올 수 있습니다.");
        }
        String srcSe = requireSrcSe(body);
        List<BaseMap> items = toItems(body.get("items"));
        if (items.isEmpty()) {
            throw new IllegalArgumentException("가져올 행이 없습니다.");
        }
        validate(items, projectId);

        BaseMap header = updateQuery(new BaseMap().set("srcSe", srcSe).set("projectId", projectId));
        stdImportDao.insertImport(header);
        Object importSn = header.get("importSn");
        BaseMap reason = StdJsHistWriter.reason("표준사전 가져오기 (" + srcSe + ")", userId).set("importSn", importSn);

        // 종류마다 여러 행을 한 번에 넣는다 (행마다 쿼리를 돌리면 단어 · 용어 2천 건에 수 분이 걸려 화면 제한 시간을 넘긴다)
        int itemSn = 0;
        for (String stdSe : STD_SE_ORDER) {
            List<BaseMap> rows = items.stream().filter(item -> stdSe.equals(item.getString("stdSe"))).toList();
            if (rows.isEmpty()) {
                continue;
            }
            Map<String, BaseMap> src = new HashMap<>();
            for (List<BaseMap> chunk : chunks(rows)) {
                stdImportDao.getSrcRowList(new BaseMap().set("stdSe", stdSe).set("rows", chunk).set("srcSe", srcSe).set("projectId", projectId))
                        .forEach(s -> src.put(String.valueOf(s.get("srcId")), s));
            }

            int nextNo = nextIdNo(stdSe);
            List<String> newIds = new ArrayList<>();
            for (BaseMap item : rows) {
                BaseMap s = src.get(item.getString("srcId"));
                if (s == null) {
                    throw new IllegalArgumentException(STD_SE_NM.get(stdSe) + " 원본 행을 찾을 수 없습니다. 다시 조회해 주세요. (" + item.get("srcId") + ")");
                }
                String newId = ID_PREFIX.get(stdSe) + String.format("%04d", nextNo++);
                boolean modified = !Objects.equals(s.get("asIsNm"), item.get("toBeNm"))
                        || !Objects.equals(s.get("asIsAbbr"), item.get("toBeAbbr"));
                item.set("importSn", importSn)
                        .set("itemSn", ++itemSn)
                        .set("newId", newId)
                        .set("asIsNm", s.get("asIsNm"))
                        .set("asIsAbbr", s.get("asIsAbbr"))
                        .set("rowSe", modified ? "MODIFY" : "NEW");
                newIds.add(newId);
            }

            for (List<BaseMap> chunk : chunks(rows)) {
                BaseMap param = updateQuery(new BaseMap().set("rows", chunk).set("srcSe", srcSe).set("projectId", projectId));
                int cnt = switch (stdSe) {
                    case "WORD" -> stdImportDao.copyWords(param);
                    case "TERM" -> stdImportDao.copyTerms(param);
                    default -> stdImportDao.copyDomains(param);
                };
                if (cnt != chunk.size()) {
                    throw new IllegalStateException(STD_SE_NM.get(stdSe) + " 일부를 가져오지 못했습니다. 다시 조회해 주세요. (" + cnt + "/" + chunk.size() + ")");
                }
                stdImportDao.insertImportItems(param);
            }
            for (List<String> chunk : chunks(newIds)) {
                histWriter.recordNew(stdSe, chunk, reason);
            }
        }

        BaseMap key = new BaseMap().set("importSn", importSn);
        stdImportDao.updateImportCount(key);
        BaseMap result = stdImportDao.getImport(key);
        notifyManagers(result, userId, projectId);
        return result;
    }

    // 표준관리자 알림 : 누가 · 어느 원본에서 · 몇 건 (변경 이력에서 가져오기 번호로 찾는다)
    private void notifyManagers(BaseMap imp, String userId, Integer projectId) {
        String srcSe = String.valueOf(imp.get("srcSe"));
        List<String> counts = new ArrayList<>();
        if (num(imp.get("wordCnt")) > 0) counts.add("단어 " + num(imp.get("wordCnt")));
        if (num(imp.get("termCnt")) > 0) counts.add("용어 " + num(imp.get("termCnt")));
        if (num(imp.get("dmnCnt")) > 0) counts.add("도메인 " + num(imp.get("dmnCnt")));
        String title = "표준사전 가져오기 " + imp.get("importNo");
        String content = imp.get("creatrNm") + " 님이 " + SRC_NM.getOrDefault(srcSe, srcSe) + " 표준사전에서 "
                + String.join(" · ", counts) + "건을 가져왔습니다."
                + (num(imp.get("mdfcnCnt")) > 0 ? " (명칭 · 약어 수정 " + num(imp.get("mdfcnCnt")) + "건)" : "");
        ntfService.notify(accessChecker.managerIds(projectId), List.of(userId), projectId, "STD_CHG", title, content, "/hist/ChgHist", null);
    }

    private static long num(Object value) {
        return value instanceof Number n ? n.longValue() : 0;
    }

    // To-Be 형식 · 길이, 이번 목록 안 중복, 자체 표준과 겹침을 모두 모아 한 번에 알려준다
    private void validate(List<BaseMap> items, Integer projectId) {
        List<String> errors = new ArrayList<>();
        Map<String, Set<String>> abbrSeen = new HashMap<>();
        Map<String, Set<String>> nmSeen = new HashMap<>();
        Map<String, JasKeys> jasKeys = new HashMap<>();
        // 용어의 구성 단어 : 자체 표준단어 또는 이번에 같이 가져오는 단어여야 한다
        Set<String> importWordAbbrs = new HashSet<>();
        items.stream().filter((item) -> "WORD".equals(item.getString("stdSe"))).forEach((item) -> importWordAbbrs.add(item.getString("toBeAbbr")));

        for (BaseMap item : items) {
            String stdSe = item.getString("stdSe");
            String nm = item.getString("toBeNm");
            String abbr = item.getString("toBeAbbr");
            String label = STD_SE_NM.get(stdSe) + " '" + nm + "'";
            int[] maxLen = MAX_LEN.get(stdSe);

            if (nm.isEmpty() || abbr.isEmpty()) {
                errors.add(STD_SE_NM.get(stdSe) + " " + item.get("srcId") + " : To-Be 명칭과 약어를 입력해 주세요.");
                continue;
            }
            if (nm.length() > maxLen[0] || abbr.length() > maxLen[1]) {
                errors.add(label + " : 명칭은 " + maxLen[0] + "자, 약어는 " + maxLen[1] + "자까지 입력할 수 있습니다.");
            }
            if (!ABBR.matcher(abbr).matches()) {
                errors.add(label + " : 약어 '" + abbr + "' 는 영문 대문자로 시작하고 영문 · 숫자 · _ 만 쓸 수 있습니다.");
            }
            if (!abbrSeen.computeIfAbsent(stdSe, k -> new HashSet<>()).add(abbr)) {
                errors.add(label + " : 약어 '" + abbr + "' 가 가져오기 목록 안에서 중복됩니다.");
            }
            if (!nmSeen.computeIfAbsent(stdSe, k -> new HashSet<>()).add(nm)) {
                errors.add(label + " : 명칭이 가져오기 목록 안에서 중복됩니다.");
            }

            JasKeys jas = jasKeys.computeIfAbsent(stdSe, k -> loadJasKeys(k, projectId));
            if (jas.abbrToNm().containsKey(abbr)) {
                errors.add(label + " : 약어 '" + abbr + "' 를 자체 표준 '" + jas.abbrToNm().get(abbr) + "' 이(가) 쓰고 있습니다.");
            } else if (jas.nmToAbbr().containsKey(nm)) {
                errors.add(label + " : 같은 명칭이 자체 표준에 있습니다. (" + jas.nmToAbbr().get(nm) + ")");
            }
        }

        for (BaseMap item : items) {
            if (!"TERM".equals(item.getString("stdSe")) || item.getString("toBeAbbr").isEmpty()) continue;
            JasKeys words = jasKeys.computeIfAbsent("WORD", k -> loadJasKeys(k, projectId));
            List<String> missing = Arrays.stream(item.getString("toBeAbbr").split("_"))
                    .filter((part) -> !part.isEmpty() && !words.abbrToNm().containsKey(part) && !importWordAbbrs.contains(part))
                    .distinct().toList();
            if (!missing.isEmpty()) {
                errors.add("용어 '" + item.getString("toBeNm") + "' : 단어 " + String.join(", ", missing) + " 가 표준단어에 없습니다. 단어도 함께 가져오세요.");
            }
        }

        if (!errors.isEmpty()) {
            String more = errors.size() > MAX_ERROR ? "\n외 " + (errors.size() - MAX_ERROR) + "건" : "";
            throw new IllegalArgumentException("가져올 수 없는 행이 " + errors.size() + "건 있습니다.\n"
                    + String.join("\n", errors.subList(0, Math.min(MAX_ERROR, errors.size()))) + more);
        }
    }

    // 이 프로젝트 자체 표준의 약어(대문자) → 명칭, 명칭 → 약어 : 종류마다 한 번 읽는다
    private record JasKeys(Map<String, String> abbrToNm, Map<String, String> nmToAbbr) {}

    private JasKeys loadJasKeys(String stdSe, Integer projectId) {
        JasKeys keys = new JasKeys(new HashMap<>(), new HashMap<>());
        for (BaseMap row : stdImportDao.getJasKeyList(new BaseMap().set("stdSe", stdSe).set("projectId", projectId))) {
            String nm = trim(row.get("nm"));
            String abbr = trim(row.get("abbr")).toUpperCase();
            if (!abbr.isEmpty()) keys.abbrToNm().putIfAbsent(abbr, nm);
            if (!nm.isEmpty()) keys.nmToAbbr().putIfAbsent(nm, abbr);
        }
        return keys;
    }

    // 새 ID 번호 : 종류마다 한 번만 읽고 이어서 매긴다 (가져오기는 한 트랜잭션)
    private int nextIdNo(String stdSe) {
        String id = switch (stdSe) {
            case "WORD" -> stdDao.getNextWordId(new BaseMap());
            case "TERM" -> stdDao.getNextTermId(new BaseMap());
            default -> stdDao.getNextDomainId(new BaseMap());
        };
        return Integer.parseInt(id.substring(1));
    }

    // 한 문장에 넣는 행 수 제한 (JDBC 파라미터 수 32,767 미만)
    private static <T> List<List<T>> chunks(List<T> list) {
        List<List<T>> result = new ArrayList<>();
        for (int i = 0; i < list.size(); i += CHUNK) {
            result.add(list.subList(i, Math.min(i + CHUNK, list.size())));
        }
        return result;
    }

    private List<BaseMap> toItems(Object value) {
        List<BaseMap> items = new ArrayList<>();
        if (!(value instanceof List<?> list)) {
            return items;
        }
        for (Object element : list) {
            if (!(element instanceof Map<?, ?> map)) {
                continue;
            }
            BaseMap item = new BaseMap();
            map.forEach((k, v) -> item.set(String.valueOf(k), v));
            item.set("stdSe", requireStdSe(item.get("stdSe")));
            if (trim(item.get("srcId")).isEmpty()) {
                throw new IllegalArgumentException("원본 ID 가 없는 행이 있습니다.");
            }
            item.set("toBeNm", trim(item.get("toBeNm")));
            item.set("toBeAbbr", trim(item.get("toBeAbbr")).toUpperCase());
            items.add(item);
        }
        return items;
    }

    private String requireSrcSe(BaseMap body) {
        String srcSe = trim(body.get("srcSe"));
        if (!SRC_SE.contains(srcSe)) {
            throw new IllegalArgumentException("원본 출처를 선택해 주세요.");
        }
        return srcSe;
    }

    private String requireStdSe(Object value) {
        String stdSe = trim(value);
        if (!STD_SE_ORDER.contains(stdSe)) {
            throw new IllegalArgumentException("가져올 대상(단어 · 용어 · 도메인)이 올바르지 않습니다.");
        }
        return stdSe;
    }

    private static String trim(Object value) {
        return value == null ? "" : value.toString().trim();
    }
}

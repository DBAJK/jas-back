package jas.jasback.domain.std.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.std.dao.StdHistDao;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 표준 변경 이력 (조회 전용)
 *   - 변경 이력 : 확정 영역(T_JS_STD_*) 의 차수 행 하나가 변경 1건. 유형은 매퍼(StdHistDao.xml) 에서 정한다
 *   - 변경 상세 : 직전 차수와 값 비교 · 영향 받는 용어 · 근거 문서(채팅 신청 또는 가져오기)
 *   - 처리 이력 : 채팅 신청 중 승인 · 부분승인 · 반려로 끝난 것. 처리일 기준 5년 보관분만 보인다
 */
@Service
@RequiredArgsConstructor
public class StdHistService {
    private static final Pattern HIST_NO = Pattern.compile("^HIS-([WTD])-(.+)-(\\d+)$");
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final List<String> STD_SE = List.of("WORD", "TERM", "DOMAIN");
    private static final List<String> CHG_TY = List.of("NEW", "RENAME", "ATTR", "MERGE", "DISUSE");
    private static final List<String> PRCS_STTS = List.of("APPROVED", "PARTIAL", "REJECTED");

    private static final Map<String, String> CHG_TY_NM = Map.of(
            "NEW", "신규", "RENAME", "명칭 변경", "ATTR", "속성 변경", "MERGE", "통합", "DISUSE", "폐기");
    private static final Map<String, String> STTS_NM = Map.of("USE", "사용", "DEPRECATED", "폐기예정", "DISUSE", "폐기");
    private static final Map<String, String> PRCS_NM = Map.of("APPROVED", "승인", "PARTIAL", "부분승인", "REJECTED", "반려");

    // 비교할 항목 (컬럼 → 화면 이름). 순서대로 보여준다
    private static final Map<String, Map<String, String>> COMPARE_FIELDS = Map.of(
            "WORD", linked("wordNm", "단어명", "engNm", "영문명", "engAbbrNm", "영문약어", "wordSe", "형태",
                    "frmWordYn", "형식단어", "wordDc", "설명", "sttsCd", "상태", "rplcWordId", "대체 단어"),
            "TERM", linked("termNm", "용어명", "engAbbrNm", "영문약어 (컬럼명)", "dmnId", "도메인", "cmpsWordNm", "구성 단어",
                    "termDc", "설명", "prvcYn", "개인정보", "encptYn", "암호화", "alwncVl", "허용값", "sttsCd", "상태"),
            "DOMAIN", linked("dmnNm", "도메인명", "dmnAbbr", "분류어", "dataType", "데이터 타입", "dataLen", "길이",
                    "dataScale", "소수점", "dmnGroupNm", "도메인 그룹", "unitNm", "단위", "alwncVl", "허용값",
                    "prvcYn", "개인정보", "encptYn", "암호화", "dmnDc", "설명", "sttsCd", "상태"));

    private final StdHistDao stdHistDao;

    /* ═══════════════ 변경 이력 조회 ═══════════════ */

    public List<BaseMap> getHistList(Map<String, ?> body, Integer projectId) {
        return stdHistDao.getHistList(histParam(body, projectId));
    }

    public byte[] excel(Map<String, ?> body, Integer projectId) {
        List<List<String>> rows = new ArrayList<>();
        for (BaseMap h : getHistList(body, projectId)) {
            rows.add(List.of(
                    str(h.get("histNo")), str(h.get("stdSeNm")), str(h.get("stdId")), str(h.get("stdNm")),
                    str(h.get("stdAbbr")), CHG_TY_NM.getOrDefault(str(h.get("chgTy")), str(h.get("chgTy"))),
                    str(h.get("stdOrdr")), str(h.get("chgrNm")), str(h.get("aplcnDt")), str(h.get("chgRsn"))));
        }
        return xlsx("변경 이력",
                List.of("이력번호", "대상 구분", "대상 ID", "대상명", "약어", "변경 유형", "차수", "변경자", "변경일시", "변경 사유"),
                List.of(18, 18, 18, 18, 18, 18, 18, 18, 18, 40), rows);
    }

    private BaseMap histParam(Map<String, ?> body, Integer projectId) {
        String stdSe = str(body.get("stdSe"));
        String chgTy = str(body.get("chgTy"));
        if (!stdSe.isEmpty() && !STD_SE.contains(stdSe)) throw new IllegalArgumentException("대상 구분이 올바르지 않습니다.");
        if (!chgTy.isEmpty() && !CHG_TY.contains(chgTy)) throw new IllegalArgumentException("변경 유형이 올바르지 않습니다.");
        return new BaseMap()
                .set("projectId", projectId)
                .set("stdSe", stdSe)
                .set("chgTy", chgTy)
                .set("fromDt", date(body.get("fromDt")))
                .set("toDt", date(body.get("toDt")))
                .set("keyword", str(body.get("keyword")));
    }

    /* ═══════════════ 변경 상세 ═══════════════ */

    public BaseMap getHistDetail(String histNo, Integer projectId) {
        Matcher m = HIST_NO.matcher(str(histNo).toUpperCase());
        if (!m.matches()) {
            throw new IllegalArgumentException("이력번호 형식이 올바르지 않습니다. (예: HIS-W-W0114-2)");
        }
        String stdSe = switch (m.group(1)) {
            case "W" -> "WORD";
            case "T" -> "TERM";
            default -> "DOMAIN";
        };
        // ID 는 대소문자를 그대로 둔다 (원본 입력에서 다시 자른다)
        String raw = str(histNo);
        String stdId = raw.substring(6, raw.lastIndexOf('-'));
        int stdOrdr = Integer.parseInt(m.group(3));

        BaseMap param = new BaseMap()
                .set("projectId", projectId)
                .set("stdSe", stdSe)
                .set("stdId", stdId)
                .set("stdOrdr", stdOrdr);
        BaseMap hist = stdHistDao.getHist(param);
        if (hist == null) {
            throw new IllegalArgumentException("이 프로젝트에서 이력번호 " + raw + " 을(를) 찾을 수 없습니다.");
        }

        // 직전 차수 · 이 차수
        String tableNm = switch (stdSe) {
            case "WORD" -> "T_JS_STD_WORD";
            case "TERM" -> "T_JS_STD_TERM";
            default -> "T_JS_STD_DOMAIN";
        };
        String idCol = switch (stdSe) {
            case "WORD" -> "WORD_ID";
            case "TERM" -> "TERM_ID";
            default -> "DMN_ID";
        };
        List<BaseMap> versions = stdHistDao.getStdVersionList(new BaseMap(param).set("tableNm", tableNm).set("idCol", idCol));
        BaseMap after = versions.stream().filter(v -> str(v.get("stdOrdr")).equals(String.valueOf(stdOrdr))).findFirst().orElse(new BaseMap());
        BaseMap before = versions.stream().filter(v -> !str(v.get("stdOrdr")).equals(String.valueOf(stdOrdr))).findFirst().orElse(null);

        List<BaseMap> compare = new ArrayList<>();
        COMPARE_FIELDS.get(stdSe).forEach((field, label) -> {
            String beforeVl = before == null ? "" : display(field, before.get(field));
            String afterVl = display(field, after.get(field));
            compare.add(new BaseMap()
                    .set("field", field)
                    .set("itemNm", label)
                    .set("beforeVl", beforeVl)
                    .set("afterVl", afterVl)
                    .set("chgYn", before != null && !beforeVl.equals(afterVl) ? "Y" : "N"));
        });

        // 영향 받는 용어 : 단어는 바뀌기 전 · 후 약어 모두로 찾는다. 용어 자신은 다른 용어에 영향이 없다
        List<BaseMap> impact = List.of();
        if (!"TERM".equals(stdSe)) {
            Set<String> abbrs = new LinkedHashSet<>();
            if (before != null) abbrs.add(str(before.get("engAbbrNm")).toUpperCase());
            abbrs.add(str(after.get("engAbbrNm")).toUpperCase());
            abbrs.remove("");
            if ("DOMAIN".equals(stdSe) || !abbrs.isEmpty()) {
                impact = stdHistDao.getImpactTermList(new BaseMap(param).set("abbrList", String.join(",", abbrs)));
            }
        }

        // 근거 문서
        BaseMap doc = new BaseMap();
        if (hist.get("reqSn") != null) {
            BaseMap req = stdHistDao.getReq(new BaseMap().set("projectId", projectId).set("reqSn", hist.get("reqSn")));
            if (req != null) {
                doc.set("docSe", "REQ").set("req", req)
                        .set("items", stdHistDao.getReqItemList(new BaseMap().set("reqSn", hist.get("reqSn"))));
            }
        } else if (hist.get("importSn") != null) {
            BaseMap imp = stdHistDao.getImport(new BaseMap().set("projectId", projectId).set("importSn", hist.get("importSn")));
            if (imp != null) doc.set("docSe", "IMPORT").set("import", imp);
        }

        return new BaseMap()
                .set("hist", hist)
                .set("compare", compare)
                .set("impact", impact)
                .set("doc", doc);
    }

    /* ═══════════════ 처리 이력 ═══════════════ */

    public List<BaseMap> getPrcsList(Map<String, ?> body, Integer projectId) {
        String sttsCd = str(body.get("sttsCd"));
        if (!sttsCd.isEmpty() && !PRCS_STTS.contains(sttsCd)) throw new IllegalArgumentException("처리 결과가 올바르지 않습니다.");
        return stdHistDao.getPrcsList(new BaseMap()
                .set("projectId", projectId)
                .set("sttsCd", sttsCd)
                .set("fromDt", date(body.get("fromDt")))
                .set("toDt", date(body.get("toDt")))
                .set("keyword", str(body.get("keyword"))));
    }

    /** 처리 이력 엑셀 : 화면과 같은 조건 (처리 결과 · 처리 기간 · 검색어) */
    public byte[] prcsExcel(Map<String, ?> body, Integer projectId) {
        List<List<String>> rows = new ArrayList<>();
        for (BaseMap r : getPrcsList(body, projectId)) {
            String reqNo = str(r.get("reqNo"));
            rows.add(List.of(
                    reqNo.isEmpty() ? "#" + str(r.get("reqSn")) : reqNo, str(r.get("reqCn")), str(r.get("reqUserNm")),
                    str(r.get("itemCnt")), str(r.get("aprvCnt")), str(r.get("rjctCnt")),
                    PRCS_NM.getOrDefault(str(r.get("sttsCd")), str(r.get("sttsCd"))), str(r.get("rjctRsn")),
                    str(r.get("aprvrNm")), str(r.get("submitDt")), str(r.get("prcsDt")), str(r.get("keepEndDt"))));
        }
        return xlsx("처리 이력",
                List.of("신청번호", "신청 내용", "신청자", "항목 수", "승인", "반려", "처리 결과", "반려 사유",
                        "처리자", "신청일시", "처리일시", "보관 만료일"),
                List.of(18, 40, 14, 10, 8, 8, 12, 30, 14, 18, 18, 14), rows);
    }

    public BaseMap getPrcsDetail(Long reqSn, Integer projectId) {
        BaseMap req = stdHistDao.getReq(new BaseMap().set("projectId", projectId).set("reqSn", reqSn));
        if (req == null) {
            throw new IllegalArgumentException("이 프로젝트의 신청을 찾을 수 없습니다.");
        }
        return new BaseMap()
                .set("req", req)
                .set("items", stdHistDao.getReqItemList(new BaseMap().set("reqSn", reqSn)));
    }

    /* ═══════════════ 공통 ═══════════════ */

    /** 머리글(굵게) + 행으로 .xlsx 를 만든다. widths 는 열 너비(글자 수) */
    private static byte[] xlsx(String sheetNm, List<String> columns, List<Integer> widths, List<List<String>> rows) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(sheetNm);
            CellStyle headStyle = workbook.createCellStyle();
            Font bold = workbook.createFont();
            bold.setBold(true);
            headStyle.setFont(bold);

            Row head = sheet.createRow(0);
            for (int i = 0; i < columns.size(); i++) {
                Cell cell = head.createCell(i);
                cell.setCellValue(columns.get(i));
                cell.setCellStyle(headStyle);
                sheet.setColumnWidth(i, widths.get(i) * 256);
            }
            for (int r = 0; r < rows.size(); r++) {
                Row row = sheet.createRow(r + 1);
                List<String> values = rows.get(r);
                for (int i = 0; i < values.size(); i++) {
                    row.createCell(i).setCellValue(values.get(i));
                }
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("엑셀 파일을 만들지 못했습니다.");
        }
    }

    private static String display(String field, Object value) {
        String v = str(value);
        if ("sttsCd".equals(field)) return STTS_NM.getOrDefault(v, v);
        if (field.endsWith("Yn")) return "Y".equals(v) ? "예" : ("N".equals(v) ? "아니오" : v);
        return v;
    }

    private static String date(Object value) {
        String v = str(value);
        if (v.isEmpty()) return "";
        if (!DATE.matcher(v).matches()) throw new IllegalArgumentException("기간은 YYYY-MM-DD 형식으로 입력해 주세요.");
        return v;
    }

    private static Map<String, String> linked(String... kv) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) map.put(kv[i], kv[i + 1]);
        return map;
    }

    private static String str(Object value) {
        return value == null ? "" : value.toString().trim();
    }
}

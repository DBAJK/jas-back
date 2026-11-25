package jas.jasback.domain.erd.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.erd.dao.ErdDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ERD 와 표준사전(T_JS_STD_*) 연동 (화면 js/erd/standard.js 와 같은 규칙)
 *
 * - 표준에 맞는 컬럼 : 물리명이 프로젝트 표준용어의 영문약어명(ENG_ABBR_NM, 대소문자 무시)과 같고,
 *   타입 · 길이가 그 용어의 도메인과 같은 컬럼. 도메인 타입이 없는 용어와 FK 컬럼(부모 키를 따라간다)은 이름만 본다.
 * - 표준에 맞지 않는 컬럼(이름이 없거나 타입 · 길이가 다름)은 브랜치에는 저장할 수 있지만 main 에는 들어갈 수 없다
 *   (main 에 직접 저장 · 브랜치를 main 에 머지 · fast-forward).
 * - 기준은 저장해 둔 표시가 아니라 그때그때의 표준사전이다. 표준이 바뀌면 판정도 따라 바뀐다.
 * - 프로젝트에 표준용어가 하나도 없으면 비교할 기준이 없으므로 검사하지 않는다 (enforced = false).
 */
@Service
@RequiredArgsConstructor
public class ErdStandardService {
    private static final int SHOW_MAX = 10;   // 오류 메시지에 보여 줄 컬럼 수

    // 같은 타입의 다른 이름
    private static final Map<String, String> TYPE_ALIAS = Map.of(
            "INT", "INTEGER", "INT4", "INTEGER", "INT8", "BIGINT", "SERIAL", "INTEGER", "BIGSERIAL", "BIGINT",
            "BOOL", "BOOLEAN", "CHARACTER", "CHAR", "CHARACTER VARYING", "VARCHAR", "DECIMAL", "NUMERIC");

    // 길이가 의미 없는 타입 : 길이 칸에 값이 남아 있어도 비교하지 않는다 (DDL 에도 붙지 않는다)
    private static final Set<String> NO_LENGTH = Set.of(
            "BIGINT", "INTEGER", "SMALLINT", "TINYINT", "MEDIUMINT", "BOOLEAN", "TEXT", "MEDIUMTEXT", "LONGTEXT",
            "DATE", "UUID", "JSON", "JSONB", "BYTEA", "BLOB", "REAL", "DOUBLE PRECISION", "DOUBLE", "YEAR");

    private static final Pattern PAREN = Pattern.compile("\\(([^)]*)\\)");

    private final ErdDao erdDao;

    // 타입과 길이 (VARCHAR + 100, NUMERIC + 15,2)
    private record Type(String base, String length) {
        String label() {
            return length.isEmpty() ? base : base + "(" + length + ")";
        }
    }

    // 화면용 : { enforced, terms:[{ termId, termNm, engAbbrNm, sttsCd, prvcYn, encptYn, dmnId, dmnNm, dataType, dataLen, dataScale }] }
    public BaseMap getStandard(BaseMap body) {
        List<BaseMap> terms = erdDao.selectStdTermList(body);
        return new BaseMap().set("enforced", !terms.isEmpty()).set("terms", terms);
    }

    /**
     * 표준에 맞지 않는 컬럼 목록 [{ tableNm, columnNm, reason, expected, actual }]. 표준이 없는 프로젝트는 빈 목록.
     *   reason : "NAME" 표준에 없는 컬럼 / "TYPE" 타입 · 길이가 도메인과 다름 (expected = 표준, actual = 지금)
     * tables = 스냅샷 / 저장 요청의 테이블 목록 (각 테이블 안에 columns)
     */
    public List<BaseMap> findViolations(String projectId, List<Map<String, Object>> tables) {
        List<BaseMap> terms = erdDao.selectStdTermList(new BaseMap().set("projectId", projectId));
        List<BaseMap> violations = new ArrayList<>();
        if (terms.isEmpty()) {
            return violations;
        }

        Map<String, BaseMap> byName = new HashMap<>();
        terms.forEach((term) -> byName.putIfAbsent(key(term.get("engAbbrNm")), term));

        for (Map<String, Object> table : tables) {
            if (!(table.get("columns") instanceof List<?> columns)) continue;
            for (Object value : columns) {
                if (!(value instanceof Map<?, ?> column)) continue;
                String name = key(column.get("columnNm"));
                if (name.isEmpty()) continue;

                BaseMap term = byName.get(name);
                if (term == null) {
                    violations.add(violation(table, column, "NAME"));
                    continue;
                }
                Type want = domainType(term);
                if (want == null || "Y".equals(column.get("fkYn"))) continue;
                Type have = type(column.get("dataType"), column.get("dataLen"));
                if (!want.equals(have)) {
                    violations.add(violation(table, column, "TYPE").set("expected", want.label()).set("actual", have.label()));
                }
            }
        }
        return violations;
    }

    // main 에 넣을 내용이면 표준에 맞지 않는 컬럼이 없어야 한다. 있으면 예외 (action = "저장" / "합칠" ...)
    public void requireCompliant(String projectId, List<Map<String, Object>> tables, String action) {
        List<BaseMap> violations = findViolations(projectId, tables);
        if (!violations.isEmpty()) {
            throw new IllegalStateException(message(violations, action));
        }
    }

    public String message(List<BaseMap> violations, String action) {
        StringBuilder text = new StringBuilder("표준에 맞지 않는 컬럼이 ")
                .append(violations.size()).append("개 있어 main 에 ").append(action).append("할 수 없습니다.")
                .append("\n브랜치에서 표준에 맞게 고치거나 표준사전에 반영한 뒤 다시 시도해 주세요.");
        violations.stream().limit(SHOW_MAX).forEach((v) -> {
            text.append("\n- ").append(v.get("tableNm")).append('.').append(v.get("columnNm"));
            if ("TYPE".equals(v.get("reason"))) {
                text.append(" : 타입이 다름 (표준 ").append(v.get("expected")).append(", 현재 ").append(v.get("actual")).append(')');
            } else {
                text.append(" : 표준에 없는 컬럼");
            }
        });
        if (violations.size() > SHOW_MAX) {
            text.append("\n… 외 ").append(violations.size() - SHOW_MAX).append("개");
        }
        return text.toString();
    }

    private BaseMap violation(Map<String, Object> table, Map<?, ?> column, String reason) {
        return new BaseMap()
                .set("tableNm", String.valueOf(table.get("tableNm")))
                .set("columnNm", String.valueOf(column.get("columnNm")).trim())
                .set("reason", reason);
    }

    // 용어의 도메인이 정한 타입. 도메인 타입이 없으면 null
    private Type domainType(BaseMap term) {
        String dataType = key(term.get("dataType"));
        if (dataType.isEmpty()) {
            return null;
        }
        String length = key(term.get("dataLen"));
        if (!length.isEmpty()) {
            String scale = key(term.get("dataScale"));
            if (!scale.isEmpty()) length = length + "," + scale;
        } else {
            Matcher paren = PAREN.matcher(dataType);
            if (paren.find()) length = paren.group(1);
        }
        return type(dataType, length);
    }

    // 비교할 수 있는 모양으로 : 타입 별칭을 하나로, 길이의 공백과 ",0" 은 없앤다. 길이가 없는 타입은 길이를 비운다
    private Type type(Object dataType, Object dataLen) {
        String base = key(dataType).replaceAll("\\(.*$", "").trim();
        base = TYPE_ALIAS.getOrDefault(base, base);
        String length = NO_LENGTH.contains(base) ? "" : key(dataLen).replaceAll("\\s+", "").replaceAll(",0$", "");
        return new Type(base, length);
    }

    private String key(Object value) {
        return value == null ? "" : value.toString().trim().toUpperCase();
    }
}

package jas.jasback.domain.erd.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.erd.dao.ErdDao;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** ERD 컬럼의 표준 여부 판단 (DB 없이 : DAO 는 가짜) */
class ErdStandardServiceTest {

    private ErdStandardService serviceWith(List<BaseMap> terms) {
        ErdDao dao = mock(ErdDao.class);
        when(dao.selectStdTermList(any())).thenReturn(terms);
        return new ErdStandardService(dao);
    }

    private BaseMap term(String abbr) {
        return new BaseMap().set("termId", "T").set("engAbbrNm", abbr);
    }

    private Map<String, Object> table(String name, String... columns) {
        List<Map<String, Object>> cols = new java.util.ArrayList<>();
        for (String c : columns) cols.add(new BaseMap().set("columnNm", c));
        return new BaseMap().set("tableNm", name).set("columns", cols);
    }

    @Test
    void 표준에_없는_컬럼만_찾는다_대소문자는_무시한다() {
        ErdStandardService service = serviceWith(List.of(term("CUST_NM"), term("ORD_DT")));

        List<BaseMap> violations = service.findViolations("1", List.of(
                table("t_cust", "cust_nm", "memo_tx"),     // memo_tx 는 표준 외
                table("t_ord", "ORD_DT", " ord_dt ", "etc")));  // 공백은 무시, etc 는 표준 외

        assertEquals(2, violations.size());
        assertEquals("t_cust", violations.get(0).get("tableNm"));
        assertEquals("memo_tx", violations.get(0).get("columnNm"));
        assertEquals("etc", violations.get(1).get("columnNm"));
    }

    @Test
    void 표준이_하나도_없는_프로젝트는_검사하지_않는다() {
        ErdStandardService service = serviceWith(List.of());

        assertTrue(service.findViolations("1", List.of(table("t", "anything"))).isEmpty());
        service.requireCompliant("1", List.of(table("t", "anything")), "저장");   // 예외 없음
        assertFalse((Boolean) service.getStandard(new BaseMap().set("projectId", "1")).get("enforced"));
    }

    @Test
    void 이름이_비어_있는_컬럼은_표준_외로_세지_않는다() {
        ErdStandardService service = serviceWith(List.of(term("CUST_NM")));
        assertTrue(service.findViolations("1", List.of(table("t", "", "  "))).isEmpty());
    }

    @Test
    void 표준_외_컬럼이_있으면_저장을_막고_목록을_알려준다() {
        ErdStandardService service = serviceWith(List.of(term("CUST_NM")));

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> service.requireCompliant("1", List.of(table("t_a", "cust_nm", "bad_one", "bad_two")), "저장"));

        assertTrue(e.getMessage().contains("2개"));
        assertTrue(e.getMessage().contains("main 에 저장"));
        assertTrue(e.getMessage().contains("t_a.bad_one"));
        assertTrue(e.getMessage().contains("t_a.bad_two"));
    }

    @Test
    void 목록이_길면_일부만_보여주고_나머지_개수를_적는다() {
        ErdStandardService service = serviceWith(List.of(term("CUST_NM")));
        String[] bad = new String[13];
        for (int i = 0; i < bad.length; i++) bad[i] = "bad_" + i;

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> service.requireCompliant("1", List.of(table("t", bad)), "합칠"));

        assertTrue(e.getMessage().contains("13개"));
        assertTrue(e.getMessage().contains("외 3개"));
        assertFalse(e.getMessage().contains("t.bad_12"));
    }

    private BaseMap typedTerm(String abbr, String dataType, Integer len, Integer scale) {
        return term(abbr).set("dataType", dataType).set("dataLen", len).set("dataScale", scale);
    }

    private Map<String, Object> column(String name, String dataType, String len, String fkYn) {
        return new BaseMap().set("columnNm", name).set("dataType", dataType).set("dataLen", len).set("fkYn", fkYn);
    }

    @SafeVarargs
    private List<BaseMap> check(List<BaseMap> terms, Map<String, Object>... columns) {
        return serviceWith(terms).findViolations("1", List.of(new BaseMap().set("tableNm", "t").set("columns", List.of(columns))));
    }

    @Test
    void 이름이_표준이어도_타입이나_길이가_도메인과_다르면_걸린다() {
        List<BaseMap> terms = List.of(typedTerm("CUST_NM", "VARCHAR(100)", 100, null), typedTerm("AMT", "NUMERIC(15,2)", 15, 2));

        List<BaseMap> violations = check(terms,
                column("cust_nm", "VARCHAR", "50", "N"),    // 길이가 다름
                column("cust_nm", "CHAR", "100", "N"),      // 타입이 다름
                column("amt", "NUMERIC", "15", "N"),        // 소수 자리가 다름
                column("cust_nm", "varchar", " 100 ", "N"), // 같음
                column("amt", "DECIMAL", "15, 2", "N"));    // 같음 (별칭 · 공백)

        assertEquals(3, violations.size());
        assertEquals("TYPE", violations.get(0).get("reason"));
        assertEquals("VARCHAR(100)", violations.get(0).get("expected"));
        assertEquals("VARCHAR(50)", violations.get(0).get("actual"));
        assertEquals("NUMERIC(15,2)", violations.get(2).get("expected"));
    }

    @Test
    void 길이가_없는_타입은_길이를_보지_않고_소수_0은_없는_것과_같다() {
        List<BaseMap> terms = List.of(
                typedTerm("USER_ID", "BIGINT", null, null),
                typedTerm("SEQ_NO", "INTEGER", null, null),
                typedTerm("AMT", "NUMERIC(15)", 15, 0),
                typedTerm("REG_DTTM", "TIMESTAMP", null, null),
                term("FREE"));                                  // 도메인 타입이 없는 용어

        assertTrue(check(terms,
                column("user_id", "BIGINT", "200", "N"),
                column("user_id", "BIGSERIAL", "", "N"),
                column("seq_no", "INT", "11", "N"),
                column("amt", "NUMERIC", "15", "N"),
                column("reg_dttm", "TIMESTAMP", "", "N"),
                column("free", "ANYTHING", "7", "N")).isEmpty());
    }

    @Test
    void FK_컬럼의_타입은_보지_않지만_이름은_본다() {
        List<BaseMap> terms = List.of(typedTerm("CUST_ID", "VARCHAR(50)", 50, null));

        List<BaseMap> violations = check(terms, column("cust_id", "BIGINT", "", "Y"), column("nope_id", "BIGINT", "", "Y"));

        assertEquals(1, violations.size());
        assertEquals("NAME", violations.get(0).get("reason"));
    }

    @Test
    void 메시지에_이유를_적는다() {
        ErdStandardService service = serviceWith(List.of(typedTerm("CUST_NM", "VARCHAR(100)", 100, null)));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> service.requireCompliant("1",
                List.of(new BaseMap().set("tableNm", "t").set("columns", List.of(column("cust_nm", "VARCHAR", "50", "N"), column("x", "TEXT", "", "N")))), "저장"));

        assertTrue(e.getMessage().startsWith("표준에 맞지 않는 컬럼이 2개"));
        assertTrue(e.getMessage().contains("t.cust_nm : 타입이 다름 (표준 VARCHAR(100), 현재 VARCHAR(50))"));
        assertTrue(e.getMessage().contains("t.x : 표준에 없는 컬럼"));
    }
}

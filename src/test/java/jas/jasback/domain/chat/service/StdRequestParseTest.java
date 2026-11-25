package jas.jasback.domain.chat.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/**
 * 표준 신청 요청 해석 (DB 없이 실행)
 */
class StdRequestParseTest {

    @Test
    void 명령_약어와_한글명() {
        assertArrayEquals(new String[]{"등록일시", "REG_DTTM"}, StdRequestService.parseRequest("/신청 REG_DTTM 등록일시"));
        assertArrayEquals(new String[]{"등록일시", "REG_DTTM"}, StdRequestService.parseRequest("/신청 등록일시 reg_dttm"));
    }

    @Test
    void 명령_한글명만() {
        assertArrayEquals(new String[]{"고객등록일시", null}, StdRequestService.parseRequest("/신청 고객 등록일시"));
        assertArrayEquals(new String[]{"", null}, StdRequestService.parseRequest("/신청"));
    }

    @Test
    void 자연어() {
        assertArrayEquals(new String[]{"고객등록일시", null},
                StdRequestService.parseRequest("고객 등록일시 컬럼이 필요해요. 단어·용어·도메인까지 한 번에 신청해 주세요."));
        assertArrayEquals(new String[]{"고객등록일시", null},
                StdRequestService.parseRequest("고객 관리 화면에 쓸 고객등록일시 컬럼 추가 부탁드려요"));
        assertArrayEquals(new String[]{"탈퇴여부", "WDRW_YN"},
                StdRequestService.parseRequest("WDRW_YN 탈퇴여부 항목 신청합니다"));
        assertArrayEquals(new String[]{"주문총금액", null}, StdRequestService.parseRequest("주문총금액"));
    }

    @Test
    void 조사() {
        org.junit.jupiter.api.Assertions.assertEquals("고객등급은", ChatService.topic("고객등급"));
        org.junit.jupiter.api.Assertions.assertEquals("회원정보는", ChatService.topic("회원정보"));
        org.junit.jupiter.api.Assertions.assertEquals("CUST은(는)", ChatService.topic("CUST"));
    }

    @Test
    void 유형_도메인() {
        StdRequestService.ParsedRequest p = StdRequestService.parse("/신청 도메인 날짜");
        org.junit.jupiter.api.Assertions.assertEquals("DOMAIN", p.type());
        org.junit.jupiter.api.Assertions.assertEquals("날짜", p.koName());
        org.junit.jupiter.api.Assertions.assertNull(p.abbrHint());

        p = StdRequestService.parse("/신청 도메인 날짜 DATE VARCHAR(8)");
        org.junit.jupiter.api.Assertions.assertEquals("DATE", p.abbrHint());
        org.junit.jupiter.api.Assertions.assertEquals("VARCHAR(8)", p.dataType());

        p = StdRequestService.parse("/신청 도메인 금액 numeric(15,2)");
        org.junit.jupiter.api.Assertions.assertNull(p.abbrHint());
        org.junit.jupiter.api.Assertions.assertEquals("NUMERIC(15,2)", p.dataType());

        p = StdRequestService.parse("날짜 도메인 신청해 주세요");
        org.junit.jupiter.api.Assertions.assertEquals("DOMAIN", p.type());
        org.junit.jupiter.api.Assertions.assertEquals("날짜", p.koName());
    }

    @Test
    void 유형_코드() {
        StdRequestService.ParsedRequest p = StdRequestService.parse("/신청 코드 성별코드 M:남자, F:여자");
        org.junit.jupiter.api.Assertions.assertEquals("CODE", p.type());
        org.junit.jupiter.api.Assertions.assertEquals("성별코드", p.koName());
        org.junit.jupiter.api.Assertions.assertEquals(2, p.codes().size());
        assertArrayEquals(new String[]{"M", "남자"}, p.codes().get(0));
        assertArrayEquals(new String[]{"F", "여자"}, p.codes().get(1));

        p = StdRequestService.parse("/신청 코드 회원 상태코드 01=정상 02=휴면 계정 03=탈퇴");
        org.junit.jupiter.api.Assertions.assertEquals("회원상태코드", p.koName());
        assertArrayEquals(new String[]{"02", "휴면 계정"}, p.codes().get(1));
        assertArrayEquals(new String[]{"03", "탈퇴"}, p.codes().get(2));

        p = StdRequestService.parse("/신청 코드 성별코드");
        org.junit.jupiter.api.Assertions.assertTrue(p.codes().isEmpty());
    }

    @Test
    void 유형_단어_용어() {
        org.junit.jupiter.api.Assertions.assertEquals("WORD", StdRequestService.parse("/신청 단어 탈퇴").type());
        org.junit.jupiter.api.Assertions.assertEquals("TERM", StdRequestService.parse("/신청 용어 성명").type());
        org.junit.jupiter.api.Assertions.assertEquals("AUTO", StdRequestService.parse("/신청 코드명").type());
    }

    @Test
    void 해석_불가() {
        assertArrayEquals(new String[]{"", null}, StdRequestService.parseRequest("이거 어떻게 하는 건가요? 알려주시면 감사하겠습니다"));
    }
}

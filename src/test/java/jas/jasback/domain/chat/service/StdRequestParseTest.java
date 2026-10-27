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
    void 해석_불가() {
        assertArrayEquals(new String[]{"", null}, StdRequestService.parseRequest("이거 어떻게 하는 건가요? 알려주시면 감사하겠습니다"));
    }
}

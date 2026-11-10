package jas.jasback.domain.chat.service;

import jas.jasback.com.BaseMap;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 신청 한글명 분해 : 자체 표준 → 공통 표준 → 신규 단어 (DB 없이 실행)
 * 단어 목록은 매퍼와 같이 긴 단어 우선으로 정렬해 둔다.
 */
class StdRequestSplitTest {

    private static BaseMap jas(String wordNm, String abbr) {
        return new BaseMap().set("wordNm", wordNm).set("engAbbrNm", abbr).set("engNm", wordNm);
    }

    private static BaseMap common(String wordNm, String abbr, String srcSe) {
        return jas(wordNm, abbr).set("srcSe", srcSe).set("wordDc", wordNm + " 설명");
    }

    private static String describe(List<StdRequestService.Segment> segments) {
        StringBuilder result = new StringBuilder();
        for (StdRequestService.Segment s : segments) {
            String kind = s.existing ? "자체" : s.srcSe != null ? s.srcSe : "신규";
            result.append(result.isEmpty() ? "" : " + ").append(s.koNm).append('(').append(kind).append(')');
        }
        return result.toString();
    }

    @Test
    void 자체_표준에_없는_부분은_공통_표준으로_나눈다() {
        List<StdRequestService.Segment> segments = StdRequestService.splitByWords("고객측정일자",
                List.of(jas("고객", "cust")),
                () -> List.of(common("측정", "MSRM", "MCEE"), common("일자", "DT", "MOIS")));

        assertEquals("고객(자체) + 측정(MCEE) + 일자(MOIS)", describe(segments));
        assertEquals("CUST", segments.get(0).abbr);
        assertEquals("MSRM", segments.get(1).abbr);
        assertEquals("측정 설명", segments.get(1).wordDc);
    }

    @Test
    void 어디에도_없는_부분만_신규_단어로_남는다() {
        List<StdRequestService.Segment> segments = StdRequestService.splitByWords("고객탈퇴일자",
                List.of(jas("고객", "CUST")),
                () -> List.of(common("일자", "DT", "MOIS")));

        assertEquals("고객(자체) + 탈퇴(신규) + 일자(MOIS)", describe(segments));
        StdRequestService.Segment unknown = segments.get(1);
        assertFalse(unknown.existing);
        assertNull(unknown.srcSe);
        assertEquals("", unknown.abbr);
    }

    @Test
    void 자체_표준을_공통_표준보다_먼저_쓴다() {
        // 공통 표준에 더 긴 '측정망' 이 있어도 이 프로젝트에 등록된 '측정' 으로 먼저 나눈다
        List<StdRequestService.Segment> segments = StdRequestService.splitByWords("측정망",
                List.of(jas("측정", "MSR")),
                () -> List.of(common("측정망", "MSRNW", "MCEE"), common("측정", "MSRM", "MCEE")));

        assertEquals("측정(자체) + 망(신규)", describe(segments));
        assertEquals("MSR", segments.get(0).abbr);
    }

    @Test
    void 공통_표준도_긴_단어를_우선한다() {
        List<StdRequestService.Segment> segments = StdRequestService.splitByWords("수질측정망",
                List.of(),
                () -> List.of(common("수질측정망", "WQMNW", "MCEE"), common("수질", "WQ", "MCEE"), common("측정", "MSRM", "MCEE")));

        assertEquals("수질측정망(MCEE)", describe(segments));
    }

    @Test
    void 자체_표준만으로_나뉘면_공통_표준을_조회하지_않는다() {
        AtomicInteger calls = new AtomicInteger();
        Supplier<List<BaseMap>> commonWords = () -> {
            calls.incrementAndGet();
            return List.of(common("번호", "NUM", "MOIS"));
        };

        List<StdRequestService.Segment> segments = StdRequestService.splitByWords("고객번호",
                List.of(jas("고객", "CUST"), jas("번호", "NO")), commonWords);

        assertEquals("고객(자체) + 번호(자체)", describe(segments));
        assertEquals(0, calls.get());
    }

    @Test
    void 공통_표준은_한_번만_조회한다() {
        AtomicInteger calls = new AtomicInteger();
        Supplier<List<BaseMap>> commonWords = () -> {
            calls.incrementAndGet();
            return List.of(common("측정", "MSRM", "MCEE"), common("일자", "DT", "MOIS"));
        };

        List<StdRequestService.Segment> segments = StdRequestService.splitByWords("측정고객일자",
                List.of(jas("고객", "CUST")), commonWords);

        assertEquals("측정(MCEE) + 고객(자체) + 일자(MOIS)", describe(segments));
        assertEquals(1, calls.get());
        assertTrue(segments.get(1).existing);
    }
}

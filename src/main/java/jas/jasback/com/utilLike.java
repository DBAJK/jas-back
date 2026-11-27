package jas.jasback.com;

/**
 * LIKE 검색어 이스케이프 (보안 점검 L2).
 * 검색어의 % · _ · \ 를 글자 그대로 찾도록 \ 를 붙인다. PostgreSQL LIKE · ILIKE 의 기본 이스케이프 문자가 \ 라서 ESCAPE 절 없이 동작한다.
 * 매퍼에서는 <bind name="keywordLike" value="@jas.jasback.com.utilLike@escape(keyword)"/> 로 쓴다.
 */
public final class utilLike {
    private utilLike() {
    }

    /** null 이면 null, 그 밖에는 이스케이프한 문자열 */
    public static String escape(Object value) {
        if (value == null) {
            return null;
        }
        return value.toString().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}

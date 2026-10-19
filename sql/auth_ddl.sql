-- ─────────────────────────────────────────────────────────
-- T_AUTH : 권한 (권한관리 화면)
--   권한 마스터만 관리한다. 사용자·메뉴와의 매핑은 별도 테이블로 추후 추가.
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_AUTH (
    AUTH_ID    VARCHAR(50)  NOT NULL,
    AUTH_NM    VARCHAR(100) NOT NULL,
    AUTH_DC    VARCHAR(500),
    USE_YN     CHAR(1)      NOT NULL DEFAULT 'Y',
    CRT_DT     DATE         NOT NULL DEFAULT CURRENT_DATE,
    CREATR_ID  VARCHAR(50),
    MDFCN_DT   DATE         NOT NULL DEFAULT CURRENT_DATE,
    MDFR_ID    VARCHAR(50),
    CONSTRAINT PK_AUTH PRIMARY KEY (AUTH_ID),
    CONSTRAINT CK_AUTH_USE_YN CHECK (USE_YN IN ('Y', 'N'))
);

-- 기본 권한 예시 (필요하면 주석 해제)
-- INSERT INTO T_AUTH (AUTH_ID, AUTH_NM, AUTH_DC, CREATR_ID, MDFR_ID) VALUES
--     ('SYSTEM_ADMIN',   '시스템 관리자', '시스템 전체 관리', 'system', 'system'),
--     ('STANDARD_ADMIN', '표준 관리자',   '승인권자',         'system', 'system'),
--     ('DEVELOPER',      '개발자',        '신청자',           'system', 'system')
-- ON CONFLICT (AUTH_ID) DO NOTHING;

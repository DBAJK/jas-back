-- ─────────────────────────────────────────────────────────
-- T_CODE_DTL : 하위코드 (코드관리 상세 화면)
--   T_CODE(메인코드) 1 : N T_CODE_DTL(하위코드)
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_CODE_DTL (
    CODE_ID      VARCHAR(50)  NOT NULL,
    DTL_CODE_ID  VARCHAR(50)  NOT NULL,
    DTL_CODE_NM  VARCHAR(200) NOT NULL,
    DTL_CODE_DC  VARCHAR(500),
    SORT_ORD     INTEGER      NOT NULL DEFAULT 1,
    USE_YN       CHAR(1)      NOT NULL DEFAULT 'Y',
    CRT_DT       DATE         NOT NULL DEFAULT CURRENT_DATE,
    CREATR_ID    VARCHAR(50),
    MDFCN_DT     DATE         NOT NULL DEFAULT CURRENT_DATE,
    MDFR_ID      VARCHAR(50),
    CONSTRAINT PK_CODE_DTL PRIMARY KEY (CODE_ID, DTL_CODE_ID),
    -- 하위코드가 남아 있는 메인코드는 삭제되지 않는다 (하위코드를 먼저 삭제)
    CONSTRAINT FK_CODE_DTL_CODE FOREIGN KEY (CODE_ID) REFERENCES T_CODE (CODE_ID),
    CONSTRAINT CK_CODE_DTL_USE_YN CHECK (USE_YN IN ('Y', 'N'))
);

CREATE INDEX IF NOT EXISTS IX_CODE_DTL_ORD ON T_CODE_DTL (CODE_ID, SORT_ORD);

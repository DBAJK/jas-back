-- ─────────────────────────────────────────────────────────
-- T_MENU_AUTH : 권한별 메뉴 CRUD 권한 (메뉴권한관리 화면)
--   (AUTH_ID, MENU_ID) 한 건 = 그 권한이 그 메뉴에서 가진 등록(C)/조회(R)/수정(U)/삭제(D) 권한
--   행이 없으면 모든 권한 'N' 으로 본다. 권한(T_AUTH)이나 메뉴(T_MENU)가 삭제되면 함께 삭제.
--   ※ T_MENU.MENU_ID 의 타입/길이가 다르면 MENU_ID 컬럼 타입을 맞춰서 실행할 것
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_MENU_AUTH (
    AUTH_ID    VARCHAR(50) NOT NULL,
    MENU_ID    VARCHAR(50) NOT NULL,
    C_YN       CHAR(1)     NOT NULL DEFAULT 'N',
    R_YN       CHAR(1)     NOT NULL DEFAULT 'N',
    U_YN       CHAR(1)     NOT NULL DEFAULT 'N',
    D_YN       CHAR(1)     NOT NULL DEFAULT 'N',
    CRT_DT     DATE        NOT NULL DEFAULT CURRENT_DATE,
    CREATR_ID  VARCHAR(50),
    MDFCN_DT   DATE        NOT NULL DEFAULT CURRENT_DATE,
    MDFR_ID    VARCHAR(50),
    CONSTRAINT PK_MENU_AUTH PRIMARY KEY (AUTH_ID, MENU_ID),
    CONSTRAINT FK_MENU_AUTH_AUTH FOREIGN KEY (AUTH_ID) REFERENCES T_AUTH (AUTH_ID) ON DELETE CASCADE,
    CONSTRAINT FK_MENU_AUTH_MENU FOREIGN KEY (MENU_ID) REFERENCES T_MENU (MENU_ID) ON DELETE CASCADE,
    CONSTRAINT CK_MENU_AUTH_YN CHECK (C_YN IN ('Y','N') AND R_YN IN ('Y','N') AND U_YN IN ('Y','N') AND D_YN IN ('Y','N'))
);

CREATE INDEX IF NOT EXISTS IX_MENU_AUTH_MENU ON T_MENU_AUTH (MENU_ID);

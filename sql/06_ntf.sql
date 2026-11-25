-- ═════════════════════════════════════════════════════════
-- 06. 알림 (UID_DST_NTF_001) : 알림 · 알림 설정 테이블 (메뉴 없음, 헤더 종 버튼 팝업)
--   알림 유형 (NTF_TY)
--     APRV_REQ  승인 요청   : 신청 접수 · 승인 대기 리마인드 → 그 프로젝트의 표준관리자
--     APPROVED  승인 완료   : 승인 · 부분승인 → 신청자
--     REJECTED  반려        : 반려 → 신청자
--     STD_CHG   표준 변경   : 승인으로 표준사전에 반영 → 그 프로젝트 사용자 (처리자 · 신청자 제외)
--     VERIFY    검증 결과   : 채팅 /검증 완료 → 요청자
--   알림 설정(T_NTF_SET)에 RCV_YN = 'N' 으로 둔 유형은 만들지 않는다 (행이 없으면 받는다)
--   알림은 백엔드가 만들고, 이 스크립트를 적용하기 전에는 알림만 빠지고 신청 · 승인은 그대로 동작한다
--   상태 : 미적용 (2026-11-09 작성). 여러 번 실행해도 되도록 IF NOT EXISTS · NOT EXISTS · ON CONFLICT 사용
-- ═════════════════════════════════════════════════════════
BEGIN;

-- ───── 1. 알림 ─────
CREATE TABLE IF NOT EXISTS T_NTF (
    NTF_SN       BIGSERIAL      PRIMARY KEY,
    RCVR_ID      VARCHAR(100)   NOT NULL,
    PROJECT_ID   INTEGER,
    NTF_TY       VARCHAR(20)    NOT NULL,
    NTF_TTL      VARCHAR(200)   NOT NULL,
    NTF_CN       VARCHAR(1000),
    LINK_URL     VARCHAR(200),
    LINK_STATE   VARCHAR(500),
    READ_YN      CHAR(1)        NOT NULL DEFAULT 'N',
    READ_DT      TIMESTAMP,
    CRT_DT       TIMESTAMP      NOT NULL DEFAULT NOW(),
    CONSTRAINT CK_NTF CHECK (
        NTF_TY IN ('APRV_REQ', 'APPROVED', 'REJECTED', 'STD_CHG', 'VERIFY')
        AND READ_YN IN ('Y', 'N')
    )
);

CREATE INDEX IF NOT EXISTS IX_NTF_RCVR ON T_NTF (RCVR_ID, CRT_DT DESC);
CREATE INDEX IF NOT EXISTS IX_NTF_UNREAD ON T_NTF (RCVR_ID) WHERE READ_YN = 'N';

COMMENT ON TABLE  T_NTF            IS '알림';
COMMENT ON COLUMN T_NTF.NTF_SN     IS '알림 일련번호';
COMMENT ON COLUMN T_NTF.RCVR_ID    IS '수신자 ID (T_USER)';
COMMENT ON COLUMN T_NTF.PROJECT_ID IS '관련 프로젝트 ID ([이동] 시 이 프로젝트로 바꾼다)';
COMMENT ON COLUMN T_NTF.NTF_TY     IS '알림 유형 (APRV_REQ 승인 요청, APPROVED 승인 완료, REJECTED 반려, STD_CHG 표준 변경, VERIFY 검증 결과)';
COMMENT ON COLUMN T_NTF.NTF_TTL    IS '제목';
COMMENT ON COLUMN T_NTF.NTF_CN     IS '내용';
COMMENT ON COLUMN T_NTF.LINK_URL   IS '[이동] 화면 (메뉴 URL)';
COMMENT ON COLUMN T_NTF.LINK_STATE IS '[이동] 화면에 넘길 값 (JSON. 예: {"channelId":"..."})';
COMMENT ON COLUMN T_NTF.READ_YN    IS '읽음 여부';
COMMENT ON COLUMN T_NTF.READ_DT    IS '읽은 일시';
COMMENT ON COLUMN T_NTF.CRT_DT     IS '알림 일시';

-- ───── 2. 알림 설정 (유형별 수신 여부) ─────
CREATE TABLE IF NOT EXISTS T_NTF_SET (
    USER_ID      VARCHAR(100)   NOT NULL,
    NTF_TY       VARCHAR(20)    NOT NULL,
    RCV_YN       CHAR(1)        NOT NULL DEFAULT 'Y',
    MDFCN_DT     TIMESTAMP      NOT NULL DEFAULT NOW(),
    CONSTRAINT PK_NTF_SET PRIMARY KEY (USER_ID, NTF_TY),
    CONSTRAINT CK_NTF_SET CHECK (
        NTF_TY IN ('APRV_REQ', 'APPROVED', 'REJECTED', 'STD_CHG', 'VERIFY')
        AND RCV_YN IN ('Y', 'N')
    )
);

COMMENT ON TABLE  T_NTF_SET        IS '알림 설정 (행이 없으면 받는다)';
COMMENT ON COLUMN T_NTF_SET.USER_ID IS '사용자 ID';
COMMENT ON COLUMN T_NTF_SET.NTF_TY IS '알림 유형';
COMMENT ON COLUMN T_NTF_SET.RCV_YN IS '수신 여부';

-- ───── 3. 메뉴 없음 : 알림은 헤더 종 버튼의 팝업으로 본다 ─────
--   이전 판에서 넣었던 '알림 > 알림 목록(/ntf/NtfList)' 메뉴를 지우고, 밀었던 최상위 메뉴 순서를 되돌린다
--   (메뉴가 없으면 아무 일도 하지 않는다. 이 3 번만 따로 실행해도 된다)
-- 3-1. 알림 목록 메뉴
DELETE FROM T_MENU_AUTH WHERE MENU_ID IN (SELECT MENU_ID FROM T_MENU WHERE MENU_URL = '/ntf/NtfList');
DELETE FROM T_MENU WHERE MENU_URL = '/ntf/NtfList';

-- 3-2. 상위 '알림' 메뉴 (하위 메뉴가 남아 있지 않을 때만) 를 지우고, 그 뒤 최상위 메뉴를 한 칸씩 당긴다
DELETE FROM T_MENU_AUTH
WHERE MENU_ID IN (
    SELECT P.MENU_ID FROM T_MENU P
    WHERE P.MENU_NM = '알림' AND P.UPPER_MENU_ID IS NULL AND P.MENU_URL IS NULL
        AND NOT EXISTS (SELECT 1 FROM T_MENU C WHERE C.UPPER_MENU_ID = P.MENU_ID)
);

WITH D AS (
    DELETE FROM T_MENU P
    WHERE P.MENU_NM = '알림' AND P.UPPER_MENU_ID IS NULL AND P.MENU_URL IS NULL
        AND NOT EXISTS (SELECT 1 FROM T_MENU C WHERE C.UPPER_MENU_ID = P.MENU_ID)
    RETURNING P.MENU_ORD
)
UPDATE T_MENU
SET MENU_ORD = MENU_ORD - 1, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim'
WHERE UPPER_MENU_ID IS NULL
    AND MENU_ORD > (SELECT MIN(MENU_ORD) FROM D);

COMMIT;

-- 확인
-- SELECT MENU_ID, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD FROM T_MENU WHERE UPPER_MENU_ID IS NULL ORDER BY MENU_ORD;
-- SELECT RCVR_ID, NTF_TY, NTF_TTL, READ_YN, CRT_DT FROM T_NTF ORDER BY NTF_SN DESC LIMIT 20;

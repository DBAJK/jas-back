-- ═════════════════════════════════════════════════════════
-- 02. 채팅 메뉴 (채널 · 메시지 · 표준 신청 / 승인 · 표준관리자 · AI 추천)
--   채팅에서 쓰는 테이블 로컬 스크립트를 실행 순서대로 합친 파일 (2026-10-27)
--   표준사전 본 테이블(단어 · 용어 · 도메인 · 동의어)은 01_std.sql 에 있다.
--   각 구역 머리에 원본 파일명과 공유 DB 적용 상태를 적었다. 원본은 sql/_archive 에 있다.
--
--   사전 조건 : 01_std.sql, T_PROJECT (프로젝트 관리 메뉴)
--   지금 공유 DB 에 실행할 것 : [6] (01_std.sql 의 [9] 와 같은 시점)
-- ═════════════════════════════════════════════════════════

-- ═════════════════════════════════════════════════════════
-- [1] 채팅 테이블 (채널 · 참여자 · 메시지) · 표준관리자
--   원본 : chat_ddl.sql 의 '1. 채팅'
--   상태 : 적용됨 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- =========================================================
-- 채팅 (UID_DST_CHT_001 ~ 005) 테이블 · 초기 데이터
--   채팅방 / 표준단어 조회 / 표준단어 신청 / 표준용어 검증 / 승인 처리
--
-- 개발 DB 에서 한 번 실행한다. IF NOT EXISTS / ON CONFLICT 로 여러 번 실행해도 안전하다.
-- 명명 규칙은 jas-mcp/sql/std_word_draft.sql (t_std_word) 을 따른다.
-- =========================================================

-- ─────────────────────────────────────────────────────────
-- 1. 채팅
-- ─────────────────────────────────────────────────────────

-- 채널
CREATE TABLE IF NOT EXISTS t_chat_channel (
    channel_id   varchar(120) PRIMARY KEY,
    channel_nm   varchar(100) NOT NULL,
    channel_se   varchar(20)  NOT NULL,          -- GENERAL 협의 / REQUEST 신청 / VERIFY 검증 / APPROVAL 승인 / SECURE 시큐어코딩 / DM 표준봇
    channel_dc   varchar(200),                   -- 채널 주제 (헤더 표시)
    proj_nm      varchar(100),                   -- 연관 프로젝트
    owner_id     varchar(100),                   -- DM 채널 소유자
    sort_ord     integer      NOT NULL DEFAULT 0,
    use_yn       char(1)      NOT NULL DEFAULT 'Y',
    crt_dt       timestamp    NOT NULL DEFAULT now(),
    creatr_id    varchar(100)
);

-- 채널 참여자 (미읽음 건수 계산)
CREATE TABLE IF NOT EXISTS t_chat_channel_mbr (
    channel_id        varchar(120) NOT NULL,
    user_id           varchar(100) NOT NULL,
    last_read_msg_id  bigint       NOT NULL DEFAULT 0,
    join_dt           timestamp    NOT NULL DEFAULT now(),
    PRIMARY KEY (channel_id, user_id)
);

-- 메시지
CREATE TABLE IF NOT EXISTS t_chat_msg (
    msg_id      bigserial    PRIMARY KEY,
    channel_id  varchar(120) NOT NULL,
    sndr_id     varchar(100) NOT NULL,           -- 표준봇은 'BOT'
    msg_se      varchar(10)  NOT NULL,           -- USER / BOT
    msg_cn      text,
    card_se     varchar(30),                     -- 봇 카드 종류 (STD_CHECK, SEARCH, REQ_DRAFT, APRV_REQ ...)
    card_data   text,                            -- 카드 JSON {title, rows, buttons, statusText, data}
    file_nm     varchar(200),                    -- 첨부 파일명 (내용은 저장하지 않음)
    pin_yn      char(1)      NOT NULL DEFAULT 'N',
    del_yn      char(1)      NOT NULL DEFAULT 'N',
    crt_dt      timestamp    NOT NULL DEFAULT now(),
    mdfcn_dt    timestamp
);
CREATE INDEX IF NOT EXISTS ix_chat_msg_channel ON t_chat_msg (channel_id, msg_id);

-- 표준관리자 (승인 권한자)
CREATE TABLE IF NOT EXISTS t_std_mngr (
    user_id   varchar(100) PRIMARY KEY,
    mngr_se   varchar(10)  NOT NULL DEFAULT 'MANAGER',   -- MANAGER 표준관리자 / DELEGATE 위임자
    use_yn    char(1)      NOT NULL DEFAULT 'Y',
    crt_dt    timestamp    NOT NULL DEFAULT now()
);


-- ═════════════════════════════════════════════════════════
-- [2] 표준 신청 · 승인 · AI 추천 캐시 / 로그 · 초기 채널
--   원본 : chat_ddl.sql 의 '3. 신청 · 승인' · '4. AI 추천' · '5. 초기 데이터' 중 채널 · '6. 표준관리자' · '7. 메뉴'
--   상태 : 적용됨 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- ─────────────────────────────────────────────────────────
-- 3. 신청 · 승인
-- ─────────────────────────────────────────────────────────

CREATE SEQUENCE IF NOT EXISTS seq_std_req_no;

-- 신청 (묶음)
CREATE TABLE IF NOT EXISTS t_std_req (
    req_sn        bigserial     PRIMARY KEY,
    req_no        varchar(20)   UNIQUE,          -- REQ-2026-0912 (접수 시 발급)
    channel_id    varchar(120)  NOT NULL,        -- 신청한 채널
    req_user_id   varchar(100)  NOT NULL,
    req_cn        varchar(2000),                 -- 요청 원문
    stts_cd       varchar(20)   NOT NULL DEFAULT 'DRAFT',   -- DRAFT 초안 / WAIT 승인대기 / APPROVED 승인 / PARTIAL 부분승인 / REJECTED 반려 / CANCEL 취소
    edit_yn       char(1)       NOT NULL DEFAULT 'N',       -- 초안 수정 여부
    draft_msg_id  bigint,                        -- 신청 초안 카드
    done_msg_id   bigint,                        -- 신청 접수 완료 카드
    aprv_msg_id   bigint,                        -- 승인 요청 카드 (승인-처리 채널)
    aprvr_id      varchar(100),
    rjct_rsn      varchar(1000),
    remind_cnt    integer       NOT NULL DEFAULT 0,         -- 3일 · 7일 리마인드 횟수
    submit_dt     timestamp,
    prcs_dt       timestamp,
    crt_dt        timestamp     NOT NULL DEFAULT now(),
    mdfcn_dt      timestamp
);

-- 신청 항목 (단어 · 용어 · 도메인)
CREATE TABLE IF NOT EXISTS t_std_req_item (
    req_sn       bigint        NOT NULL,
    item_sn      integer       NOT NULL,
    item_se      varchar(10)   NOT NULL,         -- WORD / TERM / DOMAIN
    ko_nm        varchar(200),
    eng_nm       varchar(200),
    eng_abbr_nm  varchar(100),
    dmn_abbr     varchar(50),                    -- 용어의 도메인
    data_type    varchar(50),                    -- 신규 도메인 데이터 타입
    item_dc      varchar(1000),
    new_yn       char(1)       NOT NULL DEFAULT 'Y',        -- N: 기존 도메인 재사용
    llm_yn       char(1)       NOT NULL DEFAULT 'N',        -- AI 추천 사용 여부
    based_on     varchar(200),                   -- AI 추천 근거 단어
    sim_nm       varchar(200),                   -- 유사 항목
    sim_abbr     varchar(100),
    sim_score    numeric(5, 2),
    note         varchar(500),                   -- 추천 실패 · 중복 안내
    stts_cd      varchar(20)   NOT NULL DEFAULT 'WAIT',     -- WAIT / APPROVED / REUSE / REJECTED
    std_id       varchar(20),                    -- 승인 후 등록된 표준 ID
    PRIMARY KEY (req_sn, item_sn)
);


-- ─────────────────────────────────────────────────────────
-- 4. AI 추천 캐시 · 호출 로그 (jas-mcp POST /recommend)
-- ─────────────────────────────────────────────────────────

CREATE TABLE IF NOT EXISTS t_rcmd_cache (
    ko_nm      varchar(200) PRIMARY KEY,
    rcmd_json  text         NOT NULL,
    crt_dt     timestamp    NOT NULL DEFAULT now()          -- 24시간 유효
);

CREATE TABLE IF NOT EXISTS t_rcmd_log (
    log_id       bigserial    PRIMARY KEY,
    ko_nm        varchar(200),
    req_user_id  varchar(100),
    cache_yn     char(1)      NOT NULL DEFAULT 'N',
    stts         varchar(20),                    -- OK / FAILED
    fail_rsn     varchar(30),                    -- TIMEOUT / INVALID_RESPONSE / REFUSED / API_ERROR
    elapsed_ms   integer,
    meta_json    text,                           -- jas-mcp meta (model, tokens, costUsd ...)
    crt_dt       timestamp    NOT NULL DEFAULT now()
);


-- ─────────────────────────────────────────────────────────
-- 5. 초기 데이터
-- ─────────────────────────────────────────────────────────

-- 채널 (DM 채널은 사용자가 처음 접속할 때 자동 생성)
INSERT INTO t_chat_channel (channel_id, channel_nm, channel_se, channel_dc, proj_nm, sort_ord) VALUES
    ('std-talk',      '표준화-협의',   'GENERAL',  '데이터 표준 신청 · 검증 협의 채널',               '고객관리 시스템 재구축', 1),
    ('std-request',   '표준-신청',     'REQUEST',  '단어 · 용어 · 도메인 신청 (MCP + LLM)',           '고객관리 시스템 재구축', 2),
    ('std-verify',    '표준용어-검증', 'VERIFY',   '용어 조합 규칙 및 도메인 적합성 검증',            '고객관리 시스템 재구축', 3),
    ('std-approval',  '승인-처리',     'APPROVAL', '신청 건 승인 · 반려 (별도 메뉴 없이 채팅에서 처리)', '고객관리 시스템 재구축', 4),
    ('secure-coding', '시큐어코딩',    'SECURE',   '시큐어 코딩 점검 협의 채널',                     '고객관리 시스템 재구축', 5)
ON CONFLICT (channel_id) DO NOTHING;

-- ─────────────────────────────────────────────────────────
-- 6. 표준관리자 지정 (승인 권한) — USER_ID 를 실제 값으로 바꿔서 실행
-- ─────────────────────────────────────────────────────────
-- INSERT INTO t_std_mngr (user_id, mngr_se) VALUES ('admin@jas.com', 'MANAGER') ON CONFLICT DO NOTHING;


-- ─────────────────────────────────────────────────────────
-- 7. 메뉴 등록 — T_MENU 컬럼에 맞춰 값을 바꿔서 실행
--    화면 경로: /chat/ChatRoom  →  jas-front src/views/chat/ChatRoom.jsx
--    (UPPER_MENU_ID 는 '데이터 표준 관리 > 채팅' 메뉴 ID)
-- ─────────────────────────────────────────────────────────
-- INSERT INTO t_menu (menu_id, upper_menu_id, menu_nm, menu_url, icon, menu_ord, left_menu_yn)
-- VALUES ('<메뉴ID>', '<상위메뉴ID>', '채팅방', '/chat/ChatRoom', 'chat', 1, 'Y');


-- ═════════════════════════════════════════════════════════
-- [3] 프로젝트별 1단계 : 신청 · 표준관리자 · AI 추천에 PROJECT_ID
--   원본 : project_std_ddl.sql 중 신청 · 표준관리자 · AI 추천 부분
--   상태 : 적용됨 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
BEGIN;

-- ───── 신청 · 표준관리자 · AI 추천 ─────
ALTER TABLE T_STD_REQ    ADD COLUMN IF NOT EXISTS PROJECT_ID INTEGER;
ALTER TABLE T_STD_MNGR   ADD COLUMN IF NOT EXISTS PROJECT_ID INTEGER;
ALTER TABLE T_RCMD_CACHE ADD COLUMN IF NOT EXISTS PROJECT_ID INTEGER;
ALTER TABLE T_RCMD_LOG   ADD COLUMN IF NOT EXISTS PROJECT_ID INTEGER;

COMMENT ON COLUMN T_STD_REQ.PROJECT_ID    IS '신청 프로젝트 ID. 승인하면 이 프로젝트 사전에 등록';
COMMENT ON COLUMN T_STD_MNGR.PROJECT_ID   IS '승인 권한 프로젝트 ID';
COMMENT ON COLUMN T_RCMD_CACHE.PROJECT_ID IS '추천 기준 프로젝트 ID (프로젝트 사전에 따라 추천 약어가 달라짐)';
COMMENT ON COLUMN T_RCMD_LOG.PROJECT_ID   IS '추천 요청 프로젝트 ID';

CREATE INDEX IF NOT EXISTS IX_STD_REQ_PROJECT ON T_STD_REQ (PROJECT_ID, STTS_CD);

-- ───── 외래키 (프로젝트는 DEL_YN 으로 지우므로 행 삭제는 막는다) ─────
DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY['T_STD_REQ', 'T_STD_MNGR'] LOOP
        IF NOT EXISTS (SELECT 1 FROM PG_CONSTRAINT WHERE CONNAME = 'fk_' || LOWER(SUBSTR(t, 3)) || '_project') THEN
            EXECUTE FORMAT('ALTER TABLE %s ADD CONSTRAINT FK_%s_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID)',
                           t, SUBSTR(t, 3));
        END IF;
    END LOOP;
END $$;

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [4] 채널 통합 (신청 · 검증 채널 닫기, 표준봇 DM 으로)
--   원본 : chat_channel_merge.sql
--   상태 : 적용됨 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- 채팅 채널 통합 (2026-10-22)
--   표준-신청(REQUEST) · 표준용어-검증(VERIFY) 채널을 닫고 표준봇 DM 에서 조회 · 신청 · 검증을 함께 처리한다.
--   승인-처리(APPROVAL) 채널은 표준관리자(T_STD_MNGR)에게만 보인다. (ChatDao.getChannelList)
--   채널을 지우지 않고 USE_YN 만 내려 이전 메시지 · 신청 이력(T_STD_REQ.CHANNEL_ID)은 그대로 둔다.

UPDATE T_CHAT_CHANNEL
SET USE_YN = 'N'
WHERE CHANNEL_SE IN ('REQUEST', 'VERIFY');

UPDATE T_CHAT_CHANNEL SET SORT_ORD = 1 WHERE CHANNEL_ID = 'std-talk';
UPDATE T_CHAT_CHANNEL SET SORT_ORD = 2 WHERE CHANNEL_ID = 'secure-coding';
UPDATE T_CHAT_CHANNEL SET SORT_ORD = 3 WHERE CHANNEL_ID = 'std-approval';

UPDATE T_CHAT_CHANNEL
SET CHANNEL_DC = '표준단어 · 용어 조회 · 신청 · 검증'
WHERE CHANNEL_SE = 'DM';


-- ═════════════════════════════════════════════════════════
-- [5] 프로젝트별 채팅 채널
--   원본 : chat_project_channel.sql
--   상태 : 적용됨 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- 프로젝트별 채팅 채널 (2026-10-22)
--   채팅 내용은 프로젝트마다 다르다. 채널에 PROJECT_ID 를 두고 상단에서 선택한 프로젝트의 채널만 보여준다.
--     - # 표준화-협의(GENERAL) · # 승인-처리(APPROVAL) : 프로젝트마다 1개, 프로젝트를 만들 때 함께 만든다 (ProjectService.insertProject)
--     - @ 표준봇(DM)                                   : 사용자 · 프로젝트마다 1개, 처음 채팅에 들어올 때 만든다
--     - # 시큐어코딩(SECURE)                           : 표준과 관계없어 모든 프로젝트 공용 (PROJECT_ID NULL)
--   기존 채널 · 메시지는 1번 프로젝트로 옮긴다. 채널 ID 는 바꾸지 않아 메시지 · 신청 이력(T_STD_REQ.CHANNEL_ID)이 그대로 이어진다.
--   새로 만드는 프로젝트 채널 ID : P{프로젝트ID}_TALK, P{프로젝트ID}_APPROVAL / 표준봇 : DM_{사용자ID}_{프로젝트ID}
--   사전 조건 : sql/chat_channel_merge.sql 적용. 여러 번 실행해도 되도록 IF NOT EXISTS · ON CONFLICT 사용
BEGIN;

ALTER TABLE T_CHAT_CHANNEL ADD COLUMN IF NOT EXISTS PROJECT_ID INTEGER;
COMMENT ON COLUMN T_CHAT_CHANNEL.PROJECT_ID IS '프로젝트 ID (T_PROJECT). NULL 이면 모든 프로젝트 공용 채널';

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM PG_CONSTRAINT WHERE CONNAME = 'fk_chat_channel_project') THEN
        ALTER TABLE T_CHAT_CHANNEL ADD CONSTRAINT FK_CHAT_CHANNEL_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS IX_CHAT_CHANNEL_PROJECT ON T_CHAT_CHANNEL (PROJECT_ID, CHANNEL_SE);
-- 표준봇 DM 은 사용자 · 프로젝트마다 1개
CREATE UNIQUE INDEX IF NOT EXISTS UX_CHAT_CHANNEL_DM ON T_CHAT_CHANNEL (OWNER_ID, PROJECT_ID) WHERE CHANNEL_SE = 'DM';

-- ───── 기존 채널 · 메시지 → 1번 프로젝트 ─────
--   다른 프로젝트로 옮기려면 아래 1 을 바꿔서 실행한다.
UPDATE T_CHAT_CHANNEL
SET PROJECT_ID = 1
WHERE PROJECT_ID IS NULL
    AND CHANNEL_SE <> 'SECURE';

-- ───── 이미 있는 프로젝트에 협의 · 승인 채널 만들기 (1번은 기존 std-talk · std-approval 을 그대로 쓴다) ─────
INSERT INTO T_CHAT_CHANNEL (CHANNEL_ID, CHANNEL_NM, CHANNEL_SE, CHANNEL_DC, PROJECT_ID, SORT_ORD, CREATR_ID)
SELECT
    'P' || P.PROJECT_ID || '_' || X.SUFFIX
    , X.CHANNEL_NM
    , X.CHANNEL_SE
    , X.CHANNEL_DC
    , P.PROJECT_ID
    , X.SORT_ORD
    , 'SYSTEM'
FROM
    T_PROJECT P
    CROSS JOIN (VALUES
        ('TALK',     '표준화-협의', 'GENERAL',  '데이터 표준 신청 · 검증 협의 채널',  1),
        ('APPROVAL', '승인-처리',   'APPROVAL', '신청 건 승인 · 반려 (표준관리자 전용)', 3)
    ) AS X (SUFFIX, CHANNEL_NM, CHANNEL_SE, CHANNEL_DC, SORT_ORD)
WHERE
    P.DEL_YN = 'N'
    AND NOT EXISTS (
        SELECT 1
        FROM T_CHAT_CHANNEL C
        WHERE C.PROJECT_ID = P.PROJECT_ID
            AND C.CHANNEL_SE = X.CHANNEL_SE
            AND C.USE_YN = 'Y'
    )
ON CONFLICT (CHANNEL_ID) DO NOTHING;

-- 삭제된 프로젝트의 채널은 닫는다
UPDATE T_CHAT_CHANNEL C
SET USE_YN = 'N'
FROM T_PROJECT P
WHERE P.PROJECT_ID = C.PROJECT_ID
    AND P.DEL_YN = 'Y';

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [6] 프로젝트별 2단계 : 신청 · 표준관리자 · AI 추천 키를 프로젝트 기준으로
--   원본 : project_std_ddl_2.sql 중 신청 · 표준관리자 · AI 추천 부분
--   상태 : 미적용 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
--   사전 조건 : 02_chat.sql 의 [3] 적용, 백엔드가 PROJECT_ID 를 넣고 거르도록 바뀐 뒤 실행
BEGIN;

-- ───── 신청 · 표준관리자 ─────
ALTER TABLE T_STD_REQ  ALTER COLUMN PROJECT_ID SET NOT NULL;
ALTER TABLE T_STD_MNGR ALTER COLUMN PROJECT_ID SET NOT NULL;
ALTER TABLE T_STD_MNGR DROP CONSTRAINT IF EXISTS T_STD_MNGR_PKEY;
ALTER TABLE T_STD_MNGR ADD CONSTRAINT T_STD_MNGR_PKEY PRIMARY KEY (PROJECT_ID, USER_ID);

-- ───── AI 추천 캐시 (24시간 캐시라 비우고 키를 바꾼다) ─────
TRUNCATE T_RCMD_CACHE;
ALTER TABLE T_RCMD_CACHE ALTER COLUMN PROJECT_ID SET NOT NULL;
ALTER TABLE T_RCMD_CACHE DROP CONSTRAINT IF EXISTS T_RCMD_CACHE_PKEY;
ALTER TABLE T_RCMD_CACHE ADD CONSTRAINT T_RCMD_CACHE_PKEY PRIMARY KEY (PROJECT_ID, KO_NM);

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [7] 시큐어코딩 : 채팅 채널 → 별도 메뉴
--   상태 : 미적용 (2026-10-27 작성)
-- ═════════════════════════════════════════════════════════
-- 시큐어코딩은 채팅 초기 데이터([2])에서 공용 채팅 채널(secure-coding)로 들어갔지만 별도 메뉴로 뺀다
--   - 채팅 채널은 닫는다 (USE_YN = 'N', 메시지는 남긴다)
--   - 1depth 메뉴 '시큐어코딩' (/secure/SecureCoding) 을 표준사전 관리 다음(4번째)에 두고 뒤 메뉴를 한 칸씩 민다
--   - 화면 파일(src/views/secure/SecureCoding.jsx)이 생기기 전까지는 '화면 준비 중'으로 보인다
--   - 관리자(admin) 권한에 조회 · 등록 · 수정 · 삭제 (다른 권한은 메뉴권한관리 화면에서)
BEGIN;

UPDATE T_CHAT_CHANNEL
SET USE_YN = 'N'
WHERE CHANNEL_ID = 'secure-coding';

UPDATE T_MENU
SET MENU_ORD = MENU_ORD + 1, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim'
WHERE UPPER_MENU_ID IS NULL
    AND MENU_ORD >= 4
    AND NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_URL = '/secure/SecureCoding');

WITH M AS (
    INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
    SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 1, NULL, '시큐어코딩', '/secure/SecureCoding', 4, 'config', 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
    WHERE NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_URL = '/secure/SecureCoding')
    RETURNING MENU_ID
)
INSERT INTO T_MENU_AUTH (AUTH_ID, MENU_ID, C_YN, R_YN, U_YN, D_YN, CREATR_ID, MDFR_ID)
SELECT 'admin', M.MENU_ID, 'Y', 'Y', 'Y', 'Y', 'jgkim', 'jgkim'
FROM M
ON CONFLICT (AUTH_ID, MENU_ID) DO NOTHING;

COMMIT;

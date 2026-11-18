-- ─────────────────────────────────────────────────────────
-- ERD 버전 관리 (Git 방식) 저장용 테이블 — 설계안
--
--   ※ 지금 구현은 이 파일이 아니라 erd_ddl.sql 의 7(T_ERD_HISTORY = 커밋) · 8(T_ERD_BRANCH) 을 쓴다.
--     이 파일의 T_ERD_COMMIT / SNAPSHOT / COMMIT_CHANGE / TAG / MIGRATION 은 아직 사용하지 않는다 (참고용).
--     이 파일을 이미 실행했다면 T_ERD_BRANCH 는 erd_ddl.sql 의 8번 ALTER 로 맞춘다.
--
--   T_ERD                       ERD 문서 (erd_ddl.sql)
--   ├─ T_ERD_BRANCH             브랜치  (작업 줄기, HEAD 커밋을 가리킨다)
--   └─ T_ERD_COMMIT             커밋    (버전 저장 : 메시지 · 작성자 · 일시, 부모 커밋으로 이력이 이어진다)
--        ├─ T_ERD_SNAPSHOT      스냅샷  (커밋 시점의 ERD 한 장 전체를 JSONB 로 보관 → 복원/비교의 기준)
--        ├─ T_ERD_COMMIT_CHANGE 변경 내역 (부모 커밋 대비 추가/수정/삭제된 객체 — 변경 비교(diff) 화면용)
--        ├─ T_ERD_TAG           태그    ("운영 반영" 같은 이름표를 커밋에 붙인다)
--        └─ T_ERD_MIGRATION     이관    (ASIS 커밋 → TOBE 커밋 의 차이로 만든 이관 SQL)
--
--   선행 : erd_ddl.sql (T_ERD), code_dtl_ddl.sql (공통코드, 아래 참고 데이터용)
--
--   ※ 설계 기준
--   - Git 과 같은 흐름 : commit(버전 저장) / log(이력) / diff(변경 비교) / revert(복원) / tag(이름표)
--   - 저장은 "스냅샷 + 변경 내역" 방식 : 커밋할 때 ERD 한 장을 통째로 T_ERD_SNAPSHOT 에 넣고,
--     직전(부모) 커밋과 비교한 결과를 T_ERD_COMMIT_CHANGE 에 함께 남긴다. (기존 "ERD 한 장 통저장" 구조와 같은 방식)
--   - 비교는 화면에서 만든 UUID(OBJECT_ID)로 맞춘다 → 이름을 바꿔도 같은 객체의 변경(MODIFY)으로 본다
--   - 한 번 만든 커밋/스냅샷은 수정하지 않는다 (추가만) → 수정자/수정일 컬럼을 두지 않는다
--   - OBJECT_TYPE, CHANGE_CD 처럼 값 목록이 바뀔 수 있는 컬럼은 CHECK 를 걸지 않고 공통코드로 관리한다
--     (공통코드 예시는 파일 맨 아래 주석)
--   - 같은 ERD 소속인지(브랜치/커밋/태그/이관 의 ERD_ID 일치)는 저장할 때 서버에서 확인한다
-- ─────────────────────────────────────────────────────────


-- ─────────────────────────────────────────────────────────
-- 1. 브랜치
--    HEAD_COMMIT_ID(브랜치가 가리키는 최신 커밋)는 커밋 테이블이 만들어진 뒤 FK 를 건다 (아래 5. 참고)
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_BRANCH (
    BRANCH_ID       VARCHAR(36)  NOT NULL,
    ERD_ID          VARCHAR(36)  NOT NULL,
    BRANCH_NM       VARCHAR(100) NOT NULL,                      -- ex) main
    HEAD_COMMIT_ID  VARCHAR(36),                                -- 이 브랜치의 최신 커밋 (첫 커밋 전에는 NULL)
    CRT_DT          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CREATR_ID       VARCHAR(200),
    CONSTRAINT PK_ERD_BRANCH PRIMARY KEY (BRANCH_ID),
    CONSTRAINT FK_ERD_BRANCH_ERD FOREIGN KEY (ERD_ID) REFERENCES T_ERD (ERD_ID) ON DELETE CASCADE,
    CONSTRAINT UX_ERD_BRANCH_NM UNIQUE (ERD_ID, BRANCH_NM)      -- 한 ERD 안에서 같은 이름의 브랜치는 만들 수 없다
);

CREATE INDEX IF NOT EXISTS IX_ERD_BRANCH_ERD ON T_ERD_BRANCH (ERD_ID);


-- ─────────────────────────────────────────────────────────
-- 2. 커밋 (버전 저장)
--    PARENT_COMMIT_ID : 바로 앞 커밋 (첫 커밋은 NULL) → 이 연결을 따라가면 이력(log)이 된다
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_COMMIT (
    COMMIT_ID         VARCHAR(36)  NOT NULL,
    ERD_ID            VARCHAR(36)  NOT NULL,
    BRANCH_ID         VARCHAR(36)  NOT NULL,
    PARENT_COMMIT_ID  VARCHAR(36),
    COMMIT_MSG        VARCHAR(500) NOT NULL,                    -- 커밋 메시지
    AUTHOR_ID         VARCHAR(200),                             -- 작성자 (로그인 사용자 ID)
    COMMIT_DT         TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT PK_ERD_COMMIT PRIMARY KEY (COMMIT_ID),
    CONSTRAINT FK_ERD_COMMIT_ERD FOREIGN KEY (ERD_ID) REFERENCES T_ERD (ERD_ID) ON DELETE CASCADE,
    CONSTRAINT FK_ERD_COMMIT_BRANCH FOREIGN KEY (BRANCH_ID) REFERENCES T_ERD_BRANCH (BRANCH_ID),
    CONSTRAINT FK_ERD_COMMIT_PARENT FOREIGN KEY (PARENT_COMMIT_ID) REFERENCES T_ERD_COMMIT (COMMIT_ID),
    CONSTRAINT CK_ERD_COMMIT_PARENT CHECK (PARENT_COMMIT_ID IS NULL OR PARENT_COMMIT_ID <> COMMIT_ID)
);

-- 이력 조회 : ERD 별 / 브랜치 별 최신순
CREATE INDEX IF NOT EXISTS IX_ERD_COMMIT_ERD ON T_ERD_COMMIT (ERD_ID, COMMIT_DT DESC);
CREATE INDEX IF NOT EXISTS IX_ERD_COMMIT_BRANCH ON T_ERD_COMMIT (BRANCH_ID, COMMIT_DT DESC);
CREATE INDEX IF NOT EXISTS IX_ERD_COMMIT_PARENT ON T_ERD_COMMIT (PARENT_COMMIT_ID);


-- ─────────────────────────────────────────────────────────
-- 3. 스냅샷 : 커밋 시점의 ERD 한 장 전체 (복원 / 두 버전 비교의 기준)
--    SNAPSHOT_JSON 에는 주제영역 / 테이블 / 컬럼 / 관계(관계 컬럼 포함)가 화면의 UUID 그대로 들어간다
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_SNAPSHOT (
    COMMIT_ID      VARCHAR(36) NOT NULL,
    SNAPSHOT_JSON  JSONB       NOT NULL,
    CONSTRAINT PK_ERD_SNAPSHOT PRIMARY KEY (COMMIT_ID),         -- 커밋 1 : 스냅샷 1
    CONSTRAINT FK_ERD_SNAPSHOT_COMMIT FOREIGN KEY (COMMIT_ID) REFERENCES T_ERD_COMMIT (COMMIT_ID) ON DELETE CASCADE
);


-- ─────────────────────────────────────────────────────────
-- 4. 변경 내역 : 부모 커밋 대비 바뀐 객체 (변경 비교(diff) 화면에서 바로 보여주는 용도)
--    OBJECT_ID 는 FK 를 걸지 않는다 : 삭제(DELETE)된 객체는 현재 ERD 테이블에 이미 없기 때문
--    첫 커밋은 부모가 없으므로 모든 객체가 ADD 로 들어간다
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_COMMIT_CHANGE (
    CHANGE_ID    BIGINT GENERATED ALWAYS AS IDENTITY,
    COMMIT_ID    VARCHAR(36) NOT NULL,
    OBJECT_TYPE  VARCHAR(20) NOT NULL,                          -- 주제영역/테이블/컬럼/관계 (공통코드 ERD_OBJECT_TYPE)
    OBJECT_ID    VARCHAR(36) NOT NULL,                          -- 변경된 객체의 UUID
    CHANGE_CD    VARCHAR(20) NOT NULL,                          -- 추가/수정/삭제 (공통코드 ERD_CHANGE_TYPE)
    BEFORE_JSON  JSONB,                                         -- 변경 전 (ADD 이면 NULL)
    AFTER_JSON   JSONB,                                         -- 변경 후 (DELETE 이면 NULL)
    CONSTRAINT PK_ERD_COMMIT_CHANGE PRIMARY KEY (CHANGE_ID),
    CONSTRAINT FK_ERD_COMMIT_CHANGE_COMMIT FOREIGN KEY (COMMIT_ID) REFERENCES T_ERD_COMMIT (COMMIT_ID) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS IX_ERD_COMMIT_CHANGE_COMMIT ON T_ERD_COMMIT_CHANGE (COMMIT_ID);
-- 한 객체(테이블/컬럼)의 변경 이력 추적
CREATE INDEX IF NOT EXISTS IX_ERD_COMMIT_CHANGE_OBJECT ON T_ERD_COMMIT_CHANGE (OBJECT_ID);


-- ─────────────────────────────────────────────────────────
-- 5. 브랜치 → 커밋 순환 참조 (브랜치의 HEAD 커밋)
--    브랜치와 커밋이 서로를 가리키므로 두 테이블을 만든 뒤에 FK 를 건다 (이미 있으면 건너뜀)
-- ─────────────────────────────────────────────────────────
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_erd_branch_head') THEN
        ALTER TABLE T_ERD_BRANCH
            ADD CONSTRAINT FK_ERD_BRANCH_HEAD FOREIGN KEY (HEAD_COMMIT_ID) REFERENCES T_ERD_COMMIT (COMMIT_ID) ON DELETE SET NULL;
    END IF;
END $$;


-- ─────────────────────────────────────────────────────────
-- 6. 태그 : 커밋에 붙이는 이름표 (ex. 운영 반영)
--    같은 ERD 안에서 태그 이름이 겹치지 않는지는 저장할 때 서버에서 확인한다
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_TAG (
    TAG_ID     VARCHAR(36)  NOT NULL,
    COMMIT_ID  VARCHAR(36)  NOT NULL,
    TAG_NM     VARCHAR(100) NOT NULL,
    CRT_DT     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CREATR_ID  VARCHAR(200),
    CONSTRAINT PK_ERD_TAG PRIMARY KEY (TAG_ID),
    CONSTRAINT FK_ERD_TAG_COMMIT FOREIGN KEY (COMMIT_ID) REFERENCES T_ERD_COMMIT (COMMIT_ID) ON DELETE CASCADE,
    CONSTRAINT UX_ERD_TAG_NM UNIQUE (COMMIT_ID, TAG_NM)         -- 같은 커밋에 같은 이름을 두 번 붙일 수 없다
);

CREATE INDEX IF NOT EXISTS IX_ERD_TAG_COMMIT ON T_ERD_TAG (COMMIT_ID);


-- ─────────────────────────────────────────────────────────
-- 7. 이관 (ASIS → TOBE) : 커밋 2개를 골라 차이를 분석하고 만든 이관 SQL
--    FROM_COMMIT_ID = ASIS(현재 운영 구조), TO_COMMIT_ID = TOBE(바꾸려는 구조)
--    SQL 은 미리보기 · 내보내기용이다 (JAS 가 실행하지 않고, DBA 가 검토 후 직접 실행)
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_MIGRATION (
    MIG_ID          VARCHAR(36) NOT NULL,
    FROM_COMMIT_ID  VARCHAR(36) NOT NULL,
    TO_COMMIT_ID    VARCHAR(36) NOT NULL,
    MIG_SQL         TEXT        NOT NULL,
    CRT_DT          TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CREATR_ID       VARCHAR(200),
    CONSTRAINT PK_ERD_MIGRATION PRIMARY KEY (MIG_ID),
    CONSTRAINT FK_ERD_MIGRATION_FROM FOREIGN KEY (FROM_COMMIT_ID) REFERENCES T_ERD_COMMIT (COMMIT_ID) ON DELETE CASCADE,
    CONSTRAINT FK_ERD_MIGRATION_TO FOREIGN KEY (TO_COMMIT_ID) REFERENCES T_ERD_COMMIT (COMMIT_ID) ON DELETE CASCADE,
    CONSTRAINT CK_ERD_MIGRATION_DIFF CHECK (FROM_COMMIT_ID <> TO_COMMIT_ID)   -- 같은 커밋끼리는 비교할 수 없다
);

CREATE INDEX IF NOT EXISTS IX_ERD_MIGRATION_FROM ON T_ERD_MIGRATION (FROM_COMMIT_ID);
CREATE INDEX IF NOT EXISTS IX_ERD_MIGRATION_TO ON T_ERD_MIGRATION (TO_COMMIT_ID);


-- ─────────────────────────────────────────────────────────
-- (참고) 공통코드 초기 데이터 — 코드관리 화면에서 등록해도 된다. 필요하면 주석을 풀어서 실행
--   선행 : code_dtl_ddl.sql (T_CODE_DTL)
-- ─────────────────────────────────────────────────────────
-- INSERT INTO T_CODE (CODE_ID, CODE_NM, CODE_DC, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
-- SELECT v.id, v.nm, v.dc, CURRENT_DATE, 'system', CURRENT_DATE, 'system'
-- FROM (VALUES
--     ('ERD_OBJECT_TYPE', 'ERD 변경 대상',  '버전 변경 내역의 대상 객체 종류'),
--     ('ERD_CHANGE_TYPE', 'ERD 변경 유형',  '버전 변경 내역의 추가/수정/삭제')
-- ) AS v(id, nm, dc)
-- WHERE NOT EXISTS (SELECT 1 FROM T_CODE c WHERE c.CODE_ID = v.id);
--
-- INSERT INTO T_CODE_DTL (CODE_ID, DTL_CODE_ID, DTL_CODE_NM, SORT_ORD, CREATR_ID, MDFR_ID) VALUES
--     ('ERD_OBJECT_TYPE', 'SUBJECT',  '주제 영역', 1, 'system', 'system'),
--     ('ERD_OBJECT_TYPE', 'TABLE',    '테이블',    2, 'system', 'system'),
--     ('ERD_OBJECT_TYPE', 'COLUMN',   '컬럼',      3, 'system', 'system'),
--     ('ERD_OBJECT_TYPE', 'RELATION', '관계',      4, 'system', 'system'),
--     ('ERD_CHANGE_TYPE', 'ADD',      '추가',      1, 'system', 'system'),
--     ('ERD_CHANGE_TYPE', 'MODIFY',   '수정',      2, 'system', 'system'),
--     ('ERD_CHANGE_TYPE', 'DELETE',   '삭제',      3, 'system', 'system')
-- ON CONFLICT (CODE_ID, DTL_CODE_ID) DO NOTHING;

-- ═════════════════════════════════════════════════════════
-- 22. 알림 유형 추가 : MENTION (채팅 @멘션)
--   채팅 메시지에 @이름(공백 뺀 이름) 또는 @아이디 로 언급되면, 그 채널을 볼 수 있는 사용자에게 알림을 만든다
--   (보낸 사람 · 표준봇은 받지 않는다. 알림 설정에서 '멘션'을 끄면 만들지 않는다)
--   06_ntf.sql 의 CHECK 제약 두 개(CK_NTF · CK_NTF_SET)에 MENTION 을 더한다
--   이 스크립트를 적용하기 전에는 멘션 알림만 저장되지 않고(로그 경고), 채팅은 그대로 동작한다
--   상태 : 미적용 (2026-11-27 작성). 여러 번 실행해도 된다
-- ═════════════════════════════════════════════════════════
BEGIN;

ALTER TABLE T_NTF DROP CONSTRAINT IF EXISTS CK_NTF;
ALTER TABLE T_NTF ADD CONSTRAINT CK_NTF CHECK (
    NTF_TY IN ('APRV_REQ', 'APPROVED', 'REJECTED', 'STD_CHG', 'VERIFY', 'MENTION')
    AND READ_YN IN ('Y', 'N')
);

ALTER TABLE T_NTF_SET DROP CONSTRAINT IF EXISTS CK_NTF_SET;
ALTER TABLE T_NTF_SET ADD CONSTRAINT CK_NTF_SET CHECK (
    NTF_TY IN ('APRV_REQ', 'APPROVED', 'REJECTED', 'STD_CHG', 'VERIFY', 'MENTION')
    AND RCV_YN IN ('Y', 'N')
);

COMMENT ON COLUMN T_NTF.NTF_TY IS '알림 유형 (APRV_REQ 승인 요청, APPROVED 승인 완료, REJECTED 반려, STD_CHG 표준 변경, VERIFY 검증 결과, MENTION 채팅 멘션)';

COMMIT;

-- 확인
-- SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid IN ('t_ntf'::regclass, 't_ntf_set'::regclass);

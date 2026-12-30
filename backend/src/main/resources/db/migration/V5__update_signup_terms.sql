-- 가입 약관을 시안(WEB-JOIN-01)의 필수 3개로 바꾼다 (KAN-110).
-- 이용약관(SERVICE) · 개인정보(PRIVACY) · 만 14세 이상(AGE_14). 선택 약관 MARKETING은 종료한다.
-- 날짜는 기존 약관 시행일과 같은 2026-11-01로 둔다 (시안 기준 처음부터 이 구성)

ALTER TABLE terms DROP CONSTRAINT terms_code_check;
ALTER TABLE terms ADD CONSTRAINT terms_code_check CHECK (code IN ('SERVICE','PRIVACY','AGE_14','MARKETING'));

-- 문구는 임시. 확정되면 새 Flyway 버전으로 새 version 행을 추가한다. content는 마크다운
INSERT INTO terms (code, version, title, required, content, effective_at) VALUES
  ('AGE_14', '1.0', '만 14세 이상', true, E'## 만 14세 이상\n\n[임시] 확정 전 문구입니다.', '2026-11-01 00:00:00+00');

-- 행을 지우지 않는다. 기존 회원의 동의 기록(user_term_agreements)이 이 행을 참조한다
UPDATE terms SET ended_at = '2026-11-01 00:00:00+00' WHERE code = 'MARKETING' AND ended_at IS NULL;

-- 약관 시행 종료 시각 (KAN-110). 더 쓰지 않는 약관은 행을 지우지 않고 종료 시각을 채운다.
-- user_term_agreements가 약관 행을 참조하므로 동의 기록은 남는다
ALTER TABLE terms ADD COLUMN ended_at TIMESTAMPTZ;
